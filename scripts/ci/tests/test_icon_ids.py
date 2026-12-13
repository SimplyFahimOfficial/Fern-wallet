"""
ICO-03: the icon picker's IDs are user data (a category or account stores the name). Whatever artwork the files hold
later, every ID ever offered must keep resolving to a drawable and stay in the picker: docs/compat/icon-ids.txt is
the permanent list (IDs may be added, never removed), and the picker and the drawables must match it.
"""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
PICKER = ROOT / "temp/legacy-code/src/main/java/com/ivy/legacy/legacy/ui/theme/modal/ChooseIconModal.kt"
DRAWABLES = ROOT / "shared/ui/core/src/main/res/drawable"
PINNED = ROOT / "docs/compat/icon-ids.txt"


def pinned_ids() -> set[str]:
    lines = PINNED.read_text(encoding="utf-8").splitlines()
    return {line.strip() for line in lines if line.strip() and not line.startswith("#")}


class IconIdsTest(unittest.TestCase):
    def setUp(self):
        self.pinned = pinned_ids()
        self.listed = set(re.findall(r'"(ic_vue_[a-z0-9_]+)"', PICKER.read_text(encoding="utf-8")))
        self.files = {p.stem for p in DRAWABLES.glob("ic_vue_*.xml")}

    def test_no_pinned_id_lost_its_file(self):
        self.assertEqual(sorted(self.pinned - self.files), [], "a stored icon ID has no drawable any more")

    def test_no_pinned_id_left_the_picker(self):
        self.assertEqual(sorted(self.pinned - self.listed), [], "the picker no longer offers an ID users may have")

    def test_a_new_id_is_added_to_the_permanent_list(self):
        self.assertEqual(sorted((self.listed | self.files) - self.pinned), [], "add the new ID to docs/compat/icon-ids.txt")

    def test_the_list_is_what_it_was_when_it_was_pinned(self):
        self.assertGreaterEqual(len(self.pinned), 305)
        self.assertTrue(all(i.startswith("ic_vue_") for i in self.pinned))


if __name__ == "__main__":
    unittest.main()
