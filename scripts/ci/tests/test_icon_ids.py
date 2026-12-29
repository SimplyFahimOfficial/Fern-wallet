"""
ICO-03: the icon picker's IDs are user data (a category or account stores the name). Whatever artwork the files hold
later, every ID ever offered must keep resolving to a drawable and stay in the picker: docs/compat/icon-ids.txt is
the permanent list (IDs may be added, never removed), and the picker and the drawables must match it.
"""
import hashlib
import pathlib
import re
import unittest

import check_apk_policy

ROOT = pathlib.Path(__file__).resolve().parents[3]
PICKER = ROOT / "temp/legacy-code/src/main/java/com/fernwallet/wallet/ui/theme/modal/IconCatalog.kt"  # generated
DRAWABLES = ROOT / "shared/ui/core/src/main/res/drawable"
PINNED = ROOT / "docs/compat/icon-ids.txt"
ITEM_ICON = ROOT / "temp/legacy-code/src/main/java/com/fernwallet/legacy/legacy/ui/theme/components/ItemIcon.kt"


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

    def test_every_family_the_app_resolves_by_name_is_kept_by_the_shrinker(self):
        """ItemIcon.kt looks drawables up by name (getIdentifier); the shrinker can't see that, keep.xml must say so."""
        kept = check_apk_policy.kept_icon_prefixes()
        resolved = set(re.findall(r'"(ic_[a-z0-9]+_)', ITEM_ICON.read_text(encoding="utf-8")))
        resolved |= set(re.findall(r'"(ic_[a-z0-9]+_)', PICKER.read_text(encoding="utf-8")))
        self.assertTrue(resolved, "ItemIcon.kt and the picker no longer name an icon family: update this test")
        self.assertEqual(sorted(f for f in resolved if not f.startswith(kept)), [],
                         "an icon family is looked up by name but not kept: add it to app/src/main/res/raw/keep.xml")

    def test_all_kept_icons_are_in_the_one_directory_the_release_gate_scans(self):
        kept = check_apk_policy.kept_icon_prefixes()
        stray = []
        for path in ROOT.rglob("*"):
            parts = path.relative_to(ROOT).parts
            if "build" in parts or ".git" in parts or path.is_dir() or not path.parent.name.startswith("drawable"):
                continue
            # A brand override is fine when its neutral twin is in the scanned directory: the gate checks by name.
            twin = path.parent == ROOT / "app/src/brandLogos/res/drawable" and (DRAWABLES / path.name).is_file()
            if path.name.startswith(kept) and path.parent != DRAWABLES and not twin:
                stray.append(str(path.relative_to(ROOT)))
        self.assertEqual(stray, [], "move it to shared/ui/core/src/main/res/drawable or make check_apk_policy.py scan it")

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
