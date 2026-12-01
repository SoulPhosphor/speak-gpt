/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

// The same recorded audio, model and settings through two paths of the real
// whisper.cpp the app builds:
//   - kept: one working state for the model's whole life (whisper_full on a
//     context created with its state), which is how the app worked before;
//   - per transcription: the app's LoadedWhisperModel, which builds a working
//     state for each transcription, carries the continuity across and frees
//     the state again.
// Every turn must produce the same return code and the same tokens. The
// script covers consecutive turns, silence, noise, an initial prompt,
// previous context switched off and on in both directions, temperature
// fallback (which samples with decoder zero's generator), a starting
// temperature above zero, greedy and beam decoding, and a run stopped part
// way. Live heap memory between turns is reported for both paths, and the
// per-transcription path must return to what it held after loading.

#include "loaded_whisper_model.h"
#include "whisper.h"

#include <malloc.h>

#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <random>
#include <string>
#include <vector>

namespace {

struct Turn {
    const char * name;
    int clip;
    bool beam;
    bool no_context;
    const char * prompt;
    bool force_fallback;
    int stop_after_checks; // -1: never stopped
    float temperature;
};

const Turn kTurns[] = {
    {"default settings",               0, true,  true,  nullptr, false, -1, 0.0f},
    {"default settings again",         0, true,  true,  nullptr, false, -1, 0.0f},
    {"silence",                        1, true,  true,  nullptr, false, -1, 0.0f},
    {"initial prompt",                 0, true,  true,  "Ask not, comrades.", false, -1, 0.0f},
    {"previous context off to on",     2, true,  false, nullptr, false, -1, 0.0f},
    {"previous context on again",      0, true,  false, nullptr, false, -1, 0.0f},
    {"fallback, beam, context on",     0, true,  false, nullptr, true,  -1, 0.0f},
    {"fallback, greedy",               2, false, true,  nullptr, true,  -1, 0.0f},
    {"fallback, greedy, context on",   0, false, false, nullptr, true,  -1, 0.0f},
    {"stopped part way",               4, true,  false, nullptr, false, 3,  0.0f},
    {"context on after a stop",        0, true,  false, nullptr, false, -1, 0.0f},
    {"noise with fallback",            3, true,  true,  nullptr, true,  -1, 0.0f},
    {"temperature 0.4, greedy",        0, false, true,  nullptr, false, -1, 0.4f},
    {"temperature 0.4, beam, context", 2, true,  false, nullptr, false, -1, 0.4f},
    {"two clips in one recording",     4, true,  true,  nullptr, false, -1, 0.0f},
    {"previous context on to off",     0, true,  true,  nullptr, false, -1, 0.0f},
    {"previous context off to on 2",   2, true,  false, nullptr, false, -1, 0.0f},
};
constexpr int kTurnCount = sizeof(kTurns) / sizeof(kTurns[0]);

struct Outcome {
    int code = 0;
    std::string tokens;
    std::string text;
    long heap_after_mb = 0;
    long ms = 0;
};

std::atomic<bool> g_stop{false};
int g_stop_after = -1;
int g_checks = 0;

bool stopCheck(void *) {
    if (g_stop_after >= 0 && ++g_checks > g_stop_after) g_stop = true;
    return g_stop.load();
}

long heapMb() {
    const struct mallinfo2 info = mallinfo2();
    return static_cast<long>((info.uordblks + info.hblkhd) / (1024 * 1024));
}

long nowMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count();
}

void quiet(ggml_log_level, const char *, void *) {}

