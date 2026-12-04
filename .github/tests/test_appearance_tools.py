import importlib.util
from pathlib import Path
import tempfile
import unittest
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]


def module(name):
    spec = importlib.util.spec_from_file_location(name, ROOT / '.github/scripts' / (name + '.py'))
    result = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(result)
    return result


class ScreenshotComparisonTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        root = Path(self.temporary.name)
        self.before = root / 'before'
        self.after = root / 'after'
        self.before.mkdir()
        self.after.mkdir()
        self.output = root / 'diff'
        self.compare = module('compare-appearance-snapshots').compare

    def image(self, directory, rgba=(20, 30, 40, 255)):
        Image.new('RGBA', (4, 4), rgba).save(directory / 'field.png')

    def test_identical_pixels_pass(self):
        self.image(self.before)
        self.image(self.after)
        self.assertEqual((1, 0), self.compare(self.before, self.after, self.output))

    def test_a_single_pixel_change_fails(self):
        self.image(self.before)
        self.image(self.after)
        with Image.open(self.after / 'field.png') as image:
            image.putpixel((3, 3), (21, 30, 40, 255))
            image.save(self.after / 'field.png')
        self.assertEqual((1, 1), self.compare(self.before, self.after, self.output))
        self.assertTrue((self.output / 'field.png').exists())

    def test_an_alpha_only_change_fails(self):
        self.image(self.before)
        self.image(self.after, (20, 30, 40, 254))
        self.assertEqual((1, 1), self.compare(self.before, self.after, self.output))

    def test_missing_image_and_empty_run_fail(self):
        self.image(self.before)
        with self.assertRaises(ValueError):
            self.compare(self.before, self.after, self.output)
        self.image(self.after)
        Image.new('RGBA', (4, 4)).save(self.before / 'extra.png')
        self.assertEqual((2, 1), self.compare(self.before, self.after, self.output))


class LayoutPreservationTest(unittest.TestCase):
    def test_current_extraction_preserves_the_complete_layout_contract(self):
        count, errors = module('verify-appearance-extraction').verify(ROOT)
        self.assertGreater(count, 0)
        self.assertEqual([], errors)


if __name__ == '__main__':
    unittest.main()
