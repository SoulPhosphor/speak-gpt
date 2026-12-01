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

// Host tests for the production LoadedWhisperModel (app/src/main/cpp),
// run against a fake whisper backend that records every allocation, free and
// use. The fake follows whisper.cpp's own rules for what a run does to the
// state it is given (the text context is cleared by no_context and extended
// by an initial prompt before the first abort check; it is rewritten at the
// end of a successful run; decoder zero's generator advances only when a run
// samples), so the component can be compared with one state kept between
// runs, which is how the app behaved before.
//
// The Kotlin WhisperModelContext tests cover the locking that keeps a model
// from being released while a transcription runs; these cover what happens
// inside one model and one transcription.

#include "loaded_whisper_model.h"

#include <cstdio>
#include <cstring>
#include <functional>
#include <map>
#include <set>
#include <string>
#include <vector>

// The fake's own definitions of whisper.cpp's opaque types. The real ones are
// never linked into this test.
struct whisper_context { int id; };
struct whisper_state {
    int id;
    std::vector<int> prompt_past;
    unsigned rng0 = 0; // draws taken from decoder zero's generator
};
struct whisper_continuity {
    std::vector<int> prompt_past;
    unsigned rng0 = 0;
};

namespace {

using phosphor::LoadedWhisperModel;
using phosphor::TranscriptionResult;
using phosphor::TranscriptionStatus;

// ---------------------------------------------------------------- fake ----

// What one run of the fake whisper_full does.
struct Run {
    int code = 0;                 // returned when the run is not aborted
    bool abort_during = false;    // raises the abort flag mid-run (then -8)
    std::vector<int> tokens;      // this run's text tokens on success
    std::string text;             // this run's segment text on success
};

// What a run observed when it started deciding (after no_context and the
// initial prompt were applied), for comparing two implementations.
struct Seen {
    std::vector<int> prompt_past;
    unsigned rng0;
    bool operator==(const Seen & o) const { return prompt_past == o.prompt_past && rng0 == o.rng0; }
};

struct Fake {
    std::set<const void *> contexts, states, continuities;
    std::map<std::string, int> created, freed;
    std::vector<std::string> violations;
    std::vector<Run> runs;      // consumed in order by full()
    std::vector<Seen> seen;
    bool fail_context = false, fail_state = false, fail_continuity = false;
    int full_calls = 0;
    int live_states_during_run = -1;
    std::atomic<bool> * abort_flag = nullptr;
    int next_id = 1;

    void reset() { *this = Fake(); }

