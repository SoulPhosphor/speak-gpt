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

// The JNI bridge for on-device Whisper, exposed to Kotlin via
// LocalWhisperNative:
//
//   - initContextNative(path)     -> opaque jlong handle (0 on failure): a
//                                    LoadedWhisperModel (weights + continuity)
//   - releaseContextNative(handle)
//   - transcribeNative(handle, ...) -> text on success, null otherwise; the
//                                    typed result is written to outResult
//
// Ownership of the weights, the per-model continuity and the per-
// transcription working state lives in LoadedWhisperModel
// (loaded_whisper_model.h). systemInfoNative + pingNative are diagnostics.

#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <vector>
#include <memory>
#include <new>
#include <cstring>
#include <thread>
#include <algorithm>

#include "whisper.h"
#include "loaded_whisper_model.h"

#define TAG "PhosphorWhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

// Cooperative abort flag for the in-flight whisper_full run. whisper.cpp
// can't be interrupted from the outside, but it polls an abort callback
// between decode steps, so wiring this flag lets the app bail out of a
// transcription the user has given up on (instead of the native call
// running to completion in the background — which previously left a
// stale whisper_full racing the next one on the same context). Only one
// transcription runs at a time (serialized on the Kotlin side), so a
// single process-wide flag is sufficient.
static std::atomic<bool> g_abortRequested{false};

