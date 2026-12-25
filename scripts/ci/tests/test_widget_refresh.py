"""
Privacy: a widget refresh ("Hide balance", app lock, wipe) goes through one function. Only WidgetRefresh.kt may build an
APPWIDGET_UPDATE intent.
"""
import pathlib
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
CENTRAL = "shared/base/src/main/java/com/fernwallet/base/legacy/WidgetRefresh.kt"


class WidgetRefreshTest(unittest.TestCase):
    def test_only_the_central_function_builds_widget_update_intents(self):
        files = subprocess.check_output(
            ["git", "grep", "--untracked", "-l", "ACTION_APPWIDGET_UPDATE", "--", "*.kt", ":!*Test.kt"], cwd=ROOT, text=True
        ).split()
        self.assertEqual(files, [CENTRAL])

if __name__ == "__main__":
    unittest.main()