    void use(const std::set<const void *> & live, const void * p, const char * what) {
        if (live.count(p) == 0) violations.push_back(std::string("use of freed or unknown ") + what);
    }
    void release(std::set<const void *> & live, const void * p, const char * what) {
        if (live.erase(p) == 0) violations.push_back(std::string("double or unknown free of ") + what);
        freed[what]++;
    }
};

Fake g;

// Each state's segment text after a successful run.
std::map<const whisper_state *, std::string> g_texts;

whisper_context * fakeInitContext(const char *) {
    if (g.fail_context) return nullptr;
    auto * c = new whisper_context{g.next_id++};
    g.contexts.insert(c); g.created["context"]++;
    return c;
}
void fakeFreeContext(whisper_context * c) {
    g.release(g.contexts, c, "context");
    if (g.contexts.count(c) == 0) delete c;
}
whisper_state * fakeInitState(whisper_context * c) {
    g.use(g.contexts, c, "context");
    if (g.fail_state) return nullptr;
    auto * s = new whisper_state{g.next_id++, {}, 0};
    g.states.insert(s); g.created["state"]++;
    return s;
}
void fakeFreeState(whisper_state * s) {
    g.release(g.states, s, "state");
    g_texts.erase(s);
    delete s;
}
whisper_continuity * fakeInitContinuity() {
    if (g.fail_continuity) return nullptr;
    auto * k = new whisper_continuity;
    g.continuities.insert(k); g.created["continuity"]++;
    return k;
}
void fakeFreeContinuity(whisper_continuity * k) {
    g.release(g.continuities, k, "continuity");
    delete k;
}
void fakeSave(whisper_continuity * k, const whisper_state * s) {
    g.use(g.continuities, k, "continuity"); g.use(g.states, s, "state");
    k->prompt_past = s->prompt_past; k->rng0 = s->rng0;
}
void fakeRestore(whisper_state * s, const whisper_continuity * k) {
    g.use(g.continuities, k, "continuity"); g.use(g.states, s, "state");
    s->prompt_past = k->prompt_past; s->rng0 = k->rng0;
}

// Follows whisper_full_with_state's handling of the state.
int fakeFull(whisper_context * c, whisper_state * s, whisper_full_params p, const float *, int) {
    g.use(g.contexts, c, "context"); g.use(g.states, s, "state");
    g.full_calls++;
    g.live_states_during_run = static_cast<int>(g.states.size());
    if (g.runs.empty()) { g.violations.push_back("unscripted run"); return -100; }
    const Run run = g.runs.front();
    g.runs.erase(g.runs.begin());

    if (p.no_context) s->prompt_past.clear();
    if (p.initial_prompt != nullptr) {
        s->prompt_past.insert(s->prompt_past.begin(), 1000 + static_cast<int>(std::strlen(p.initial_prompt)));
    }
    g.seen.push_back({s->prompt_past, s->rng0});

    if (g.abort_flag->load()) return -6;          // first abort check: the encoder
    if (run.abort_during) { g.abort_flag->store(true); return -8; }
    if (run.code != 0) return run.code;

    if (p.temperature > 0.0f) s->rng0++;          // sampling draws from decoder zero
    std::vector<int> past = s->prompt_past;
    past.insert(past.end(), run.tokens.begin(), run.tokens.end());
    s->prompt_past = past;
    g_texts[s] = run.text;
    return 0;
}

int fakeSegments(whisper_state * s) {
    g.use(g.states, s, "state");
    auto it = g_texts.find(s);
    return it != g_texts.end() && !it->second.empty() ? 1 : 0;
}
const char * fakeSegmentText(whisper_state * s, int) {
    g.use(g.states, s, "state");
    return g_texts[s].c_str();
}

whisper_run_diagnostics fakeDiagnostics(const whisper_state * s) {
    g.use(g.states, s, "state"); // collecting after free would fail the ownership check
    const int64_t run = g.full_calls;
    return {run * 1000, run * 2000, run * 3000, run * 4000, run * 5000, run * 6000, run - 1};
}

const phosphor::WhisperBackend kFake = {
    fakeInitContext, fakeFreeContext, fakeInitState, fakeFreeState,
    fakeInitContinuity, fakeFreeContinuity, fakeSave, fakeRestore,
    fakeFull, fakeSegments, fakeSegmentText, fakeDiagnostics,
};

// One state kept for a model's whole life: how the app ran before.
struct KeptState {
    whisper_context ctx{0};
    whisper_state state{0, {}, 0};
    int transcribe(const whisper_full_params & p) { return fakeFull(&ctx, &state, p, nullptr, 0); }
};

// --------------------------------------------------------------- tests ----

int g_failures = 0;
int g_checks = 0;

#define CHECK(cond) do { g_checks++; if (!(cond)) { g_failures++; \
    std::printf("  FAILED %s:%d: %s\n", __FILE__, __LINE__, #cond); } } while (0)

struct Turn {
    bool no_context = true;
    const char * prompt = nullptr;
    float temperature = 0.0f;
    bool abort_before = false;
    Run run;
};

whisper_full_params paramsFor(const Turn & t) {
    whisper_full_params p{};
    p.no_context = t.no_context;
    p.initial_prompt = t.prompt;
    p.temperature = t.temperature;
    return p;
}

std::atomic<bool> g_abort{false};

void freshFake() {
    g_texts.clear();
    g.reset();
    g_abort.store(false);
    g.abort_flag = &g_abort;
}

void checkNoViolations() {
    for (const auto & v : g.violations) std::printf("  violation: %s\n", v.c_str());
    CHECK(g.violations.empty());
}

void checkEverythingFreedOnce() {
    CHECK(g.contexts.empty());
    CHECK(g.states.empty());
    CHECK(g.continuities.empty());
    CHECK(g.created["context"] == g.freed["context"]);
    CHECK(g.created["state"] == g.freed["state"]);
    CHECK(g.created["continuity"] == g.freed["continuity"]);
    checkNoViolations();
}

TranscriptionResult transcribe(LoadedWhisperModel * m, const Turn & t) {
    g_abort.store(t.abort_before);
    g.runs.push_back(t.run);
    TranscriptionResult r = m->transcribe(paramsFor(t), nullptr, 16000, g_abort);
    g_abort.store(false);
    return r;
}

// Runs [turns] through the component and through one kept state and checks
// every run saw the same text context and generator, with the same results.
void checkMatchesAKeptState(const std::vector<Turn> & turns) {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    CHECK(model != nullptr);
    std::vector<TranscriptionResult> results;
    for (const auto & t : turns) {
        results.push_back(transcribe(model, t));
        CHECK(g.states.empty()); // freed before transcribe returned
    }
    const std::vector<Seen> componentSeen = g.seen;
    CHECK(g.created["state"] == static_cast<int>(turns.size()));
    delete model;
    checkEverythingFreedOnce();

    freshFake();
    KeptState kept;
    std::vector<int> keptCodes;
    for (const auto & t : turns) {
        g_abort.store(t.abort_before);
        g.runs.push_back(t.run);
        keptCodes.push_back(kept.transcribe(paramsFor(t)));
        g_abort.store(false);
    }
    CHECK(g.seen.size() == componentSeen.size());
    for (size_t i = 0; i < componentSeen.size() && i < g.seen.size(); i++) {
        if (!(componentSeen[i] == g.seen[i])) std::printf("  turn %zu saw different continuity\n", i);
        CHECK(componentSeen[i] == g.seen[i]);
    }
    for (size_t i = 0; i < turns.size(); i++) {
        const int expected = keptCodes[i];
        CHECK((expected == 0) == (results[i].status == TranscriptionStatus::Success));
        if (expected != 0) CHECK(results[i].whisper_code == expected);
    }
}

void successfulTranscriptionFreesItsStateAndKeepsTheModel() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    CHECK(model != nullptr);
    CHECK(g.created["state"] == 0); // no working state while idle
    Turn t; t.run.tokens = {1, 2}; t.run.text = " hello";
    TranscriptionResult r = transcribe(model, t);
    CHECK(r.status == TranscriptionStatus::Success);
    CHECK(r.text == " hello");
    CHECK(r.whisper_code == 0);
    CHECK(g.live_states_during_run == 1);
    CHECK(g.states.empty());
    CHECK(g.contexts.size() == 1);
    CHECK(g.continuities.size() == 1);
    delete model;
    checkEverythingFreedOnce();
}

void successWithNoSpeechIsAnEmptySuccess() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    Turn t; // succeeds with no text
    TranscriptionResult r = transcribe(model, t);
    CHECK(r.status == TranscriptionStatus::Success);
    CHECK(r.text.empty());
    delete model;
    checkEverythingFreedOnce();
}

