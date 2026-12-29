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

    def test_no_brand_drawable_is_just_the_neutral_one(self):
        core = ROOT / "shared/ui/core/src/main/res"
        for brand in (ROOT / "app/src/brandLogos/res").glob("drawable*/*"):
            twins = list((core / brand.parent.name).glob(brand.stem + ".*"))
            self.assertTrue(all(t.read_bytes() != brand.read_bytes() for t in twins), brand.name)

    def test_the_fdroid_recipe_removes_the_brand_folder(self):
        recipe = (ROOT / "fdroid/dev.fern.wallet.yml").read_text(encoding="utf-8")
        # The Builds block is commented out until the first release tag, so both forms are accepted.
        self.assertRegex(recipe, r"(?m)^#?\s+rm:\n#?\s+- app/src/brandLogos$")

    def test_every_other_build_includes_the_brand_folder(self):
        build = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('res.directories.add("src/brandLogos/res")', build)


if __name__ == "__main__":
    unittest.main()
