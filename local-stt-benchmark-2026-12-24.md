# On-Device English Speech-to-Text Comparison (December 24, 2026)

Offline host benchmark comparing **Whisper `small.en`** (with the punctuation guidance added in [#364](https://github.com/SoulPhosphor/speak-gpt/pull/364)) against **Moonshine v2** (Small & Medium streaming) and **NVIDIA Parakeet TDT 0.6B v2 (int8)** on long continuous English speech and simulated summer box-fan background noise.

These measurements are host-CPU evidence gathered before deciding whether to add a second optional on-device speech engine alongside Whisper. Real Android device latency, thermal behavior, and allocator overhead remain to be verified if integration proceeds.

---

## Test Setup

- **Host environment:** Linux x86_64 VM, 4 CPU threads across all engines, CPU-only inference.
- **Memory measurement:** Each engine ran in an isolated process; idle RSS (`VmRSS` after model load) and peak RSS (`VmHWM` during/after decoding) were read from `/proc/self/status`.
- **Models & runtimes tested:**
  1. **Whisper `small.en`** — `ggml-small.en.bin` (466 MB), pinned `whisper.cpp` (`8a9ad7844d6e2a10cddf4b92de4089d7ac2b14a9`) with SpeakGPT's per-transcription working-state free (`LoadedWhisperModel` pattern), beam search (`beam_size = 5`, `temperature = 0.0`, `no_context = true`), and PR #364's built-in punctuation guidance prompt (`"Hello, how are you? I'm doing well. Let's get started."`).
  2. **Moonshine v2 Small Streaming** — `small-streaming-en/quantized_26_11_02` (135.9 MB across ONNX/ORT + tokenizer files), `moonshine-voice` Python/native runtime.
  3. **Moonshine v2 Medium Streaming** — `medium-streaming-en/quantized_26_11_02` (256.8 MB), `moonshine-voice` Python/native runtime.
  4. **NVIDIA Parakeet TDT 0.6B v2 (int8)** — `sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8` (631 MB uncompressed: 623 MB encoder, 7.0 MB decoder, 1.7 MB joiner), `sherpa-onnx` 2.0.4, greedy search, `nemo_transducer`. Tested both **unchunked** (full 59–74 s clip in one pass) and **chunked into 25-second pieces**.

- **Audio clips (16 kHz mono 16-bit PCM):**
  1. **Clean run-on monologue (`59.14 s`, ~245 words, 10 sentences):** Fast, continuous conversational English with minimal pauses between sentences.
  2. **Clean tricky punctuation (`73.99 s`):** Contains decimals (`3.14`, `2.5`, `10.5`), initials/abbreviations (`Dr. J. K. Smith`, `US`), questions, a self-correction (`"Tuesday. No wait, Thursday afternoon."`), and a deliberate mid-sentence thinking pause.
  3. **Moderate box-fan noise (`59.14 s`, ~10 dB SNR):** Clip 1 mixed with broadband pink/brown airflow noise, subtle 17.5 Hz blade modulation, and 60/120/180 Hz motor hum.
  4. **Loud box-fan noise (`59.14 s`, ~4 dB SNR):** Clip 1 mixed with strong nearby fan noise.
  5. **Pure fan noise (`5.00 s`, no speech):** Same box-fan noise alone at moderate level to test hallucination resistance.

---

## Side-by-Side Summary

| Engine | Disk Size | Load Time | Idle RAM (Loaded) | Peak RAM (Decoding) | Speed (59 s clip) | Clean Punctuation (59 s run-on) | Loud Fan Noise (~4 dB SNR) | Pure Fan Noise (5 s) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Whisper `small.en`** *(PR #364 prompt)* | 466 MB | 5.7 s | 476 MB *(working state freed after turn)* | **1,006 MB** | 38.9–41.1 s *(0.66–0.69× RTF)* | **Strong** (9 `.`, 1 `?`, clean caps; preserves decimals & mid-sentence pause) | Accurate words, **periods reverted to commas** (2 `.`, 1 `?`) | `[waves]` *(removed by transcript cleanup)* |
| **Moonshine v2 Small** | 136 MB | 1.1 s | 410 MB | **593 MB** | 9.6–10.1 s *(0.16–0.17× RTF)* | **Poor on continuous speech** — repeated words at chunk seams & missing periods | Accurate words, **same seam repeats & missing periods** | Empty (99 ms, 0 hallucinations) |
| **Moonshine v2 Medium** | 257 MB | 0.7 s | 697 MB | **913 MB** | 15.1–19.1 s *(0.26–0.32× RTF)* | **Poor on continuous speech** — seam repeats, lowercase `i`, only 2 periods | Accurate words, **same seam repeats & lowercase `i`** | Empty (92 ms, 0 hallucinations) |
| **Parakeet TDT 0.6B v2 (int8)** *(unchunked 59–74 s)* | 631 MB | 6.3 s | 804 MB | **2,160 MB** | 7.2–9.3 s *(0.12–0.16× RTF)* | **Best** — all periods, capitals, `6:30`, `Dr. J.K. Smith`, `3.14`, `2.5`, `10.5` | **Best** — kept every period, capital, and `6:30` | Empty (560 ms, 0 hallucinations) |
| **Parakeet TDT 0.6B v2 (int8)** *(25 s chunks)* | 631 MB | ~6.3 s | 844 MB | **1,285 MB** | **7.9 s** *(0.13× RTF)* | **Best** — preserved full punctuation & formatting across chunks | **Best** — kept every period, capital, and `6:30` | Empty |

*(RTF = decode seconds divided by audio seconds; lower is faster.)*

---

## Detailed Observations

### 1. NVIDIA Parakeet TDT 0.6B v2 (int8)
- **Speed:** Fastest engine tested (**7.2–7.9 s** for a 59 s clip, roughly **5× faster** than Whisper `small.en` on the same 4 CPU cores). For 3–5 minute recordings decoded in ~25-second pieces while speaking, post-Stop wait time would be minimal.
- **Accuracy & punctuation:** Best overall on both clean speech and loud box-fan noise. Automatically formatted times (`6:30` with a colon instead of `6 30` or `6.30`), preserved `Dr. J.K. Smith`, `3.14`, `2.5`, and `10.5`, and produced zero hallucinations on pure fan noise.
- **One minor punctuation trade-off:** On the deliberate mid-sentence thinking pause in Clip 2 (`"like right in the middle of a thought, I definitely do not want..."`), Parakeet inserted a period (`"...middle of a thought. I definitely..."`), whereas Whisper kept it as a comma.
- **Critical RAM finding — chunking is mandatory:**
  - Feeding a full 59–74 s clip in one pass pushed ONNX Runtime RSS from **804 MB** up to **2,160 MB** (quadratic encoder self-attention over full clip length + cached memory arena).
  - Splitting the same 59 s clip into **25-second chunks** cut peak RSS to **1,285 MB** (loaded: 844 MB → chunk 1: 1,091 MB → chunk 2: 1,249 MB → chunk 3: 1,285 MB) with virtually identical speed (7.9 s total).
  - Note: Naive hard-cut chunking without overlap introduced two minor boundary capitalization/period slips (`"...to his Place."`, `"...trip we are. Planning for next spring."`). Reusing SpeakGPT's overlap-based window joiner (`SpeechWindows` or pause-aware chunking) would avoid mid-phrase cuts.

### 2. Moonshine v2 (Small & Medium Streaming)
- **Strengths:** Fast model load (0.7–1.1 s), fast CPU decoding (2.3–4× faster than Whisper `small.en`), zero hallucinations on pure fan noise (~95 ms), and surprisingly strong word recognition even under ~4 dB box-fan noise. Small stayed under 600 MB peak RSS.
- **Dealbreaker for 3–5 minute continuous monologues:** Moonshine v2's built-in streaming segmentation repeatedly split mid-sentence during nonstop speech, producing duplicate/garbled words at internal boundaries even on clean audio, along with lowercase `i`s and missing periods. Observed examples on the clean 59 s clip:
  - Small: `"empty in Empty anyway"`, `"move his. his. Desk"`, `"t entangled cables"`, `"multi-tool. Multi-tool."`, `"planning to do. planning for next spring"`
  - Medium: `"empty anyway empty anyway"`, `"move his His. Desk"`, `"tangles entangled cables"`, `"multi-tool. Multi-tool That barely fit"`, `"planning for planning for next spring"`, plus lowercase `"because i have been..."` / `"so i rushed..."`
- **Memory note:** Moonshine v2 Medium still peaked at **913 MB** RSS (close to Whisper `small.en`'s 1,006 MB), so it did not deliver a major RAM win at Medium quality.

### 3. Whisper `small.en` (Baseline with PR #364 Punctuation Guidance)
- **Clean speech:** Strong accuracy and sentence punctuation across both 1-minute and 3+ minute clips once primed with `"Hello, how are you? I'm doing well. Let's get started."`.
  - Clean 59 s run-on clip: **0 periods** (empty prompt) → **9 periods + 1 `?`** (with punctuation guidance, both alone and combined with bare comma list `"Phosphor, lorebook, Silero"`).
  - Clean 3m24s distinct clip: **11 periods + 1 `?`** in Minute 3.
  - Clean 3m repeated run-on clip: **24 periods + 3 `?`** across all 3 minutes (**8 periods + 1 `?`** in Minute 3).
  - *Note on `carry_initial_prompt`:* Backporting `whisper.cpp`'s `carry_initial_prompt` was tested and **intentionally discarded** because re-injecting the greeting onto mid-sentence rolling context in later 30-second blocks caused Minute 3 punctuation to collapse (dropping from 8 periods to 0 on the 3m run-on clip, and from 11 periods to 3 on the 3m24s clip).
- **Fan noise:** Kept words highly accurate even at ~4 dB SNR, but loud fan noise caused Whisper's punctuation to revert to comma-splicing (2 periods + 1 `?` on the 59 s loud-fan clip). Pure fan noise produced `[waves]`, which SpeakGPT's transcript cleanup removes.
- **Unique advantages retained:** Supports **Initial prompt** for custom names/jargon natively, handles deliberate mid-sentence pauses best, and frees its ~500–690 MB working state immediately after every transcription (returning to ~476 MB loaded, or 0 MB after idle unload).

---

## Integration Notes (If Adding Parakeet TDT v2 Later)

If an optional second local speech engine is pursued later, **Parakeet TDT 0.6B v2 (int8)** is the clear candidate ahead of Moonshine v2 for long English dictation:

1. **Reuse existing voice infrastructure:** Microphone capture (`AudioRecord`), Bluetooth routing, VAD (Silero/WebRTC/Energy), hands-free loop, `SpeechWindows` overlap joining (with ~25 s windows to cap peak RAM near ~1.28 GB), idle unload (`WhisperIdleRelease`), search-model memory yield (`VoiceMemoryRelief`), and retry-with-preserved-audio can all stay shared behind a thin local-STT engine interface.
2. **Native library hygiene:** SpeakGPT already bundles ONNX Runtime on Android (for Silero VAD and memory search). Any Parakeet integration via `sherpa-onnx` or direct ONNX Runtime sessions must verify there are no duplicate/conflicting `libonnxruntime.so` binaries or unnecessary APK bloat.
3. **Minimal UI impact:** Parakeet requires none of Whisper's decoding sliders (`Beam size`, `Temperature`, `Suppress blank`, `Single segment`, `Punctuation guidance`, `Initial prompt`, `Use previous context`). It can appear simply as another downloadable model in the on-device speech models screen, with the Whisper decoding section hidden or marked Whisper-only when Parakeet is active.
4. **Custom vocabulary trade-off:** Parakeet lacks Whisper's `Initial prompt`; users who rely on rare names/jargon would either keep Whisper available or use an optional post-transcription word replacement list.
5. **Required device checks before shipping:** Measure actual Android arm64 peak PSS/RSS on 25-second chunks (including interaction with EmbeddingGemma search indexing), check phone thermal/battery behavior over 5-minute turns, and verify real-world microphone + physical fan audio on device.
