"""
Privacy: a widget refresh ("Hide balance", app lock, wipe) must reach widgets bound to the legacy `com.ivy`
receivers too. Only WidgetRefresh.kt may build an APPWIDGET_UPDATE intent, because it sends to both identities.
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

    def test_every_current_receiver_has_its_legacy_counterpart(self):
        text = (ROOT / CENTRAL).read_text(encoding="utf-8")
        for name in ("AddTransactionWidget", "AddTransactionWidgetCompact", "WalletBalanceWidgetReceiver"):
            self.assertRegex(text, rf'"com\.fernwallet\.widget\.\w+\.{name}" to\s+"com\.ivy\.widget\.\w+\.{name}"')


if __name__ == "__main__":
    unittest.main()
