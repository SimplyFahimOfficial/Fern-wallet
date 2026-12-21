"""
Bank logos: the 507 financial entries of the registry each have one row in scripts/logos/bank_logo_audit.tsv, and the
artwork they really have (a bundled glyph, original-colour artwork, or only a pictogram of their kind) is what the row
says. A logo that ships in its own colours needs a `licensed` row naming the page that grants it; the counts printed in
LOGO_LICENSES.md are the counts of the table.
"""
import csv
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
LOGO = ROOT / "shared/ui/core/src/main/java/com/fernwallet/ui/logo"
TSV = ROOT / "scripts/logos/bank_logo_audit.tsv"
DOC = (ROOT / "LOGO_LICENSES.md").read_text(encoding="utf-8")
VERDICTS = {
    "glyph-existing", "licensed", "owner-forbids", "press-kit-no-grant", "simple-icons-no-grant",
    "no-brand-page-found", "owner-page-unreachable", "not-audited",
}


def rows():
    lines = [l for l in TSV.read_text(encoding="utf-8").splitlines() if l and not l.startswith("#")]
    return list(csv.reader(lines, delimiter="\t"))


def registry_ids():
    ids = []
    for line in (LOGO / "BankTable.kt").read_text(encoding="utf-8").splitlines():
        cells = line.strip().split("|")
        if len(cells) == 6 and re.fullmatch(r"[a-z0-9]+", cells[0]):
            ids.append(cells[0])
    catalog = (LOGO / "LogoCatalog.kt").read_text(encoding="utf-8")
    ids += re.findall(r'id = "(\w+)",\s*name = "[^"]+",\s*aliases = listOf\([^)]*\),\s*category = LogoCategory\.(?!Generic)', catalog)
    return ids


class BankLogoAudit(unittest.TestCase):
    def test_every_entry_has_exactly_one_row(self):
        ids = registry_ids()
        self.assertEqual(len(ids), 507)
        self.assertEqual(sorted(ids), sorted(r[0] for r in rows()))
        self.assertEqual(len(set(ids)), len(ids))

    def test_rows_are_complete_and_use_known_words(self):
        for r in rows():
            self.assertEqual(len(r), 7, r)
            self.assertIn(r[3], {"glyph", "pictogram", "original"}, r)
            self.assertIn(r[4], VERDICTS, r)
            self.assertTrue(r[5].strip(), r)
            if r[4] in {"owner-forbids", "press-kit-no-grant", "licensed"}:
                self.assertTrue(r[6].startswith("https://"), f"a finding names the page it read: {r}")

    def test_the_artwork_of_each_row_is_the_artwork_in_the_code(self):
        catalog = (LOGO / "LogoCatalog.kt").read_text(encoding="utf-8")
        glyph_ids = set(re.findall(r'id = "(\w+)",\s*name = "[^"]+",\s*aliases = listOf\([^)]*\),\s*category = LogoCategory\.\w+,\s*'
                                   r'art = LogoArt\.Glyph\(R\.drawable\.logo_', catalog))
        says_glyph = {r[0] for r in rows() if r[3] == "glyph"}
        self.assertEqual(glyph_ids, says_glyph)
        for r in rows():
            if r[3] == "glyph":
                self.assertEqual(r[4], "glyph-existing", r)
            if r[3] == "pictogram":
                self.assertNotIn(r[4], {"glyph-existing", "licensed"}, r)

    def test_original_colour_artwork_only_with_a_grant(self):
        used = len(re.findall(r"LogoArt\.Original\(", (LOGO / "LogoCatalog.kt").read_text(encoding="utf-8")))
        original = [r for r in rows() if r[3] == "original"]
        self.assertEqual(used, len(original))
        for r in original:
            self.assertEqual(r[4], "licensed", r)

    def test_the_counts_in_the_licence_file_are_the_counts_of_the_table(self):
        table = rows()
        glyphs = sum(r[3] == "glyph" for r in table)
        originals = sum(r[3] == "original" for r in table)
        pictograms = sum(r[3] == "pictogram" for r in table)
        self.assertIn(
            f"Catalogue entries: {len(table)}. Real artwork: {glyphs} single-colour glyphs, {originals} original-colour "
            f"logos. Pictograms: {pictograms}.",
            DOC,
        )


if __name__ == "__main__":
    unittest.main()
