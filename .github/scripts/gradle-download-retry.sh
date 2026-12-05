#!/usr/bin/env bash
# Runs ./gradlew with the given arguments. When the run failed because a
# library server refused a download for the moment (Maven Central answers
# HTTP 429 Too Many Requests to busy GitHub machines), waits and runs the same
# command again. Such a failure happens while Gradle gathers the libraries,
# before the task that needed them runs, so no test is repeated. Any other
# failure is returned at once.
set -uo pipefail

attempts=4
log="$(mktemp)"
for attempt in $(seq 1 "$attempts"); do
  ./gradlew "$@" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  if [ "$status" -eq 0 ]; then
    exit 0
  fi
  if [ "$attempt" -eq "$attempts" ] || ! grep -q "Received status code 429 from server" "$log"; then
    exit "$status"
  fi
  sleep $((attempt * 60))
done
