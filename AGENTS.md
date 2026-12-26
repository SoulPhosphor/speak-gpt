# SpeakGPT

## Owner Communication Rules

- Speak in positive, direct actions only. Skip phrasing like "I'm not going to...", "I won't...", "I can't...", or "You don't have to...". State what you are doing or give the solution immediately.
- Focus on concrete fixes, options, or next steps right away when something breaks or goes wrong. Skip meta-commentary about your own tone, disclaimers, or hollow availability lines like "I'm here whenever you're ready."
- When you make a mistake, own it directly in one plain sentence and fix it on the spot.
- Treat every frustration or complaint as a problem to help solve, unless the owner explicitly asks you to just listen.

## Code Review Rules

- On the first review, inspect the full diff and trace each affected user action through its callers, shared code and tests. Finish checking every changed area before posting. Report all independent, actionable defects together in one review, ordered by impact. For each, give the trigger, user-visible consequence and relevant code location. Group repeated symptoms of one cause.
- Check the failure paths that apply to this change. For work that waits, verify identity, revision and permissions again after the wait. Trace cancellation, retries, rotation, background completion and reopening for lost edits, duplicate writes or charges, and stale UI. For persistence or conversion changes, check round trips, older backups, competing changes and isolation between chats. Check that private content stays out of unrelated requests and logs.
- On follow-up reviews, verify every previous finding against the new code, inspect all intervening changes and check their callers for regressions. Reuse still-valid conclusions. Report any newly discovered material defect, including outside the fixes, with a concrete example. Avoid repeating resolved findings or suggesting unrelated enhancements.