void diagnosticsBelongToTheRunAndAreCopiedBeforeItsStateIsFreed() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    Turn first; first.run.text = " one";
    const TranscriptionResult a = transcribe(model, first);
    CHECK(a.diagnostics_available);
    CHECK(a.diagnostics.mel_us == 1000);
    CHECK(a.diagnostics.encode_us == 2000);
    CHECK(a.diagnostics.decode_us == 3000);
    CHECK(a.diagnostics.batchd_us == 4000);
    CHECK(a.diagnostics.prompt_us == 5000);
    CHECK(a.diagnostics.sample_us == 6000);
    CHECK(a.diagnostics.fallback_retries == 0);
    CHECK(a.process_cpu_ms >= 0);
    CHECK(g.states.empty());
    Turn failed; failed.run.code = -8;
    const TranscriptionResult b = transcribe(model, failed);
    CHECK(b.status == TranscriptionStatus::DecodeFailed);
    CHECK(b.diagnostics_available);
    CHECK(b.diagnostics.mel_us == 2000);
    CHECK(b.diagnostics.fallback_retries == 1);
    CHECK(a.diagnostics.mel_us == 1000); // the next run cannot overwrite this copy
    g.fail_state = true;
    const TranscriptionResult c = transcribe(model, first);
    CHECK(!c.diagnostics_available);
    CHECK(c.process_cpu_ms == -1);
    g.runs.clear();
    delete model;
    checkEverythingFreedOnce();
}

void stateCreationFailureRunsNothingAndKeepsTheContinuity() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    Turn first; first.run.tokens = {7}; first.run.text = " one";
    transcribe(model, first);
    g.fail_state = true;
    Turn failed; failed.no_context = false;
    TranscriptionResult r = transcribe(model, failed);
    CHECK(r.status == TranscriptionStatus::StateBuildFailed);
    CHECK(r.whisper_code == 0);
    CHECK(r.text.empty());
    CHECK(g.full_calls == 1);
    g.runs.clear();
    g.fail_state = false;
    Turn next; next.no_context = false; next.run.tokens = {8};
    transcribe(model, next);
    CHECK(g.seen.back().prompt_past == std::vector<int>({7})); // the failure changed nothing
    delete model;
    checkEverythingFreedOnce();
}

void attentionCacheAllocationFailureFreesTheStateOnce() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    Turn t; t.run.code = -7;
    TranscriptionResult r = transcribe(model, t);
    CHECK(r.status == TranscriptionStatus::MemoryAllocationFailed);
    CHECK(r.whisper_code == -7);
    CHECK(r.text.empty());
    CHECK(g.freed["state"] == 1);
    delete model;
    checkEverythingFreedOnce();
}

