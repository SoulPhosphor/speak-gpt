"""Exercise Android gate decisions without an emulator or GitHub runner."""
import contextlib
import io
import itertools
import os
import runpy
import unittest
from pathlib import Path
from unittest.mock import patch

policy = runpy.run_path(str(Path(__file__).with_name("android-checks.py")))


class AndroidChecksTest(unittest.TestCase):
    def test_paths(self):
        classify = policy["classify"]
        for path in ("build.gradle", "settings.gradle", "gradle.properties", "gradle/wrapper/a",
                     ".github/scripts/a", ".github/README.md", "app/build.gradle",
                     "app/src/main/AndroidManifest.xml", "app/src/androidTest/a",
                     policy["ROOT"] + "service/HandsFree.kt", "unknown"):
            self.assertEqual((True, True), classify(["README.md", path]), path)
        self.assertEqual((True, True), classify([]))
        self.assertEqual((True, False), classify([policy["ROOT"] + "preferences/backup/A.kt"]))
        self.assertEqual((False, False), classify(["README.md", policy["ROOT"] + "theme/Palettes.kt"]))

    @patch.dict(os.environ, GITHUB_EVENT_NAME="pull_request")
    def test_only_planned_skips_pass(self):
        with contextlib.redirect_stdout(io.StringIO()):
            for core, hands in itertools.product((True, False), repeat=2):
                required = {"test": True, "changes": True, "build-x86": core or hands,
                            "hands-free-notification": hands}
                required.update(dict.fromkeys(policy["SHARDS"], core))
                needs = {k: {"result": "success" if v else "skipped"} for k, v in required.items()}
                flags = {"core": str(core).lower(), "hands_free": str(hands).lower()}
                needs["changes"]["outputs"] = flags
                check = policy["check"]
                check(needs)
                for name, job in needs.items():
                    for result in ("failure", "cancelled", "success", "skipped", "", None):
                        if result != job["result"]:
                            with self.assertRaises(ValueError):
                                check({**needs, name: {**job, "result": result}})
                    with self.assertRaises((KeyError, ValueError)):
                        check({k: v for k, v in needs.items() if k != name})
                for flag in flags:
                    with patch.dict(flags, {flag: ""}), self.assertRaises(ValueError):
                        check(needs)
                if not (core and hands):
                    with patch.dict(os.environ, GITHUB_EVENT_NAME="push"), self.assertRaises(ValueError):
                        check(needs)


if __name__ == "__main__":
    unittest.main()
