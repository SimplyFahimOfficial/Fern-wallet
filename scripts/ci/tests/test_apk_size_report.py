import io
import zipfile

import apk_size_report
from tests.helpers import ScriptTestCase


def apk(files: dict[str, int]) -> bytes:
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_STORED) as z:
        for name, size in files.items():
            z.writestr(name, b"x" * size)
    return buffer.getvalue()


class CategoryTest(ScriptTestCase):
    def test_entries_are_sorted_into_kinds(self):
        for name, expected in {
            "classes2.dex": "code (dex)", "resources.arsc": "resource table", "res/a.png": "resources (res/)",
            "assets/dexopt/baseline.prof": "baseline profile", "assets/x.json": "assets",
            "lib/arm64-v8a/x.so": "native libraries", "META-INF/CERT.RSA": "signature and metadata",
            "AndroidManifest.xml": "other",
        }.items():
            self.assertEqual(apk_size_report.category(name), expected, name)


class ReportTest(ScriptTestCase):
    def test_totals_and_change_against_another_apk(self):
        new = self.write("new.apk", apk({"classes.dex": 3000, "res/a.png": 1000}))
        old = self.write("old.apk", apk({"classes.dex": 2000, "res/a.png": 1000}))
        code, out = self.run_main(apk_size_report.main, [new, "--compare", old])
        self.assertEqual(code, 0)
        self.assertIn("| code (dex) | 2.9 KiB (+1,000 B) |", out)
        self.assertIn("| resources (res/) | 1.0 KiB (+0 B) |", out)
        self.assertEqual(out, self.summary() + "\n")

    def test_missing_apk_is_a_tool_error(self):
        self.assertEqual(self.run_main(apk_size_report.main, [self.tmp + "/missing.apk"])[0], 2)


if __name__ == "__main__":
    import unittest
    unittest.main()