void ordinaryInferenceFailureIsADecodeFailure() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    Turn t; t.run.code = -8; t.run.text = " never";
    TranscriptionResult r = transcribe(model, t);
    CHECK(r.status == TranscriptionStatus::DecodeFailed);
    CHECK(r.whisper_code == -8);
    CHECK(r.text.empty());
    delete model;
    checkEverythingFreedOnce();
}

void abortBeforeInferenceIsAnAbort() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    Turn t; t.abort_before = true;
    TranscriptionResult r = transcribe(model, t);
    CHECK(r.status == TranscriptionStatus::Aborted);
    CHECK(r.whisper_code == -6);
    CHECK(r.text.empty());
    delete model;
    checkEverythingFreedOnce();
}

void abortDuringInferenceIsAnAbort() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    Turn t; t.run.abort_during = true;
    TranscriptionResult r = transcribe(model, t);
    CHECK(r.status == TranscriptionStatus::Aborted);
    CHECK(r.whisper_code == -8);
    delete model;
    checkEverythingFreedOnce();
}

void loadFailuresFreeWhatWasAllocated() {
    freshFake();
    g.fail_context = true;
    CHECK(LoadedWhisperModel::load(kFake, "model.bin") == nullptr);
    CHECK(g.created["continuity"] == 0);
    checkEverythingFreedOnce();

    freshFake();
    g.fail_continuity = true;
    CHECK(LoadedWhisperModel::load(kFake, "model.bin") == nullptr);
    CHECK(g.created["context"] == 1);
    checkEverythingFreedOnce();
}

void consecutiveTranscriptionsCreateAndFreeOneStateEach() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "model.bin");
    for (int i = 0; i < 5; i++) {
        Turn t; t.no_context = false; t.run.tokens = {i}; t.run.text = " x";
        CHECK(transcribe(model, t).status == TranscriptionStatus::Success);
        CHECK(g.states.empty());
    }
    CHECK(g.created["state"] == 5);
    CHECK(g.seen.back().prompt_past == std::vector<int>({0, 1, 2, 3}));
    delete model;
    checkEverythingFreedOnce();
}

void previousContextOnMatchesAKeptState() {
    std::vector<Turn> turns(4);
    for (int i = 0; i < 4; i++) { turns[i].no_context = false; turns[i].run.tokens = {10 + i}; }
    checkMatchesAKeptState(turns);
}

void previousContextOffMatchesAKeptState() {
    std::vector<Turn> turns(3);
    for (int i = 0; i < 3; i++) { turns[i].run.tokens = {20 + i}; }
    checkMatchesAKeptState(turns);
}

void previousContextOffThenOnUsesTheLastTurnLikeAKeptState() {
    std::vector<Turn> turns(3);
    turns[0].run.tokens = {30};
    turns[1].run.tokens = {31};
    turns[2].no_context = false; turns[2].run.tokens = {32};
    checkMatchesAKeptState(turns);
    // The turn after switching on saw the previous (no-context) turn's text.
    CHECK(g.seen[2].prompt_past == std::vector<int>({31}));
}

void promptsSamplingAbortsAndFailuresMatchAKeptState() {
    std::vector<Turn> turns;
    Turn a; a.no_context = false; a.prompt = "names"; a.run.tokens = {40}; turns.push_back(a);
    Turn b; b.no_context = false; b.temperature = 0.4f; b.run.tokens = {41}; turns.push_back(b);
    Turn c; c.no_context = false; c.prompt = "names"; c.abort_before = true; turns.push_back(c);
    Turn d; d.no_context = false; d.temperature = 0.4f; d.run.code = -8; turns.push_back(d);
    Turn e; e.no_context = false; e.run.abort_during = true; turns.push_back(e);
    Turn f; f.no_context = false; f.temperature = 0.4f; f.run.tokens = {42}; turns.push_back(f);
    Turn h; h.no_context = true; h.prompt = "names"; h.run.tokens = {43}; turns.push_back(h);
    Turn i; i.no_context = false; i.temperature = 0.6f; i.run.tokens = {44}; turns.push_back(i);
    checkMatchesAKeptState(turns);
}

void noContinuityIsCarriedFromOneModelToAnother() {
    freshFake();
    LoadedWhisperModel * first = LoadedWhisperModel::load(kFake, "a.bin");
    Turn t; t.no_context = false; t.temperature = 0.4f; t.run.tokens = {50}; t.run.text = " a";
    transcribe(first, t);
    transcribe(first, t);
    delete first; // released or switched away
    LoadedWhisperModel * second = LoadedWhisperModel::load(kFake, "b.bin");
    transcribe(second, t);
    CHECK(g.seen.back().prompt_past.empty());
    CHECK(g.seen.back().rng0 == 0);
    delete second;
    checkEverythingFreedOnce();
}

