# Memory Reliability Audit

Snapshot of [origin/main](https://github.com/soulphosphor/speak-gpt/tree/2ee311f1ce9000f07632c87db9f94bffcb0edc35) on December 12, 2026. Audit only. Line numbers refer to this snapshot. Findings marked **traced** follow production code, not observed phone failures. Examples are synthetic. Recommendations are not approvals to change behavior.

## A Scan Can Succeed Without Reading the Answer Correctly

**Traced, high priority.** Give the associative scanner a JSON object such as `{"memory":[{"content":"Prefers tea","scope":"real_life"}]}` or `{"memories":"wrong shape"}`. ArchivistResponseParser.kt 143–164, 224–239 uses optional arrays. Missing or wrongly shaped arrays can produce zero results and zero drops. ArchivistRequestExecutor.kt 140–170 accepts a normal return. Even actual dropped entries (invalid scope, blank content, overflow after 40 valid memories per response) only warn at Archivist.kt 1877–80. With no other failure the empty result can reach commitScanRange with a new bookmark (1593–1606). The next incremental scan can pass right over it. This does not establish how often providers do it.

Require an identifiable response matching the requested operation. Distinguish explicit empty arrays from bad structure, partial loss and unknown output. Allow valid edit-only responses per protocol. Repair once, then keep only the affected section retryable. Test the persisted bookmark after restart, not just the parser. A valid empty answer can still miss meaning and needs a separate quality test.

