"""
ICO-03: the icon picker's IDs are user data (a category or account stores the name). Whatever artwork the files hold
later, every ID ever offered must keep resolving to a drawable and stay in the picker: docs/compat/icon-ids.txt is
the permanent list (IDs may be added, never removed), and the picker and the drawables must match it.
"""
import hashlib
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
PICKER = ROOT / "temp/legacy-code/src/main/java/com/ivy/legacy/legacy/ui/theme/modal/ChooseIconModal.kt"
DRAWABLES = ROOT / "shared/ui/core/src/main/res/drawable"
PINNED = ROOT / "docs/compat/icon-ids.txt"


# sha256 of the 305 original IDs (sorted, one per line, trailing newline) as shipped before PR-10 (2acf83c). Editing,
# removing or renaming one of them in the list changes this hash, so a swap that keeps the count still fails.
ORIGINAL_SHA256 = "e33a2dc61cf29c8f246850de10d939117615efe51d5adde13ce2acbf888de4ea"
ORIGINAL_MARK = "# --- original"
ADDED_MARK = "# --- added"


def sections() -> tuple[list[str], list[str]]:
    original, added, current = [], [], None
    for line in PINNED.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line.startswith(ORIGINAL_MARK):
            current = original
        elif line.startswith(ADDED_MARK):
            current = added
        elif line and not line.startswith("#") and current is not None:
            current.append(line)
    return original, added


def pinned_ids() -> set[str]:
    original, added = sections()
    return set(original) | set(added)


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

    def test_the_original_305_ids_are_intact(self):
        original, _ = sections()
        digest = hashlib.sha256(("\n".join(sorted(original)) + "\n").encode()).hexdigest()
        self.assertEqual(len(original), 305)
        self.assertEqual(digest, ORIGINAL_SHA256, "an original icon ID was changed, removed or renamed")

    def test_added_ids_are_new_and_well_formed(self):
        original, added = sections()
        self.assertEqual(set(original) & set(added), set())
        self.assertTrue(all(re.fullmatch(r"ic_vue_[a-z0-9_]+", i) for i in original + added))


if __name__ == "__main__":
    unittest.main()
