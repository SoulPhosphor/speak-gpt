# SpeakGPT

## Code Review Rules

- On the first review, inspect the full diff and trace each affected user action through its callers, shared code and tests. Finish checking every changed area before posting. Report all independent, actionable defects together in one review, ordered by impact. For each, give the trigger, user-visible consequence and relevant code location. Group repeated symptoms of one cause.
- Check the failure paths that apply to this change. For work that waits, verify identity, revision and permissions again after the wait. Trace cancellation, retries, rotation, background completion and reopening for lost edits, duplicate writes or charges, and stale UI. For persistence or conversion changes, check round trips, older backups, competing changes and isolation between chats. Check that private content stays out of unrelated requests and logs.
- On follow-up reviews, verify every previous finding against the new code, inspect all intervening changes and check their callers for regressions. Reuse still-valid conclusions. Report any newly discovered material defect, including outside the fixes, with a concrete example. Avoid repeating resolved findings or suggesting unrelated enhancements.
