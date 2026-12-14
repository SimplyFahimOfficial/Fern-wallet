"""ICO-04: a content description is a localized string resource or null, never English typed into the code or XML."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
# The value may start on the line after `=`, and one line may hold several; so the whole file is searched, not
# line by line. `$` starts a Kotlin template (a variable, not typed-in English).
KOTLIN_LITERAL = re.compile(r'contentDescription\s*=\s*"([^"$][^"]*)"')
# In XML a value starting with @ or ? is a resource or theme reference.
XML_LITERAL = re.compile(r'android:contentDescription\s*=\s*"([^"@?][^"]*)"')
SKIPPED_PARTS = {"build", "test", "androidTest", "benchmark", ".git", ".gradle"}
# A brand name is the same in every language.
BRAND_NAMES = {"GitHub"}
# Fewer than this means ROOT is wrong or the layout moved, and the check would pass by looking at nothing.
MIN_KOTLIN_FILES = 300
MIN_XML_FILES = 100


def violations(text: str, pattern: re.Pattern) -> list:
    """(line, value) of every typed-in description in [text], on the line where `contentDescription` is."""
    return [
        (text.count("\n", 0, m.start()) + 1, m.group(1))
        for m in pattern.finditer(text)
        if m.group(1) not in BRAND_NAMES
    ]


def sources(suffix: str):
    return [
        p for p in ROOT.rglob(f"*{suffix}")
        if not SKIPPED_PARTS & set(p.relative_to(ROOT).parts)
    ]


class ContentDescriptionTest(unittest.TestCase):
    def scan(self, suffix: str, pattern: re.Pattern, minimum: int):
        files = sources(suffix)
        self.assertGreaterEqual(len(files), minimum, f"only {len(files)} {suffix} files found under {ROOT}")
        return [
            f"{p.relative_to(ROOT)}:{line}: {value!r}"
            for p in files
            for line, value in violations(p.read_text(encoding="utf-8"), pattern)
        ]

    def test_no_typed_in_english_descriptions_in_kotlin(self):
        found = self.scan(".kt", KOTLIN_LITERAL, MIN_KOTLIN_FILES)
        self.assertEqual(found, [], "use stringResource(...) or null (decorative)")

    def test_no_typed_in_english_descriptions_in_xml(self):
        found = self.scan(".xml", XML_LITERAL, MIN_XML_FILES)
        self.assertEqual(found, [], "use @string/... or leave it out (decorative)")

    def test_the_check_sees_what_it_is_meant_to(self):
        one_line = 'Icon(contentDescription = "Open the menu")'
        next_line = 'Icon(\n    icon = R.drawable.x,\n    contentDescription =\n        "Open the menu",\n)'
        two_on_a_line = 'a(contentDescription = "GitHub") + b(contentDescription = "Close")'
        fine = 'Icon(contentDescription = null); Icon(contentDescription = stringResource(R.string.close)); ' \
               'Icon(contentDescription = "$name")'
        self.assertEqual(violations(one_line, KOTLIN_LITERAL), [(1, "Open the menu")])
        self.assertEqual(violations(next_line, KOTLIN_LITERAL), [(3, "Open the menu")])
        # an exempt brand name must not hide a second literal on the same line
        self.assertEqual(violations(two_on_a_line, KOTLIN_LITERAL), [(1, "Close")])
        self.assertEqual(violations(fine, KOTLIN_LITERAL), [])
        xml = '<ImageView\n    android:contentDescription="Close"\n    android:src="@drawable/x" />'
        self.assertEqual(violations(xml, XML_LITERAL), [(2, "Close")])
        self.assertEqual(violations('<I android:contentDescription="@string/close" />', XML_LITERAL), [])


if __name__ == "__main__":
    unittest.main()
