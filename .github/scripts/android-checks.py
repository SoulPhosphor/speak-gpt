"""Classify PR paths and validate the exact set of successful Android jobs."""
import json
import os
import subprocess
import sys

ROOT = "app/src/main/java/org/teslasoft/assistant/"
SHARDS = ("storage", "recall", "index", "ui", "voice")


def classify(paths):
    # Only known isolated changes can opt out. Build files, .github/**,
    # manifests, shared code, new paths and empty diffs run both suites.
    core = hands_free = not paths
    for path in paths:
        if path.startswith((".github/", "gradle/")):
            return True, True
        if (path.startswith(("app/src/test/java/", "docs/"))
                or (path.endswith(".md") and ("/" not in path or path.startswith(("tests/", "completed/", "legacy/"))))
                or path in (ROOT + "theme/Palettes.kt", ROOT + "theme/PaletteEdge.kt",
                            ROOT + "ui/activities/ColorThemeActivity.kt",
                            ROOT + "ui/activities/AppearanceActivity.kt",
                            "app/src/main/res/values/colors.xml")):
            continue
        if path.startswith((ROOT + "preferences/backup/", ROOT + "preferences/chatstore/",
                            ROOT + "preferences/memory/", ROOT + "conversation/index/")):
            core = True
        else:
            return True, True
    return core, hands_free


def check(needs):
    outputs = needs["changes"]["outputs"]
    core, hands_free = outputs["core"], outputs["hands_free"]
    if any(flag not in ("true", "false") for flag in (core, hands_free)):
        raise ValueError("Missing or invalid path decision")
    if os.environ["GITHUB_EVENT_NAME"] != "pull_request" and (core, hands_free) != ("true", "true"):
        raise ValueError("All Android suites are mandatory outside PRs")
    required = {"changes": True, "test": True, "build-x86": "true" in (core, hands_free),
                "hands-free-notification": hands_free == "true"}
    required.update({name: core == "true" for name in SHARDS})
    if needs.keys() != required.keys():
        raise ValueError("Unexpected dependencies: " + str(needs.keys() ^ required.keys()))
    for name, run in required.items():
        expected = "success" if run else "skipped"
        result = needs[name]["result"]
        if result != expected:
            raise ValueError(f"{name}: expected {expected}, got {result}")
        print(name, result)


if __name__ == "__main__":
    if sys.argv[1] == "gate":
        check(json.loads(os.environ["NEEDS"]))
    elif sys.argv[1] == "paths":
        paths = []
        if os.environ["GITHUB_EVENT_NAME"] == "pull_request":
            # The PR merge commit's first parent is the exact tested base.
            # Disable rename detection so both old and new paths are checked.
            diff = subprocess.check_output(["git", "diff", "--name-only", "--no-renames",
                                            "-z", "HEAD^1", "HEAD", "--"])
            paths = [os.fsdecode(p) for p in diff.split(b"\0") if p]
        core, hands_free = classify(paths)
        print(f"core={str(core).lower()}")
        print(f"hands_free={str(hands_free).lower()}")
    else:
        sys.exit("Expected paths or gate")
