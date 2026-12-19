"""A @Deprecated message that names a replacement must name something that exists."""
import pathlib
import re
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
DATASTORE = ROOT / "shared/data/core/src/main/java/com/fernwallet/data/datastore/Datastore.kt"


class DeprecationTargetsTest(unittest.TestCase):
    def test_datastore_replacement_exists(self):
        self.assertRegex(DATASTORE.read_text(encoding="utf-8"), r"val Context\.dataStore\b")
        hits = subprocess.check_output(
            ["git", "grep", "--untracked", "-n", "-i", "use .*datastore.* instead", "--", "*.kt"], cwd=ROOT, text=True
        ).splitlines()
        self.assertTrue(hits)
        for hit in hits:
            self.assertIn("Context.dataStore from com.fernwallet.data.datastore", hit, hit)
            self.assertNotRegex(hit, r"FernWalletDataStore|IvyWalletDataStore")


if __name__ == "__main__":
    unittest.main()
