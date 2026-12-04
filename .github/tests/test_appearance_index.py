import importlib.util
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT=Path(__file__).resolve().parents[1]/'scripts/update-ui-style-guide.py'
spec=importlib.util.spec_from_file_location('appearance_index',SCRIPT)
index=importlib.util.module_from_spec(spec)
spec.loader.exec_module(index)

class AppearanceIndexTest(unittest.TestCase):
    def test_index_preserves_distinct_values_and_api_qualified_styles(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            values=root/'app/src/main/res/values'
            values.mkdir(parents=True)
            (values/'themes.xml').write_text('<resources><style name="Widget.App.Example" parent=""><item name="android:padding">@dimen/example_padding</item></style></resources>')
            (values/'dimens.xml').write_text('<resources><dimen name="example_padding">14dp</dimen><dimen name="other_padding">16dp</dimen></resources>')
            qualified=root/'app/src/main/res/values-v31'
            qualified.mkdir()
            (qualified/'themes.xml').write_text('<resources><style name="Widget.App.Example" parent="Widget.App.Api31"/></resources>')
            text=index.resource_index(root)
            for expected in ('14dp','16dp','values-v31/themes.xml','Widget.App.Api31'):
                self.assertIn(expected,text)

    def test_check_rejects_a_resource_change_until_the_one_guide_is_updated(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            values=root/'app/src/main/res/values'
            values.mkdir(parents=True)
            resource=values/'dimens.xml'
            resource.write_text('<resources><dimen name="padding">14dp</dimen></resources>')
            guide=root/'ui-style-guide.md'
            guide.write_text('Owner guidance stays here.\n\n'+index.resource_index(root))
            command=[sys.executable,str(SCRIPT),'--root',str(root),'--check']
            self.assertEqual(0,subprocess.run(command,capture_output=True).returncode)
            resource.write_text(resource.read_text().replace('14dp','14.5dp'))
            self.assertNotEqual(0,subprocess.run(command,capture_output=True).returncode)
            self.assertEqual(0,subprocess.run(command[:-1],capture_output=True).returncode)
            self.assertTrue(guide.read_text().startswith('Owner guidance stays here.'))
            self.assertEqual(0,subprocess.run(command,capture_output=True).returncode)

if __name__=='__main__': unittest.main()
