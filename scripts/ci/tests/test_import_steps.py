"""
The Fern import instructions name the settings path the user has to follow. It must be the current hierarchy
(Settings > Backup & data > Backup data) and carry no brand other than the app's own.
"""
import html
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
STRINGS = (ROOT / "shared/ui/core/src/main/res/values/strings.xml").read_text(encoding="utf-8")
STEPS = ROOT / "feature/import-data/src/main/java/com/fernwallet/importdata/csvimport/flow/instructions/FernWalletSteps.kt"


def string(name: str) -> str:
    raw = re.search(rf'<string name="{name}">(.*?)</string>', STRINGS, re.S).group(1)
    return html.unescape(raw).replace('\\"', '"')


class ImportStepsTest(unittest.TestCase):
    def test_the_path_uses_the_current_settings_titles(self):
        text = string("import_fern_export_description")
        self.assertIn(f"Settings > {string('settings_backup_title')} > {string('backup_data')}", text)
        self.assertIn(f'"{string("export_to_csv")}"', text)

    def test_the_instructions_name_no_other_brand(self):
        self.assertNotRegex(string("import_fern_export_description"), r"(?i)ivy")
        self.assertNotRegex(STEPS.read_text(encoding="utf-8"), r"(?i)ivy")


if __name__ == "__main__":
    unittest.main()
