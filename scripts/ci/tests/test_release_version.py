import os
import pathlib
import re
import unittest

import release_version
from tests.helpers import ScriptTestCase

CATALOG = '[versions]\nversion-name = "1.0.0"\nversion-code = "7"\n'


class ParseTagTest(unittest.TestCase):
    def test_valid_tags(self):
        self.assertEqual(release_version.parse_tag("v1.0.0"), ("1.0.0", ""))
        self.assertEqual(release_version.parse_tag("v1.0.0-rc.1"), ("1.0.0", "-rc.1"))

    def test_accepts_multi_digit_parts(self):
        self.assertEqual(release_version.parse_tag("v10.20.999-beta.2"), ("10.20.999", "-beta.2"))

    def test_rejects_old_date_tags_leading_zeros_and_short_versions(self):
        for tag in ["v2026.10.27", "v1.0", "v1", "v01.0.0", "v1.00.0", "v1.0.0.1", "v1000.0.0"]:
            with self.subTest(tag=tag), self.assertRaises(release_version.VersionError):
                release_version.parse_tag(tag)

    def test_rejects_malformed_tags_and_shell_metacharacters(self):
        bad = ["1.0.0", "v1.0.x", "v1.0.0-", "v1.0.0-$(id)", "v1.0.0-a;b",
               "v1.0.0-a b", "v1.0.0-`x`", "v1.0.0-" + "a" * 40, "release-1", "v1.0.0\n"]
        for tag in bad:
            with self.subTest(tag=tag), self.assertRaises(release_version.VersionError):
                release_version.parse_tag(tag)


class FdroidTagsTest(unittest.TestCase):
    def test_fdroid_update_check_follows_stable_release_tags(self):
        recipe = (pathlib.Path(__file__).resolve().parents[3] / "fdroid/dev.fern.wallet.yml").read_text(encoding="utf-8")
        fdroid = re.compile(re.search(r"(?m)^UpdateCheckMode: Tags (.+)$", recipe).group(1))
        for tag in ("v1.0.0", "v12.3.45"):
            self.assertTrue(fdroid.search(tag) and release_version.parse_tag(tag), tag)
        self.assertIsNone(fdroid.search("v1.0.0-rc.1"))  # F-Droid must skip prereleases


class ValidateTest(unittest.TestCase):
    def test_outputs_for_stable_and_prerelease(self):
        self.assertEqual(release_version.validate("v1.0.0", CATALOG), {
            "version_name": "1.0.0", "version_code": "7", "prerelease": "false",
            "artifact_base": "FernWallet-1.0.0-7"})
        out = release_version.validate("v1.0.0-rc.1", CATALOG)
        self.assertEqual(out["prerelease"], "true")
        self.assertEqual(out["artifact_base"], "FernWallet-1.0.0-rc.1-7")

    def test_tag_must_match_version_name(self):
        with self.assertRaisesRegex(release_version.VersionError, "does not match"):
            release_version.validate("v1.0.1", CATALOG)

    def test_bad_catalogs(self):
        for catalog in ('[versions]\nversion-name = "1.0.0"\n', '[versions]\nversion-name = "1.0.0"\n'
                        'version-code = "20a"\n', "not = [toml"):
            with self.subTest(catalog=catalog), self.assertRaises(release_version.VersionError):
                release_version.validate("v1.0.0", catalog)


class BumpTest(unittest.TestCase):
    def catalog(self, name, code=7):
        return f'[versions]\nmin-sdk = "28"\nversion-name = "{name}"\nversion-code = "{code}"\njvm-target = "17"\n'

    def test_each_part_raises_and_resets_the_lower_parts(self):
        for part, name in (("patch", "1.2.4"), ("minor", "1.3.0"), ("major", "2.0.0")):
            with self.subTest(part=part):
                text, out = release_version.bump(self.catalog("1.2.3"), part)
                self.assertEqual(out, {"name": name, "code": "8"})
                self.assertEqual(text, self.catalog(name, 8))

    def test_refuses_unknown_parts_and_bad_or_overflowing_versions(self):
        for name, part in (("1.2.3", "Minor"), ("1.2.3", ""), ("2026.10.27", "patch"), ("1.2", "patch"),
                           ("1.2.999", "patch"), ("999.0.0", "major")):
            with self.subTest(name=name, part=part), self.assertRaises(release_version.VersionError):
                release_version.bump(self.catalog(name), part)


class CompareCodeTest(unittest.TestCase):
    def test_version_code_must_increase(self):
        self.assertEqual(release_version.compare_code(8, CATALOG, "v1.0.0"), 7)
        for current in (7, 1):
            with self.subTest(current=current), self.assertRaisesRegex(release_version.VersionError, "greater"):
                release_version.compare_code(current, CATALOG, "v1.0.0")


class MainTest(ScriptTestCase):
    def test_validate_writes_github_output(self):
        output = os.path.join(self.tmp, "output")
        os.environ["GITHUB_OUTPUT"] = output
        code, _ = self.run_main(release_version.main, ["validate", "--tag", "v1.0.0",
                                                       "--catalog", self.write("libs.toml", CATALOG)])
        self.assertEqual(code, 0)
        with open(output, encoding="utf-8") as f:
            self.assertIn("version_code=7\n", f.read())

    def test_bump_rewrites_the_catalog_and_writes_github_output(self):
        output = os.path.join(self.tmp, "output")
        os.environ["GITHUB_OUTPUT"] = output
        catalog = self.write("libs.toml", CATALOG)
        self.assertEqual(self.run_main(release_version.main, ["bump", "--part", "minor", "--catalog", catalog])[0], 0)
        with open(catalog, encoding="utf-8") as f:
            self.assertEqual(release_version.read_versions(f.read()), ("1.1.0", 8))
        with open(output, encoding="utf-8") as f:
            self.assertEqual(f.read(), "name=1.1.0\ncode=8\n")
        self.assertEqual(self.run_main(release_version.main, ["bump", "--part", "huge", "--catalog", catalog])[0], 1)

    def test_failures_exit_1(self):
        catalog = self.write("libs.toml", CATALOG)
        self.assertEqual(self.run_main(release_version.main, ["validate", "--tag", "v1-$(id)",
                                                              "--catalog", catalog])[0], 1)
        self.assertEqual(self.run_main(release_version.main, ["compare-code", "--current", "7",
                                                              "--previous-catalog", catalog,
                                                              "--previous-tag", "v1.0.0"])[0], 1)


if __name__ == "__main__":
    unittest.main()
