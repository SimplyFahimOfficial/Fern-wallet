"""The Disclaimer screen's own text (title, intro, button) is a string resource. Its four legal clauses are the one
exception, kept as reviewed English in DisclaimerViewModel until the owner supplies reviewed translations."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
COMPOSABLES = ROOT / "feature/disclaimer/src/main/java/com/fernwallet/disclaimer/composables"
TYPED_TEXT = re.compile(r'\b(?:text|title)\s*=\s*"[^"]*[A-Za-z]')
TYPED_TEXT_CALL = re.compile(r'\bText\(\s*"')


class DisclaimerStringsTest(unittest.TestCase):
    def test_no_typed_in_text_in_the_disclaimer_composables(self):
        files = list(COMPOSABLES.glob("*.kt"))
        self.assertGreaterEqual(len(files), 4, "the composables moved: update this test")
        found = [
            f"{p.name}: {m.group(0)}"
            for p in files
            for m in [*TYPED_TEXT.finditer(p.read_text(encoding="utf-8")),
                      *TYPED_TEXT_CALL.finditer(p.read_text(encoding="utf-8"))]
        ]
        self.assertEqual(found, [], "use stringResource(R.string....)")


if __name__ == "__main__":
    unittest.main()
