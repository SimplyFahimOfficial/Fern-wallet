"""ICO-04: a content description is a localized string resource or null, never English typed into the code."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
LITERAL = re.compile(r'contentDescription\s*=\s*"([^"$][^"]*)"')
SKIPPED_PARTS = {"build", "test", "androidTest", "benchmark", ".git", ".gradle"}
# A brand name is the same in every language.
BRAND_NAMES = {"GitHub"}


class ContentDescriptionTest(unittest.TestCase):
    def test_no_typed_in_english_descriptions(self):
        found = []
        for path in ROOT.rglob("*.kt"):
            if SKIPPED_PARTS & set(path.relative_to(ROOT).parts):
                continue
            for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                match = LITERAL.search(line)
                if match and match.group(1) not in BRAND_NAMES:
                    found.append(f"{path.relative_to(ROOT)}:{number}: {match.group(1)!r}")
        self.assertEqual(found, [], "use stringResource(...) or null (decorative)")


if __name__ == "__main__":
    unittest.main()
