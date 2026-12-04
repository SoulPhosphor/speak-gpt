#!/usr/bin/env bash
# Render the original and proposed APK with the identical debug-only harness.
set -euo pipefail
root="$(git rev-parse --show-toplevel)"
results="${RUNNER_TEMP:-/tmp}/appearance-results"
before_tree="${RUNNER_TEMP:-/tmp}/appearance-before"
base="$(python3 -c 'import json; print(json.load(open(".github/appearance/extraction-catalog.json"))["baseline_commit"])')"
mkdir -p "$results"
git worktree add --detach "$before_tree" "$base"

# The baseline receives only the test harness. Its production source/resources
# remain exactly those of the recorded original commit.
for relative in \
    app/src/debug/java/org/teslasoft/assistant/ui/style/AppearanceSnapshotActivity.kt \
    app/src/androidTest/java/org/teslasoft/assistant/ui/style/AppearanceSnapshotsInstrumentedTest.kt \
    app/src/androidTest/java/org/teslasoft/assistant/ui/style/AppearanceScreenFixtures.kt \
    app/src/androidTest/java/org/teslasoft/assistant/ui/style/LiveAppearanceSnapshotsInstrumentedTest.kt \
    app/src/androidTest/assets/appearance/activities.json \
    app/src/androidTest/assets/appearance/layouts.txt; do
    mkdir -p "$before_tree/$(dirname "$relative")"
    cp "$root/$relative" "$before_tree/$relative"
done
python3 - "$before_tree" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1])/'app/src/debug/AndroidManifest.xml'
s=p.read_text().replace('    </application>', '''        <activity
            android:name="org.teslasoft.assistant.ui.style.AppearanceSnapshotActivity"
            android:exported="false" />
    </application>''')
p.write_text(s)
PY

for phase in before after; do
    if [ "$phase" = before ]; then source_tree="$before_tree"; else source_tree="$root"; fi
    (
        cd "$source_tree"
        ./gradlew --no-daemon --max-workers=1 -PrecoveryInstrumentationAbi=x86_64 \
            assembleDebug assembleDebugAndroidTest
        # Each phase starts with the same empty application state.
        adb uninstall com.soulphosphor.phosphorshines.test >/dev/null 2>&1 || true
        adb uninstall com.soulphosphor.phosphorshines >/dev/null 2>&1 || true
        adb install -t app/build/outputs/apk/debug/app-debug.apk
        adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
        adb shell am instrument -w -r \
            -e class org.teslasoft.assistant.ui.style.AppearanceSnapshotsInstrumentedTest,org.teslasoft.assistant.ui.style.LiveAppearanceSnapshotsInstrumentedTest \
            com.soulphosphor.phosphorshines.test/androidx.test.runner.AndroidJUnitRunner \
            | tee "$results/$phase-instrumentation.txt"
        # adb/am can return zero even when AndroidJUnitRunner reports failure.
        grep -Eq '^OK \([1-9][0-9]* tests?\)' "$results/$phase-instrumentation.txt"
        ! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED|Process crashed' "$results/$phase-instrumentation.txt"
        adb pull \
            /sdcard/Android/data/com.soulphosphor.phosphorshines/files/appearance-snapshots \
            "$results/$phase"
    )
done
python3 "$root/.github/scripts/compare-appearance-snapshots.py" \
    "$results/before" "$results/after" "$results/differences"
