"""
ICO-02: the icon picker's artwork comes only from the licensed sources in scripts/icons/picker_icons.tsv, one row per
stored ID, each with the verdict that lets it ship (or the reason a pictogram stands in for a logo). A hand-edited or
pasted file, generated text, or a logo without its evidence fails here.
"""
import csv
import hashlib
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
DRAWABLES = ROOT / "shared/ui/core/src/main/res/drawable"
TSV = ROOT / "scripts/icons/picker_icons.tsv"
LICENSES = (ROOT / "ICON_LICENSES.md").read_text(encoding="utf-8")
PINNED = ROOT / "docs/compat/icon-ids.txt"
MANIFEST = ROOT / "scripts/icons/picker_icons.sha256"
ATTRIBUTIONS = ROOT / "feature/attributions/src/main/java/com/fernwallet/attributions/AttributionsProvider.kt"

NOTES = {
    "material": "Material Symbols Rounded '{name}' (weight 500), Apache-2.0",
    "simpleicons": "Simple Icons 16.36.0 '{name}', CC0-1.0",
    "cryptoicons": "cryptocurrency-icons 0.18.1 black/{name}.svg, CC0-1.0",
}
VERDICTS = {"generic", "unrestricted", "licensed", "fallback"}


class Row:
    def __init__(self, cols):
        cols = cols + [""] * (6 - len(cols))
        self.id, self.source, self.name, self.slug, self.verdict, self.evidence = cols[:6]

    @property
    def brand(self):
        return self.id.startswith(("brands_", "crypto_"))


def rows():
    with TSV.open(encoding="utf-8") as f:
        return [Row(r) for r in csv.reader(f, delimiter="\t") if r and not r[0].startswith("#")]


def pinned_ids():
    return {line.strip() for line in PINNED.read_text(encoding="utf-8").splitlines()
            if line.strip().startswith("ic_vue_")}


class PickerIconSourcesTest(unittest.TestCase):
    def test_one_row_per_stored_id(self):
        ids = [f"ic_vue_{r.id}" for r in rows()]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual(set(ids), pinned_ids())

    def test_every_row_has_a_known_source_and_verdict(self):
        for r in rows():
            with self.subTest(r.id):
                self.assertIn(r.source, NOTES)  # no generated text: no letter or ticker marks
                self.assertIn(r.verdict, VERDICTS)

    def test_every_file_is_the_generated_artwork_of_its_row(self):
        for r in rows():
            text = (DRAWABLES / f"ic_vue_{r.id}.xml").read_text(encoding="utf-8")
            with self.subTest(r.id):
                self.assertIn(NOTES[r.source].format(name=r.name), text)
                self.assertNotRegex(text, r"(?i)letter mark|ticker mark|open sans")
                self.assertIn('android:viewportWidth="960"', text)
                # Iconsax files were stroked line art in #292D32 on a 24 viewport.
                self.assertNotIn("strokeColor", text)
                self.assertNotIn("292D32", text.upper())
                self.assertEqual(re.findall(r'android:fillColor="([^"]+)"', text), ["#FF000000"] * text.count("<path"))

    def test_every_file_is_byte_for_byte_what_the_generator_wrote(self):
        # A hand edit (or other artwork pasted under the same header) changes the hash. Regenerate instead.
        expected = dict(reversed(line.split("  ")) for line in MANIFEST.read_text(encoding="utf-8").splitlines()
                        if line and not line.startswith("#"))
        self.assertEqual(set(expected), {f"ic_vue_{r.id}.xml" for r in rows()})
        for name, digest in expected.items():
            with self.subTest(name):
                self.assertEqual(hashlib.sha256((DRAWABLES / name).read_bytes()).hexdigest(), digest)

    def test_a_bundled_logo_has_the_verdict_and_evidence_that_lets_it_ship(self):
        for r in rows():
            if r.source in ("simpleicons", "cryptoicons"):
                with self.subTest(r.id):
                    self.assertIn(r.verdict, {"unrestricted", "licensed"})
                    self.assertNotEqual(r.slug, "-")
                    if r.verdict != "unrestricted":
                        self.assertRegex(r.evidence, r"https?://")

    def test_a_logo_whose_owner_forbids_recolouring_is_not_bundled(self):
        # Every icon is tinted with a theme or category colour, so such a logo can't be shown as its owner asks.
        for r in rows():
            if re.search(r"(?i)recolor", r.evidence):
                with self.subTest(r.id):
                    self.assertEqual((r.source, r.verdict), ("material", "fallback"))

    def test_a_brand_or_coin_on_a_material_symbol_is_a_fallback_or_the_licensed_robot(self):
        on_material = {r.id: r.verdict for r in rows() if r.brand and r.source == "material"}
        self.assertEqual(on_material.pop("brands_android"), "licensed")
        self.assertEqual(on_material.pop("brands_triangle"), "generic")  # a plain triangle, not a logo
        self.assertEqual(set(on_material.values()), {"fallback"})

    def test_every_fallback_and_license_claim_states_its_reason(self):
        for r in rows():
            if r.verdict == "fallback":
                with self.subTest(r.id):
                    self.assertGreaterEqual(len(r.evidence), 20)
            if r.verdict == "licensed":
                with self.subTest(r.id):
                    self.assertRegex(r.evidence, r"https?://")

    def test_the_credits_the_licences_require_are_in_the_app_and_the_licence_file(self):
        # The licence file wraps lines and the Kotlin string is concatenated over lines: compare the text.
        licenses = re.sub(r"\s+", " ", LICENSES)
        attributions = re.sub(r'"\s*\+\s*"', "", ATTRIBUTIONS.read_text(encoding="utf-8"))
        robot = ("The Android robot is reproduced or modified from work created and shared by Google and used "
                 "according to terms described in the Creative Commons 3.0 Attribution License.")
        self.assertIn(robot, licenses)
        self.assertIn(robot, attributions)
        self.assertIn("HTML5 logo", attributions)
        self.assertIn("W3C", attributions)
        self.assertIn("Christopher Williams", attributions)
        self.assertIn("Christopher Williams", licenses)
        # MIT: the permission notice travels with the artwork.
        self.assertIn("Permission is hereby granted, free of charge, to any person obtaining a copy", licenses)
        self.assertIn("The above copyright notice and this permission notice shall be included in all copies", licenses)

    def test_every_file_is_listed_with_its_licence_and_check(self):
        for r in rows():
            self.assertRegex(LICENSES, rf"\| `ic_vue_{r.id}` \| .+ \| (Apache-2\.0|CC0-1\.0[^|]*) \| .+ \|")

    def test_no_material_symbol_is_used_twice(self):
        names = [r.name for r in rows() if r.source == "material"]
        self.assertEqual(sorted(n for n in set(names) if names.count(n) > 1), [])


if __name__ == "__main__":
    unittest.main()
