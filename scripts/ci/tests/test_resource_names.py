"""
A colour, dimen, bool or integer resource defined by two modules is resolved by manifest-merge order, not by
intent: `@color/fern` shipped as the old design system's violet instead of the brand green. Each name must have
one module, and the brand colour must be the one the theme is meant to use.
"""
import collections
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
DECL = re.compile(r'<(color|dimen|bool|integer)\s+name="([^"]+)"[^>]*>([^<]*)<')


def declarations():
    found = collections.defaultdict(list)
    for path in ROOT.glob("**/src/main/res/values*/*.xml"):
        if "/build/" in path.as_posix():
            continue
        module = path.relative_to(ROOT).as_posix().split("/src/main/")[0]
        for kind, name, value in DECL.findall(path.read_text(encoding="utf-8")):
            found[(kind, name)].append((module, value.strip()))
    return found


class ResourceNamesTest(unittest.TestCase):
    def test_no_value_resource_is_defined_by_two_modules(self):
        clashes = {
            key: defs for key, defs in declarations().items()
            if len({module for module, _ in defs}) > 1
        }
        self.assertEqual(clashes, {})

    def test_the_fern_colour_is_the_brand_green(self):
        self.assertEqual(declarations()[("color", "fern")], [("shared/ui/core", "#13876A")])


if __name__ == "__main__":
    unittest.main()
