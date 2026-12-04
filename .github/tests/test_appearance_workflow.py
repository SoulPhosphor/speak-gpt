import fnmatch
from pathlib import Path
import re
import unittest

class AppearanceWorkflowPathsTest(unittest.TestCase):
    def test_runtime_code_and_build_inputs_trigger_preservation(self):
        workflow=(Path(__file__).resolve().parents[1]/'workflows/appearance-preservation.yml').read_text()
        trigger=workflow[:workflow.index('  workflow_dispatch:')]
        patterns=re.findall(r"^\s+- '([^']+)'$",trigger,re.M)
        for path in (
            'app/src/main/java/org/teslasoft/assistant/ui/style/UiAppearance.kt',
            'app/src/main/java/org/teslasoft/assistant/ui/views/RotationDialView.kt',
            'app/src/main/java/org/teslasoft/assistant/util/ProfileImageBinder.kt',
            'app/src/main/res/values/themes.xml',
            'app/build.gradle',
        ):
            with self.subTest(path=path):
                self.assertTrue(any(fnmatch.fnmatchcase(path,pattern) for pattern in patterns),path)
        self.assertFalse(any(fnmatch.fnmatchcase('ui-style-guide.md',pattern) for pattern in patterns))

if __name__=='__main__': unittest.main()
