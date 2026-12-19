"""The CSV import code never logs the user's data (PR-13 review). A row, a cell, the text of a date or an exception
(its message quotes the cell that caused it) must not reach Timber: in a debug build that is readable from logcat.
The importer itself is covered at run time by CsvImportIntegrityTest; this keeps the screens' view models honest."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
FILES = [
    "feature/import-data/src/main/java/com/fernwallet/importdata/csvimport/ImportViewModel.kt",
    "feature/import-data/src/main/java/com/fernwallet/importdata/csv/CSVViewModel.kt",
    "temp/legacy-code/src/main/java/com/fernwallet/legacy/domain/deprecated/logic/csv/CSVImporter.kt",
    "feature/import-data/src/main/java/com/fernwallet/importdata/csv/domain/CSVImporterV2.kt",
]
# Timber.e(e) / Timber.e(e, "...") hand the exception, and with it its message, to the tree.
LOGS_AN_EXCEPTION = re.compile(r"\bTimber\.\w+\(\s*(?:e|ex|t|throwable)\b")
# Interpolating rows, results or cells into a message.
LOGS_DATA = re.compile(
    r"\bTimber\.\w+\([^)\n]*\$\{?(?:(?:result\.)?failedRows(?!\.(?:size|count)\b)|row\b|rows\b|cells|content|dateString|csv\b)"
)


class ImportLogsTest(unittest.TestCase):
    def test_the_files_exist(self):
        for name in FILES:
            self.assertTrue((ROOT / name).is_file(), f"{name} moved: update this test")

    def test_no_exception_is_logged(self):
        found = [f"{name}: {m.group(0)}" for name in FILES
                 for m in LOGS_AN_EXCEPTION.finditer((ROOT / name).read_text(encoding="utf-8"))]
        self.assertEqual(found, [], "log javaClass.simpleName instead: the message can quote the file's content")

    def test_no_row_or_cell_is_logged(self):
        found = [f"{name}: {m.group(0)}" for name in FILES
                 for m in LOGS_DATA.finditer((ROOT / name).read_text(encoding="utf-8"))]
        self.assertEqual(found, [], "log a count, never the rows")

    def test_the_patterns_catch_what_they_are_for(self):
        self.assertTrue(LOGS_AN_EXCEPTION.search("Timber.e(e)"))
        self.assertTrue(LOGS_AN_EXCEPTION.search('Timber.e(e, "x")'))
        self.assertTrue(LOGS_DATA.search('Timber.e("Import failed rows: ${result.failedRows}")'))
        self.assertTrue(LOGS_DATA.search('Timber.e("Cannot parse $dateString")'))
        self.assertFalse(LOGS_DATA.search('Timber.e("Import: ${result.failedRows.size} rows could not be imported")'))
        self.assertFalse(LOGS_AN_EXCEPTION.search('Timber.e("Import failed: ${e.javaClass.simpleName}")'))


if __name__ == "__main__":
    unittest.main()
