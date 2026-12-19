"""
ICO-02: the icon picker's artwork comes only from the licensed sources in scripts/icons/picker_icons.tsv, one row
per stored ID. A file that was hand-edited, copied from elsewhere, or still holds Iconsax line art fails here.
"""
import csv
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
DRAWABLES = ROOT / "shared/ui/core/src/main/res/drawable"
TSV = ROOT / "scripts/icons/picker_icons.tsv"
LICENSES = (ROOT / "ICON_LICENSES.md").read_text(encoding="utf-8")
PINNED = ROOT / "docs/compat/icon-ids.txt"

NOTES = {
    "material": "Material Symbols Rounded '{name}' (weight 500), Apache-2.0",
    "simpleicons": "Simple Icons 16.36.0 '{name}', CC0-1.0",
    "cryptoicons": "cryptocurrency-icons 0.18.1 black/{name}.svg, CC0-1.0",
    "lettermark": "Letter mark '{name}' in Open Sans Bold (Apache-2.0)",
    "tickermark": "Ticker mark '{name}' in Open Sans Bold (Apache-2.0)",
}


def rows():
    with TSV.open(encoding="utf-8") as f:
        return [r for r in csv.reader(f, delimiter="\t") if r and not r[0].startswith("#")]


def pinned_ids():
    return {line.strip() for line in PINNED.read_text(encoding="utf-8").splitlines()
            if line.strip().startswith("ic_vue_")}


class PickerIconSourcesTest(unittest.TestCase):
    def test_one_row_per_stored_id(self):
        ids = [f"ic_vue_{r[0]}" for r in rows()]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual(set(ids), pinned_ids())

    def test_every_file_is_the_generated_artwork_of_its_row(self):
        for id_, source, name, *_ in rows():
            text = (DRAWABLES / f"ic_vue_{id_}.xml").read_text(encoding="utf-8")
            with self.subTest(id_):
                self.assertIn(NOTES[source].format(name=name), text)
                self.assertIn('android:viewportWidth="960"', text)
                # Iconsax files were stroked line art in #292D32 on a 24 viewport.
                self.assertNotIn("strokeColor", text)
                self.assertNotIn("292D32", text.upper())
                self.assertEqual(re.findall(r'android:fillColor="([^"]+)"', text), ["#FF000000"] * text.count("<path"))

    def test_every_file_is_listed_with_its_licence(self):
        for id_, *_ in rows():
            self.assertRegex(LICENSES, rf"\| `ic_vue_{id_}` \| .+ \| (Apache-2\.0|CC0-1\.0)")

    def test_no_material_symbol_is_used_twice(self):
        names = [r[2] for r in rows() if r[1] == "material"]
        self.assertEqual(sorted(n for n in set(names) if names.count(n) > 1), [])


if __name__ == "__main__":
    unittest.main()
