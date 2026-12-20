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

#pragma once

// Ownership of one loaded Whisper model and the memory a transcription uses.
//
// A loaded model owns two things for its whole life:
//   - the model weights (a whisper_context created without a working state);
//   - its continuity (the previous text context and decoder zero's sampling
//     generator, a few kilobytes), so consecutive transcriptions behave as
//     they did when one working state was kept for the model's whole life.
//
// The large working state (attention caches and compute buffers, several
// hundred megabytes) exists only inside transcribe(): it is created after
// recording has stopped, given the model's continuity, used for one
// whisper_full run, has its continuity and text copied out, and is freed
// before transcribe() returns, on every path.
//
// Callers serialize use: the Kotlin side (WhisperModelContext) runs one
// transcription at a time and deletes a model only while no transcription is
// running, so a model, its continuity and a working state are never freed
// while a transcription uses them. Continuity belongs to one loaded model;
// another model, or the same model loaded again, starts with a new one.
//
// The native library comes in through WhisperBackend so the host tests run
// this exact code against a fake backend.

#include <atomic>
#include <cstdint>
#include <string>

#include "whisper.h"

namespace phosphor {

struct WhisperBackend {
    // Loads the weights only (no working state); null on failure.
    whisper_context * (*init_context)(const char * path);
    void (*free_context)(whisper_context * ctx);
    // Creates a working state; null on failure.
    whisper_state * (*init_state)(whisper_context * ctx);
    void (*free_state)(whisper_state * state);
    whisper_continuity * (*init_continuity)();
    void (*free_continuity)(whisper_continuity * continuity);
    void (*save_continuity)(whisper_continuity * continuity, const whisper_state * state);
    void (*restore_continuity)(whisper_state * state, const whisper_continuity * continuity);
    int (*full)(whisper_context * ctx, whisper_state * state,
                whisper_full_params params, const float * samples, int n_samples);
    int (*n_segments)(whisper_state * state);
    const char * (*segment_text)(whisper_state * state, int i_segment);
    whisper_run_diagnostics (*diagnostics)(const whisper_state * state) = nullptr;
};

// Values are shared with LocalWhisperNative.kt; keep them in step.
enum class TranscriptionStatus : int64_t {
    // whisper_full finished; text holds what it produced (possibly nothing).
    Success = 0,
    // Stopped by the abort flag, before or during the run.
    Aborted = 1,
    // The working state could not be created; nothing ran.
    StateBuildFailed = 2,
    // The run's attention cache could not be allocated (whisper_full -7).
    MemoryAllocationFailed = 3,
    // whisper_full failed for another reason; whisper_code says which.
    DecodeFailed = 4,
};

struct TranscriptionResult {
    TranscriptionStatus status = TranscriptionStatus::DecodeFailed;
    // whisper_full's return value; 0 when it did not run or succeeded.
    int whisper_code = 0;
    int64_t state_build_ms = 0;
    int64_t inference_ms = 0;
    // Totals from this run, copied before its working state is freed.
    bool diagnostics_available = false;
    whisper_run_diagnostics diagnostics{};
    // All CPU threads in this app during inference; -1 if the clock is unavailable.
    int64_t process_cpu_ms = -1;
    std::string text;
};

class LoadedWhisperModel {
public:
    // Loads [path]; null on failure, with everything allocated so far freed.
    static LoadedWhisperModel * load(const WhisperBackend & backend, const char * path);

    // Frees the continuity and the weights, each once.
    ~LoadedWhisperModel();

    LoadedWhisperModel(const LoadedWhisperModel &) = delete;
    LoadedWhisperModel & operator=(const LoadedWhisperModel &) = delete;

    // Runs one transcription in a working state of its own. The continuity
    // is isolated for tentative windows. For whole turns it is saved as a
    // state kept between runs would have kept it.
    TranscriptionResult transcribe(const whisper_full_params & params,
                                   const float * samples, int n_samples,
                                   const std::atomic<bool> & abort_requested, bool window = false);

private:
    LoadedWhisperModel(const WhisperBackend & backend, whisper_context * ctx,
                       whisper_continuity * continuity);

    const WhisperBackend & backend_;
    whisper_context * const ctx_;
    whisper_continuity * const continuity_;
};

} // namespace phosphor
