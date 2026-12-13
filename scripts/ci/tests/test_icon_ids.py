"""
ICO-03: the icon picker's IDs are user data (a category or account stores the name), so whatever artwork the files
hold later, every ID the picker offers must keep resolving to a drawable, and no drawable may be left out of the picker.
"""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
PICKER = ROOT / "temp/legacy-code/src/main/java/com/ivy/legacy/legacy/ui/theme/modal/ChooseIconModal.kt"
DRAWABLES = ROOT / "shared/ui/core/src/main/res/drawable"


class IconIdsTest(unittest.TestCase):
    def test_every_picker_id_has_a_drawable_and_every_vue_drawable_is_in_the_picker(self):
        listed = set(re.findall(r'"(ic_vue_[a-z0-9_]+)"', PICKER.read_text(encoding="utf-8")))
        files = {p.stem for p in DRAWABLES.glob("ic_vue_*.xml")}
        self.assertEqual(sorted(listed - files), [], "the picker offers an icon that has no file")
        self.assertEqual(sorted(files - listed), [], "an icon file the picker does not offer")
        self.assertGreater(len(listed), 300)


if __name__ == "__main__":
    unittest.main()
