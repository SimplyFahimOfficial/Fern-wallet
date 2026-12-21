"""
PR-16 storage identity: the wallet's storage is opened under the names StorageIdentity resolves (Fern's, or the
legacy ones while the files can't be moved). A hard-coded name in an opener would open an empty store next to the
user's data, so only StorageIdentity may spell the names, and each opener must ask it.
"""
import pathlib
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
IDENTITY = "shared/base/src/main/java/com/fernwallet/base/storage/StorageIdentity.kt"
OPENERS = {
    "shared/data/core/src/main/java/com/fernwallet/data/db/FernRoomDatabase.kt": ".database",
    "shared/data/core/src/main/java/com/fernwallet/data/datastore/Datastore.kt": ".dataStore",
    "shared/base/src/main/java/com/fernwallet/base/legacy/SharedPrefs.kt": ".sharedPrefs",
}
NAMES = r"ivywallet\.db|fernwallet\.db|ivy_wallet_datastore_v1|fern_wallet_datastore_v1|ivy_wallet_prefs|fern_wallet_prefs"


def main_sources_matching(pattern: str) -> list[str]:
    out = subprocess.run(["git", "grep", "--untracked", "-l", "-E", pattern, "--", "*/src/main/*.kt"],
                         cwd=ROOT, text=True, capture_output=True).stdout
    return sorted(out.split())


class StorageNamesTest(unittest.TestCase):
    def test_only_storage_identity_spells_the_names(self):
        self.assertEqual(main_sources_matching(NAMES), [IDENTITY])

    def test_every_opener_asks_storage_identity(self):
        for path, field in OPENERS.items():
            text = (ROOT / path).read_text(encoding="utf-8")
            with self.subTest(path):
                self.assertIn(f"StorageIdentity.names(", text)
                self.assertRegex(text, rf"StorageIdentity\.names\([^)]*\)\{field}\b")

    def test_no_other_code_opens_the_wallet_stores(self):
        # Other stores (Glance, WorkManager, tests' own databases) use their own names; these calls would not.
        self.assertEqual(main_sources_matching(r"preferencesDataStore\(|databaseBuilder\("),
                         ["shared/data/core/src/main/java/com/fernwallet/data/db/FernRoomDatabase.kt"])


if __name__ == "__main__":
    unittest.main()
