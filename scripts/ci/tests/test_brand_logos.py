"""
The F-Droid build deletes app/src/brandLogos (trademarks), so every drawable there needs a neutral one of the same
resource name in shared/ui/core, and the recipe has to delete the folder.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]


def names(folder):
    return {(p.parent.name, p.stem) for p in (ROOT / folder).glob("drawable*/*")}


class BrandLogos(unittest.TestCase):
    def test_every_brand_drawable_has_a_neutral_one(self):
        brand = names("app/src/brandLogos/res")
        self.assertTrue(brand)
        self.assertEqual(set(), brand - names("shared/ui/core/src/main/res"))

    def test_the_fdroid_recipe_removes_the_brand_folder(self):
        recipe = (ROOT / "fdroid/dev.fern.wallet.yml").read_text(encoding="utf-8")
        self.assertIn("rm:\n#       - app/src/brandLogos\n", recipe)


if __name__ == "__main__":
    unittest.main()