std::vector<float> readWav(const char * path) {
    std::ifstream in(path, std::ios::binary);
    std::vector<char> bytes((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    size_t at = 12;
    while (at + 8 <= bytes.size()) {
        uint32_t size = 0;
        std::memcpy(&size, &bytes[at + 4], 4);
        if (std::memcmp(&bytes[at], "data", 4) == 0 && at + 8 + size <= bytes.size()) {
            std::vector<float> samples(size / 2);
            for (size_t i = 0; i < samples.size(); i++) {
                int16_t s = 0;
                std::memcpy(&s, &bytes[at + 8 + 2 * i], 2);
                samples[i] = static_cast<float>(s) / 32768.0f;
            }
            return samples;
        }
        at += 8 + size;
    }
    return {};
}

// The app's decoding parameters (phosphor_whisper_jni.cpp) for one turn.
whisper_full_params paramsFor(const Turn & turn) {
    whisper_full_params p = whisper_full_default_params(
        turn.beam ? WHISPER_SAMPLING_BEAM_SEARCH : WHISPER_SAMPLING_GREEDY);
    if (turn.beam) p.beam_search.beam_size = 5;
    p.temperature = turn.temperature;
    p.print_realtime = p.print_progress = p.print_timestamps = p.print_special = false;
    p.translate = false;
    p.single_segment = false;
    p.no_context = turn.no_context;
    p.suppress_blank = true;
    if (turn.prompt != nullptr) p.initial_prompt = turn.prompt;
    // Every decode then counts as failed, so each temperature step is tried.
    if (turn.force_fallback) p.logprob_thold = 0.0f;
    p.abort_callback = stopCheck;
    p.language = "en";
    p.n_threads = 3;
    return p;
}

std::string g_tokens;

void recordTokens(whisper_state * state) {
    g_tokens.clear();
    const int segments = whisper_full_n_segments_from_state(state);
    for (int s = 0; s < segments; s++) {
        const int n = whisper_full_n_tokens_from_state(state, s);
        for (int t = 0; t < n; t++) {
            g_tokens += std::to_string(whisper_full_get_token_id_from_state(state, s, t)) + ",";
        }
        g_tokens += "|";
    }
}

int fullAndRecord(whisper_context * ctx, whisper_state * state, whisper_full_params params,
                  const float * samples, int n) {
    const int code = whisper_full_with_state(ctx, state, params, samples, n);
    recordTokens(state);
    return code;
}

whisper_context * initWithoutState(const char * path) {
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    return whisper_init_from_file_with_params_no_state(path, cparams);
}

const phosphor::WhisperBackend kBackend = {
    initWithoutState, whisper_free, whisper_init_state, whisper_free_state,
    whisper_continuity_init, whisper_continuity_free, whisper_continuity_save,
    whisper_continuity_restore, fullAndRecord, whisper_full_n_segments_from_state,
    whisper_full_get_segment_text_from_state, whisper_get_run_diagnostics,
};

void prepareTurn(const Turn & turn) {
    g_stop = false;
    g_stop_after = turn.stop_after_checks;
    g_checks = 0;
}

bool runKept(const char * model, const std::vector<std::vector<float>> & clips,
             std::vector<Outcome> & out, long & loaded_mb) {
    whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    whisper_context * ctx = whisper_init_from_file_with_params(model, cparams);
    if (ctx == nullptr) return false;
    loaded_mb = heapMb();
    for (const Turn & turn : kTurns) {
        prepareTurn(turn);
        const auto & clip = clips[turn.clip];
        Outcome o;
        const long started = nowMs();
        o.code = whisper_full(ctx, paramsFor(turn), clip.data(), static_cast<int>(clip.size()));
        o.ms = nowMs() - started;
        for (int s = 0; s < whisper_full_n_segments(ctx); s++) {
            for (int t = 0; t < whisper_full_n_tokens(ctx, s); t++) {
                o.tokens += std::to_string(whisper_full_get_token_id(ctx, s, t)) + ",";
            }
            o.tokens += "|";
        }
        if (o.code == 0) {
            for (int i = 0; i < whisper_full_n_segments(ctx); i++) o.text += whisper_full_get_segment_text(ctx, i);
        }
        o.heap_after_mb = heapMb();
        out.push_back(o);
    }
    whisper_free(ctx);
    return true;
}

bool runPerTranscription(const char * model, const std::vector<std::vector<float>> & clips,
                         std::vector<Outcome> & out, long & loaded_mb) {
    phosphor::LoadedWhisperModel * loaded = phosphor::LoadedWhisperModel::load(kBackend, model);
    if (loaded == nullptr) return false;
    loaded_mb = heapMb();
    for (const Turn & turn : kTurns) {
        prepareTurn(turn);
        const auto & clip = clips[turn.clip];
        g_tokens.clear();
        Outcome o;
        const long started = nowMs();
        const phosphor::TranscriptionResult r =
            loaded->transcribe(paramsFor(turn), clip.data(), static_cast<int>(clip.size()), g_stop);
        if (!r.diagnostics_available || r.process_cpu_ms < 0 ||
            r.diagnostics.mel_us <= 0 || r.diagnostics.encode_us < 0 ||
            r.diagnostics.fallback_retries < 0 ||
            (turn.force_fallback && turn.clip == 0 && turn.stop_after_checks < 0 && r.diagnostics.fallback_retries == 0)) {
            std::fprintf(stderr, "missing or invalid run diagnostics for %s\n", turn.name);
            delete loaded;
            return false;
        }
        o.ms = nowMs() - started;
        o.code = r.whisper_code;
        o.tokens = g_tokens;
        o.text = r.text;
        o.heap_after_mb = heapMb();
        out.push_back(o);
    }
    delete loaded;
    return true;
}

} // namespace

int main(int argc, char ** argv) {
    if (argc != 3) {
        std::fprintf(stderr, "usage: %s <ggml model> <16 kHz mono 16-bit wav>\n", argv[0]);
        return 2;
    }
    whisper_log_set(quiet, nullptr);
    const std::vector<float> clip = readWav(argv[2]);
    if (clip.size() < 16000) {
        std::fprintf(stderr, "could not read audio from %s\n", argv[2]);
        return 2;
    }
    std::vector<std::vector<float>> clips;
    clips.push_back(clip);
    clips.emplace_back(16000 * 3, 0.0f);
    clips.emplace_back(clip.begin(), clip.begin() + clip.size() / 2);
    {
        std::mt19937 gen(7);
        std::normal_distribution<float> noise(0.0f, 0.05f);
        std::vector<float> n(16000 * 4);
        for (float & v : n) v = noise(gen);
        clips.push_back(n);
    }
    {
        std::vector<float> two(clip);
        two.insert(two.end(), 16000, 0.0f);
        two.insert(two.end(), clip.begin(), clip.end());
        clips.push_back(two);
    }

    const long before = heapMb();
    std::vector<Outcome> kept, perTranscription;
    long keptLoaded = 0, perLoaded = 0;
    if (!runKept(argv[1], clips, kept, keptLoaded) ||
        !runPerTranscription(argv[1], clips, perTranscription, perLoaded)) {
        std::fprintf(stderr, "could not load %s\n", argv[1]);
        return 2;
    }
    const long released = heapMb();

    int failures = 0;
    long keptBetween = 0, perBetween = 0;
    std::printf("%-32s %6s %6s %9s %9s %8s %8s\n", "turn", "code", "same", "kept_MB", "per_MB", "kept_ms", "per_ms");
    for (int i = 0; i < kTurnCount; i++) {
        const Outcome & a = kept[i];
        const Outcome & b = perTranscription[i];
        const bool same = a.code == b.code && a.tokens == b.tokens && a.text == b.text;
        std::printf("%-32s %6d %6s %9ld %9ld %8ld %8ld\n", kTurns[i].name, b.code, same ? "yes" : "NO",
                    a.heap_after_mb, b.heap_after_mb, a.ms, b.ms);
        if (!same) {
            failures++;
            std::printf("  kept: %d %s\n  per transcription: %d %s\n", a.code, a.text.c_str(), b.code, b.text.c_str());
        }
        if (b.heap_after_mb - perLoaded > 2) {
            failures++;
            std::printf("  the working state was not freed: %ld MB after loading, %ld MB after this turn\n",
                        perLoaded, b.heap_after_mb);
        }
        if (a.heap_after_mb > keptBetween) keptBetween = a.heap_after_mb;
        if (b.heap_after_mb > perBetween) perBetween = b.heap_after_mb;
    }
    if (kept[9].code == 0) {
        failures++;
        std::printf("the stopped turn was not stopped\n");
    }
    if (released - before > 2) {
        failures++;
        std::printf("releasing both models kept %ld MB\n", released - before);
    }
    std::printf("live heap between turns: kept state %ld MB, per transcription %ld MB (weights only: %ld MB)\n",
                keptBetween - before, perBetween - before, perLoaded - before);
    std::printf("%d turns, %d failures\n", kTurnCount, failures);
    return failures == 0 ? 0 : 1;
}
