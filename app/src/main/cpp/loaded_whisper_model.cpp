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

#include "loaded_whisper_model.h"

#include <chrono>
#include <new>
#include <time.h>

namespace phosphor {

namespace {

// whisper_full's result when the self-attention cache cannot be allocated.
// With the repository's patch the state stays owned by the caller.
constexpr int kWhisperKvCacheAllocationFailed = -7;

int64_t nowMs() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count();
}

int64_t processCpuNs() {
    struct timespec time{};
    if (clock_gettime(CLOCK_PROCESS_CPUTIME_ID, &time) != 0) return -1;
    return static_cast<int64_t>(time.tv_sec) * 1000000000LL + time.tv_nsec;
}

} // namespace

LoadedWhisperModel::LoadedWhisperModel(const WhisperBackend & backend, whisper_context * ctx,
                                       whisper_continuity * continuity)
    : backend_(backend), ctx_(ctx), continuity_(continuity) {}

LoadedWhisperModel * LoadedWhisperModel::load(const WhisperBackend & backend, const char * path) {
    whisper_context * ctx = backend.init_context(path);
    if (ctx == nullptr) return nullptr;

    whisper_continuity * continuity = backend.init_continuity();
    if (continuity == nullptr) {
        backend.free_context(ctx);
        return nullptr;
    }

    auto * model = new (std::nothrow) LoadedWhisperModel(backend, ctx, continuity);
    if (model == nullptr) {
        backend.free_continuity(continuity);
        backend.free_context(ctx);
        return nullptr;
    }
    return model;
}

LoadedWhisperModel::~LoadedWhisperModel() {
    backend_.free_continuity(continuity_);
    backend_.free_context(ctx_);
}

TranscriptionResult LoadedWhisperModel::transcribe(const whisper_full_params & params,
                                                   const float * samples, int n_samples,
                                                   const std::atomic<bool> & abort_requested, bool window) {
    TranscriptionResult result;

    // An abort raised before the run is not short-cut here: whisper_full
    // updates the text context before its first abort check, so running it
    // (it stops at once) keeps the continuity exactly as a kept state had it.
    const int64_t buildStartedMs = nowMs();
    whisper_state * state = backend_.init_state(ctx_);
    result.state_build_ms = nowMs() - buildStartedMs;
    if (state == nullptr) {
        result.status = TranscriptionStatus::StateBuildFailed;
        return result;
    }

    if (!window) backend_.restore_continuity(state, continuity_);

    const int64_t inferenceStartedMs = nowMs();
    const int64_t cpuStartedNs = processCpuNs();
    const int code = backend_.full(ctx_, state, params, samples, n_samples);
    const int64_t cpuEndedNs = processCpuNs();
    result.inference_ms = nowMs() - inferenceStartedMs;
    if (cpuStartedNs >= 0 && cpuEndedNs >= cpuStartedNs) {
        result.process_cpu_ms = (cpuEndedNs - cpuStartedNs) / 1000000LL;
    }
    if (backend_.diagnostics != nullptr) {
        result.diagnostics = backend_.diagnostics(state);
        result.diagnostics_available = true;
    }

    // whisper_full updates the text context even when it stops early, so a
    // kept state would carry that forward; carry it the same way.
    if (!window) backend_.save_continuity(continuity_, state);

    if (code == 0) {
        const int segments = backend_.n_segments(state);
        for (int i = 0; i < segments; i++) {
            const char * text = backend_.segment_text(state, i);
            if (text != nullptr) result.text += text;
        }
        result.status = TranscriptionStatus::Success;
    } else {
        result.whisper_code = code;
        if (abort_requested.load(std::memory_order_relaxed)) {
            result.status = TranscriptionStatus::Aborted;
        } else if (code == kWhisperKvCacheAllocationFailed) {
            result.status = TranscriptionStatus::MemoryAllocationFailed;
        } else {
            result.status = TranscriptionStatus::DecodeFailed;
        }
    }

    backend_.free_state(state);
    return result;
}

} // namespace phosphor