void theSameModelLoadedAgainStartsFresh() {
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "a.bin");
    Turn t; t.no_context = false; t.run.tokens = {60};
    transcribe(model, t);
    delete model;
    model = LoadedWhisperModel::load(kFake, "a.bin");
    transcribe(model, t);
    CHECK(g.seen.back().prompt_past.empty());
    delete model;
    checkEverythingFreedOnce();
}

void aReleaseOrSwitchWaitingForTheTranscriptionFindsNoStateInUse() {
    // A release or model switch requested during a transcription waits for
    // it (WhisperModelContext's transcription lock). When transcribe()
    // returns, its state is already freed, so the waiting free touches only
    // the model and its continuity, each once.
    freshFake();
    LoadedWhisperModel * model = LoadedWhisperModel::load(kFake, "a.bin");
    Turn t; t.run.abort_during = true; // the release raises the abort flag
    TranscriptionResult r = transcribe(model, t);
    CHECK(r.status == TranscriptionStatus::Aborted);
    CHECK(g.states.empty());
    delete model;
    LoadedWhisperModel * other = LoadedWhisperModel::load(kFake, "b.bin");
    Turn u; u.run.text = " b";
    CHECK(transcribe(other, u).status == TranscriptionStatus::Success);
    delete other;
    checkEverythingFreedOnce();
}

struct Test { const char * name; void (*fn)(); };

const Test kTests[] = {
    {"successfulTranscriptionFreesItsStateAndKeepsTheModel", successfulTranscriptionFreesItsStateAndKeepsTheModel},
    {"successWithNoSpeechIsAnEmptySuccess", successWithNoSpeechIsAnEmptySuccess},
    {"diagnosticsBelongToTheRunAndAreCopiedBeforeItsStateIsFreed", diagnosticsBelongToTheRunAndAreCopiedBeforeItsStateIsFreed},
    {"stateCreationFailureRunsNothingAndKeepsTheContinuity", stateCreationFailureRunsNothingAndKeepsTheContinuity},
    {"attentionCacheAllocationFailureFreesTheStateOnce", attentionCacheAllocationFailureFreesTheStateOnce},
    {"ordinaryInferenceFailureIsADecodeFailure", ordinaryInferenceFailureIsADecodeFailure},
    {"abortBeforeInferenceIsAnAbort", abortBeforeInferenceIsAnAbort},
    {"abortDuringInferenceIsAnAbort", abortDuringInferenceIsAnAbort},
    {"loadFailuresFreeWhatWasAllocated", loadFailuresFreeWhatWasAllocated},
    {"consecutiveTranscriptionsCreateAndFreeOneStateEach", consecutiveTranscriptionsCreateAndFreeOneStateEach},
    {"previousContextOnMatchesAKeptState", previousContextOnMatchesAKeptState},
    {"previousContextOffMatchesAKeptState", previousContextOffMatchesAKeptState},
    {"previousContextOffThenOnUsesTheLastTurnLikeAKeptState", previousContextOffThenOnUsesTheLastTurnLikeAKeptState},
    {"promptsSamplingAbortsAndFailuresMatchAKeptState", promptsSamplingAbortsAndFailuresMatchAKeptState},
    {"noContinuityIsCarriedFromOneModelToAnother", noContinuityIsCarriedFromOneModelToAnother},
    {"theSameModelLoadedAgainStartsFresh", theSameModelLoadedAgainStartsFresh},
    {"aReleaseOrSwitchWaitingForTheTranscriptionFindsNoStateInUse", aReleaseOrSwitchWaitingForTheTranscriptionFindsNoStateInUse},
};

} // namespace

int main() {
    int failedTests = 0;
    int ran = 0;
    for (const auto & test : kTests) {
        const int before = g_failures;
        std::printf("[ RUN ] %s\n", test.name);
        test.fn();
        ran++;
        if (g_failures != before) {
            failedTests++;
            std::printf("[ FAIL] %s\n", test.name);
        } else {
            std::printf("[  OK ] %s\n", test.name);
        }
    }
    std::printf("%d tests, %d checks, %d failed tests\n", ran, g_checks, failedTests);
    if (ran == 0 || g_checks == 0) {
        std::printf("no tests ran\n");
        return 1;
    }
    return failedTests == 0 ? 0 : 1;
}