static bool phosphor_whisper_abort_cb(void * /*user_data*/) {
    return g_abortRequested.load(std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_org_teslasoft_assistant_stt_LocalWhisperNative_signalAbortNative(
        JNIEnv * /*env*/, jclass /*clazz*/) {
    g_abortRequested.store(true, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_org_teslasoft_assistant_stt_LocalWhisperNative_clearAbortNative(
        JNIEnv * /*env*/, jclass /*clazz*/) {
    g_abortRequested.store(false, std::memory_order_relaxed);
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_teslasoft_assistant_stt_LocalWhisperNative_pingNative(
        JNIEnv *env, jclass /*clazz*/) {
    return env->NewStringUTF("phosphor-whisper native ok");
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_teslasoft_assistant_stt_LocalWhisperNative_systemInfoNative(
        JNIEnv *env, jclass /*clazz*/) {
    const char *info = whisper_print_system_info();
    return env->NewStringUTF(info ? info : "<no info>");
}

namespace {

whisper_context * initContextWithoutState(const char * path) {
    struct whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    return whisper_init_from_file_with_params_no_state(path, cparams);
}

int segmentCount(whisper_state * state) { return whisper_full_n_segments_from_state(state); }

const char * segmentText(whisper_state * state, int i) {
    return whisper_full_get_segment_text_from_state(state, i);
}

const phosphor::WhisperBackend kWhisperBackend = {
    /*.init_context       =*/ initContextWithoutState,
    /*.free_context       =*/ whisper_free,
    /*.init_state         =*/ whisper_init_state,
    /*.free_state         =*/ whisper_free_state,
    /*.init_continuity    =*/ whisper_continuity_init,
    /*.free_continuity    =*/ whisper_continuity_free,
    /*.save_continuity    =*/ whisper_continuity_save,
    /*.restore_continuity =*/ whisper_continuity_restore,
    /*.full               =*/ whisper_full_with_state,
    /*.n_segments         =*/ segmentCount,
    /*.segment_text       =*/ segmentText,
    /*.diagnostics        =*/ whisper_get_run_diagnostics,
};

// Layout of transcribeNative's outResult; keep in step with
// LocalWhisperNative.kt.
constexpr jsize kResultStatus = 0;
constexpr jsize kResultWhisperCode = 1;
constexpr jsize kResultStateBuildMs = 2;
constexpr jsize kResultInferenceMs = 3;
constexpr jsize kResultMelMs = 4;
constexpr jsize kResultEncodeMs = 5;
constexpr jsize kResultTokenDecodeMs = 6;
constexpr jsize kResultBatchDecodeMs = 7;
constexpr jsize kResultPromptDecodeMs = 8;
constexpr jsize kResultSearchMs = 9;
constexpr jsize kResultFallbackRetries = 10;
constexpr jsize kResultProcessCpuMs = 11;
constexpr jsize kResultSize = 12;

void writeResult(JNIEnv * env, jlongArray out, const phosphor::TranscriptionResult & result) {
    jlong values[kResultSize];
    values[kResultStatus] = static_cast<jlong>(result.status);
    values[kResultWhisperCode] = result.whisper_code;
    values[kResultStateBuildMs] = result.state_build_ms;
    values[kResultInferenceMs] = result.inference_ms;
    const auto & stats = result.diagnostics;
    values[kResultMelMs] = result.diagnostics_available ? stats.mel_us / 1000 : -1;
    values[kResultEncodeMs] = result.diagnostics_available ? stats.encode_us / 1000 : -1;
    values[kResultTokenDecodeMs] = result.diagnostics_available ? stats.decode_us / 1000 : -1;
    values[kResultBatchDecodeMs] = result.diagnostics_available ? stats.batchd_us / 1000 : -1;
    values[kResultPromptDecodeMs] = result.diagnostics_available ? stats.prompt_us / 1000 : -1;
    values[kResultSearchMs] = result.diagnostics_available ? stats.sample_us / 1000 : -1;
    values[kResultFallbackRetries] = result.diagnostics_available ? stats.fallback_retries : -1;
    values[kResultProcessCpuMs] = result.process_cpu_ms;
    env->SetLongArrayRegion(out, 0, kResultSize, values);
}

} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_org_teslasoft_assistant_stt_LocalWhisperNative_initContextNative(
        JNIEnv *env, jclass /*clazz*/, jstring jpath) {
    if (jpath == nullptr) return 0L;
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    if (path == nullptr) return 0L;

    phosphor::LoadedWhisperModel *model = phosphor::LoadedWhisperModel::load(kWhisperBackend, path);
    if (model == nullptr) {
        LOGW("whisper_init_from_file_with_params returned null for %s", path);
    }

    env->ReleaseStringUTFChars(jpath, path);
    return reinterpret_cast<jlong>(model);
}

extern "C" JNIEXPORT void JNICALL
Java_org_teslasoft_assistant_stt_LocalWhisperNative_releaseContextNative(
        JNIEnv * /*env*/, jclass /*clazz*/, jlong handle) {
    if (handle == 0L) return;
    delete reinterpret_cast<phosphor::LoadedWhisperModel *>(handle);
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_teslasoft_assistant_stt_LocalWhisperNative_decodeNative(
        JNIEnv *env, jclass /*clazz*/,
        jlong handle, jshortArray jpcm, jint /*sampleRate*/, jstring jlang,
        jboolean useBeam, jint beamSize, jfloat temperature,
        jboolean suppressBlank, jboolean singleSegment, jboolean noContext,
        jstring jinitialPrompt, jlongArray joutResult, jintArray windowTokens) {
    if (joutResult == nullptr || env->GetArrayLength(joutResult) < kResultSize) {
        return nullptr;
    }
    // Written now so every early return reports a failure, never a result.
    phosphor::TranscriptionResult result;
    writeResult(env, joutResult, result);

    if (handle == 0L || jpcm == nullptr) {
        return nullptr;
    }
    auto *model = reinterpret_cast<phosphor::LoadedWhisperModel *>(handle);

    jsize n = env->GetArrayLength(jpcm);
    if (n <= 0) {
        return nullptr;
    }

    // whisper expects float32 PCM in [-1, 1]; AudioRecord hands us int16.
    // GetShortArrayElements may copy the entire recording. Bound the temporary
    // copy even on whole-turn recovery, and surface a failed float allocation
    // to Kotlin instead of letting a C++ allocation exception escape JNI.
    std::unique_ptr<float[]> samples(new (std::nothrow) float[static_cast<size_t>(n)]);
    if (!samples) {
        jclass error = env->FindClass("java/lang/OutOfMemoryError");
        if (error) env->ThrowNew(error, "Whisper audio buffer");
        return nullptr;
    }
    constexpr jsize blockSize = 4096;
    jshort pcm[blockSize];
    for (jsize offset = 0; offset < n;) {
        const jsize count = std::min(blockSize, n - offset);
        env->GetShortArrayRegion(jpcm, offset, count, pcm);
        if (env->ExceptionCheck()) return nullptr;
        for (jsize i = 0; i < count; ++i) {
            samples[offset + i] = static_cast<float>(pcm[i]) / 32768.0f;
        }
        offset += count;
    }

    // Decode strategy is user-selectable (advanced voice settings). Beam
    // search keeps several candidate continuations alive and commits to the
    // best-scoring whole sequence — cleaner sentence structure and more
    // consistent punctuation, at more compute per clip. Greedy takes the
    // single most likely token each step — faster, useful on slower devices.
    // Defaults passed from Kotlin reproduce the long-standing behaviour
    // (beam, size 5, temperature 0, suppress blank, multi-segment, no
    // cross-clip context, no prompt).
    int clampedBeam = beamSize < 1 ? 1 : (beamSize > 8 ? 8 : beamSize);
    struct whisper_full_params wparams = whisper_full_default_params(
        useBeam ? WHISPER_SAMPLING_BEAM_SEARCH : WHISPER_SAMPLING_GREEDY);
    if (useBeam) {
        wparams.beam_search.beam_size = clampedBeam;
    }
    wparams.temperature      = temperature < 0.0f ? 0.0f : (temperature > 1.0f ? 1.0f : temperature);
    wparams.print_realtime   = false;
    wparams.print_progress   = false;
    wparams.print_timestamps = false;
    wparams.print_special    = false;
    wparams.translate        = false;
    wparams.single_segment   = (singleSegment == JNI_TRUE);
    wparams.no_context       = (noContext == JNI_TRUE);
    wparams.suppress_blank   = (suppressBlank == JNI_TRUE);

    // Optional decoder priming text. Held for the duration of whisper_full —
    // wparams.initial_prompt is a borrowed pointer.
    const char *initialPrompt = nullptr;
    if (jinitialPrompt != nullptr) {
        initialPrompt = env->GetStringUTFChars(jinitialPrompt, nullptr);
    }
    if (initialPrompt != nullptr && initialPrompt[0] != '\0') {
        wparams.initial_prompt = initialPrompt;
    }

    // Let the user abort a long-running transcription. The flag is cleared
    // by the caller (under the transcribe lock) immediately before this
    // call, and set via signalAbortNative() when the run should stop.
    wparams.abort_callback           = phosphor_whisper_abort_cb;
    wparams.abort_callback_user_data = nullptr;

    // Hold the lang string for the duration of whisper_full — wparams.language
    // is a borrowed pointer into JNI-managed memory.
    const char *lang = nullptr;
    if (jlang != nullptr) {
        lang = env->GetStringUTFChars(jlang, nullptr);
    }
    wparams.language = (lang && lang[0]) ? lang : "en";

    unsigned int hc = std::thread::hardware_concurrency();
    int n_threads = (hc == 0) ? 4 : static_cast<int>(hc) - 1;
    if (n_threads < 1) n_threads = 1;
    if (n_threads > 4) n_threads = 4;
    wparams.n_threads = n_threads;

    // Builds the working state, runs whisper_full in it and frees it again
    // before returning; the weights and the continuity stay with the model.
    // Windows own fresh decoder state. Return only UTF-8 byte ends and
    // 10 ms token positions for reconciling the shared audio in Kotlin.
    std::vector<jint> positions;
    if (windowTokens != nullptr) {
        wparams.token_timestamps = true;
        wparams.n_threads = std::min(n_threads, 3);
        wparams.new_segment_callback_user_data = &positions;
        wparams.new_segment_callback = [](whisper_context *ctx, whisper_state *state,
                                           int added, void *opaque) {
            auto &out = *static_cast<std::vector<jint> *>(opaque);
            int bytes = out.empty() ? 0 : out[out.size() - 2];
            const int end = whisper_full_n_segments_from_state(state);
            for (int s = end - added; s < end; ++s) {
                const int count = whisper_full_n_tokens_from_state(state, s);
                for (int i = 0; i < count; ++i) {
                    const auto token = whisper_full_get_token_data_from_state(state, s, i);
                    if (token.id >= whisper_token_eot(ctx)) continue;
                    const char *piece = whisper_token_to_str(ctx, token.id);
                    if (!piece) continue;
                    bytes += static_cast<int>(std::strlen(piece));
                    out.push_back(bytes);
                    out.push_back(static_cast<jint>(token.t0));
                }
            }
        };
    }
    result = model->transcribe(wparams, samples.get(), n, g_abortRequested, windowTokens != nullptr);
    if (windowTokens && !positions.empty() &&
        positions.size() <= static_cast<size_t>(env->GetArrayLength(windowTokens))) {
        env->SetIntArrayRegion(windowTokens, 0, static_cast<jsize>(positions.size()), positions.data());
    }

    if (lang != nullptr) {
        env->ReleaseStringUTFChars(jlang, lang);
    }
    if (initialPrompt != nullptr) {
        env->ReleaseStringUTFChars(jinitialPrompt, initialPrompt);
    }

    if (result.whisper_code != 0) {
        LOGW("whisper_full failed: %d", result.whisper_code);
    }

    writeResult(env, joutResult, result);
    if (result.status != phosphor::TranscriptionStatus::Success) {
        return nullptr;
    }
    return env->NewStringUTF(result.text.c_str());
}
