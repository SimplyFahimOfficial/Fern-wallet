"""No unreviewed "Ivy" reference in a tracked file or file name.

Each exception names one file and the exact wording that may stay there (a compatibility identity, an attribution, a
third-party name or history). A line passes only when, after the pinned wording is removed from it, no "ivy" is left,
so a new reference in the same file or on the same line fails. An exception that removes nothing, or whose removal
changes no verdict (overlap), also fails. This file is the one scanner and is excluded from every scan.
"""
import pathlib
import re
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
SELF = "scripts/ci/tests/test_legacy_branding.py"


def lit(*words: str) -> list[str]:
    return [re.escape(w) for w in words]


COMPONENT = (
    r"com\.ivy\.(?:wallet\.(?:Launcher(?:Default|Mono|Graphite|Midnight)|PaymentTileService)"
    r"|widget\.(?:transaction\.AddTransactionWidget(?:Compact)?|balance\.WalletBalanceWidgetReceiver))"
)
WORKER = (
    r"com\.ivy\.(?:data\.backup\.auto\.AutoBackupWorker"
    r"|wallet\.domain\.deprecated\.logic\.notification\.(?:CreditCardReminderWorker|TransactionReminderWorker)"
    r"|widget\.balance\.WalletBalanceWidgetWorker)"
)
UPSTREAM_URL = r"github\.com/Ivy-Apps/ivy-wallet(?:/graphs/contributors)?"
PRESET = r"AppearancePreset\.Ivy|preset=Ivy"
LEGACY_STORAGE = lit("ivywallet.db", "ivy_wallet_datastore_v1", "ivy_wallet_prefs")

# path -> (reason, [exact wording]). Order matters: the first regex that matches removes the text.
EXCEPTIONS: dict[str, tuple[str, list[str]]] = {
    # Compatibility: Android stores these by class name (docs/Package-Identity.md).
    "app/src/main/AndroidManifest.xml": ("launcher aliases, widgets, tile", [COMPONENT, *lit("com.ivy.* shims")]),
    "app/src/main/java/com/ivy/wallet/PaymentTileService.kt": ("tile shim", lit("package com.ivy.wallet")),
    "widget/add-transaction/src/main/java/com/ivy/widget/transaction/LegacyAddTransactionWidgets.kt": (
        "widget shims", lit("package com.ivy.widget.transaction")),
    "widget/balance/src/main/java/com/ivy/widget/balance/WalletBalanceWidgetReceiver.kt": (
        "widget shim", lit("package com.ivy.widget.balance")),
    "widget/balance/src/main/java/com/fernwallet/widget/balance/WalletBalanceWidget.kt": ("legacy widget ids", [COMPONENT]),
    "app/src/main/java/com/fernwallet/wallet/LegacyWorkerNames.kt": ("WorkManager mapping", [WORKER, *lit("`com.ivy` names")]),
    "shared/base/src/main/java/com/fernwallet/base/legacy/WidgetRefresh.kt": ("legacy widget receivers", [COMPONENT, *lit("`com.ivy` receivers")]),
    "shared/domain/src/main/java/com/fernwallet/domain/appicon/AppIcon.kt": ("launcher alias ids", [COMPONENT, *lit("`com.ivy.wallet` prefix")]),
    ".github/apk-policy.json": ("policy for the shims", [COMPONENT]),
    "shared/base/src/main/java/com/fernwallet/base/storage/StorageIdentity.kt": ("legacy storage names to migrate", [*LEGACY_STORAGE, "Ivy Wallet"]),
    "temp/legacy-code/src/main/java/com/fernwallet/legacy/LogoutLogic.kt": ("legacy file wipe", lit("datastore/ivy_wallet.preferences_pb")),
    # Persisted preference value `preset=Ivy`, shown as "Violet".
    "shared/ui/core/src/main/java/com/fernwallet/design/system/appearance/Appearance.kt": ("persisted preset", lit("Fern, Ivy, Midnight")),
    "shared/ui/core/src/main/java/com/fernwallet/design/system/appearance/Presets.kt": ("persisted preset", [PRESET, *lit("`Ivy`")]),
    "feature/settings/src/main/java/com/fernwallet/settings/appearance/AppearanceLabels.kt": ("persisted preset", [PRESET]),
    # Debug keystore: a new key would stop updates of installed debug builds. Release signing is separate.
    "app/build.gradle.kts": ("debug.jks password", lit("IVY7834!DEbug")),
    ".github/workflows/release.yml": ("refuses a release signed with the debug key", lit("O=Ivy Apps")),
    # Third-party names.
    "settings.gradle.kts": ("JitPack group of detekt-explicit", lit("com.github.Ivy-Apps")),
    "gradle/libs.versions.toml": ("detekt-explicit dependency", lit("com.github.Ivy-Apps")),
    "config/detekt/config.yml": ("rule set id from detekt-explicit", lit("IvyExplicit")),
    "config/detekt/baseline.yml": ("Gradle's Apache Ivy publishing plugin", [r"publish\.ivy\.plugins\.IvyPublishPlugin", "ivy-publish"]),
    "shared/data/core/src/main/resources/fern/card_catalogue.json": ("part of a card name", ["[Pp]rivy"]),
    # Attribution, licence and history.
    "shared/base/src/main/java/com/fernwallet/base/links/AppLinks.kt": ("upstream repository link", [UPSTREAM_URL, "IVY_WALLET_REPOSITORY", "Ivy Wallet"]),
    "feature/attributions/src/main/java/com/fernwallet/attributions/AttributionsProvider.kt": ("credits screen", ["Ivy Wallet by Ivy Apps", "IVY_WALLET_REPOSITORY"]),
    "README.md": ("acknowledgement and import guide", [UPSTREAM_URL, "Ivy Wallet", "Ivy Apps", r"a few `com\.ivy\.\*` compatibility classes"]),
    "CONTRIBUTING.md": ("fork notice", [r"github\.com/Ivy-Apps/ivy-wallet", "Ivy Wallet"]),
    "PRIVACY.md": ("removed upstream SDKs", ["Ivy Wallet"]),
    "ICON_LICENSES.md": ("icon provenance", ["Ivy Wallet"]),
    "docs/BACKUP_FORMAT.md": ("formats Fern still reads", ["Ivy Wallet"]),
    "docs/RELEASE_READINESS.md": ("audit finding", lit("Ivy backups")),
    ".gitleaksignore": ("fingerprints of upstream history", [
        r"com/ivy/(?:wallet/network/service/GithubService|data/backup/BackupCryptoTest)\.kt", r"com\.ivy\.wallet", "Ivy Wallet"]),
    "docs/SECURITY.md": ("findings in upstream history", [
        r"app/src/main/java/com/ivy/wallet/network/service/GithubService\.kt", r"com\.github\.Ivy-Apps", r"com\.ivy\.wallet", "Ivy Wallet", "Ivy Apps"]),
    "docs/FERN_WALLET_MASTER_PLAN.md": ("history of the fork", [
        "Ivy Wallet", *lit("`IvyMotion`", "`ivywallet.db`", "(stored as `Ivy`)", "inherited from Ivy;", "Fern and Ivy light",
                           "Older Ivy category icons", "Older Ivy exports", "old Ivy colours", "Financisto, Ivy)", "Ivy backups")]),
    "CHANGELOG.md": ("history of the fork", [
        "Ivy Wallet", *lit("`com.ivy.*` packages", "`Ivy*` classes", '"Ivy Classic"', "`IvyMotion`", "Fern and Ivy `#939199`", "Ivy's Telegram")]),
    "docs/Package-Identity.md": ("migration record: before and after names", [
        r"com\.ivy\.(?:wallet|widget|data)(?:\.[\w*{},]+)*", r"com\.ivy\.\*", "`com.ivy` names", r"ivy\.wallet\.intent\.action\.add_transaction",
        r"ivy\.automate\.\*", r"`ivy\.\*`", r"`Ivy\*`", "`IvyTheme`", "`IvyTypography`", '"Ivy" colour', "`IvyExplicit`", "`Ivy-Apps`",
        "com.github.Ivy-Apps", "Ivy Apps", "Ivy Wallet", "Ivy publishing", PRESET, "`Ivy`", r"ivy_wallet_datastore_v1\.preferences_pb", r"ivy_wallet_prefs\.xml", r"ivywallet\.db", r"ivy_wallet\.preferences_pb",
        "IVY7834!DEbug", "ivy-widget"]),
    # Import of Ivy exports and backups.
    "temp/legacy-code/src/main/java/com/fernwallet/legacy/domain/deprecated/logic/csv/CSVMapper.kt": ("Ivy export format", lit("old Ivy exports")),
    "temp/legacy-code/src/main/java/com/fernwallet/legacy/domain/deprecated/logic/csv/model/RowMapping.kt": ("Ivy export format", lit("Ivy Wallet")),
    "temp/legacy-code/src/test/java/com/fernwallet/wallet/domain/deprecated/logic/csv/CSVMapperTest.kt": ("Ivy export test", lit("an old Ivy export")),
    "shared/data/core/src/androidTest/java/com/fernwallet/data/db/FernRoomDatabaseMigrationTest.kt": ("old Ivy schema versions", lit("Ivy Wallet versions")),
    # Tests that pin one legacy identity each.
    "app/src/test/java/com/fernwallet/wallet/ComponentIdentitiesTest.kt": ("legacy components", [COMPONENT]),
    "app/src/test/java/com/fernwallet/wallet/LegacyWorkerNamesTest.kt": ("legacy workers", [WORKER, *lit("`com.ivy` worker")]),
    "app/src/test/java/com/fernwallet/wallet/WidgetRefreshTest.kt": ("legacy widgets", [COMPONENT]),
    "app/src/test/java/com/fernwallet/wallet/StorageMigrationTest.kt": ("persisted preset", [PRESET]),
    "shared/ui/ui-tests/src/test/java/com/fernwallet/uitests/AddTransactionWidgetsTest.kt": ("legacy widgets", [COMPONENT]),
    "shared/ui/ui-tests/src/test/java/com/fernwallet/uitests/BalanceWidgetRenderTest.kt": ("legacy widget", [COMPONENT]),
    "shared/ui/core/src/test/java/com/fernwallet/design/system/appearance/AppearanceTest.kt": ("persisted preset", [PRESET]),
    "feature/settings/src/test/java/com/fernwallet/settings/appearance/AppearanceViewModelTest.kt": ("persisted preset", [PRESET]),
    "shared/base/src/test/java/com/fernwallet/base/links/SupportDestinationsTest.kt": ("no upstream link in support links", lit('"Ivy-Apps"')),
    "scripts/ci/tests/test_deprecations.py": ("a removed name stays removed", lit("IvyWalletDataStore")),
    "scripts/ci/tests/test_import_steps.py": ("no Ivy text in import steps", lit("(?i)ivy")),
    "scripts/ci/tests/test_storage_names.py": ("storage names", lit(r"ivywallet\.db", "ivy_wallet_datastore_v1", "ivy_wallet_prefs")),
    "scripts/ci/tests/test_widget_refresh.py": ("legacy widgets", [*lit("`com.ivy`"), r"com\\\.ivy\\\.widget"]),
}
SHIMS = {p for p in EXCEPTIONS if "/src/main/java/com/ivy/" in p}


def git(root: pathlib.Path, *args: str) -> list[str]:
    """Runs git; `git grep` exits 1 when it finds nothing, which is an empty result, not an error."""
    r = subprocess.run(["git", *args], cwd=root, text=True, errors="replace", capture_output=True)
    if r.returncode not in (0, 1) or (r.returncode == 1 and r.stderr):
        raise subprocess.CalledProcessError(r.returncode, r.args, r.stdout, r.stderr)
    return r.stdout.splitlines()


def hits(root: pathlib.Path = ROOT) -> list[tuple[str, str]]:
    out = git(root, "grep", "--untracked", "-I", "-n", "-i", "ivy", "--", ".", f":(exclude){SELF}")
    return [(h.partition(":")[0], h.partition(":")[2].partition(":")[2]) for h in out]


def file_names(root: pathlib.Path = ROOT) -> list[str]:
    files = git(root, "ls-files", "--cached", "--others", "--exclude-standard")
    return [f for f in files if f != SELF and re.search("ivy", f, re.I)]


def allowed(path: str, line: str, exceptions=EXCEPTIONS, skip: tuple[str, int] | None = None) -> bool:
    for i, rx in enumerate(exceptions.get(path, ("", []))[1]):
        if skip != (path, i):
            line = re.sub(rf"(?<!\w)(?:{rx})(?!\w|\.\w)", "", line)  # whole identifiers only
    return "ivy" not in line.lower()


def redundant(found: list[tuple[str, str]], exceptions=EXCEPTIONS) -> list[tuple[str, str]]:
    """Exceptions whose removal changes no verdict: they match nothing or only text another exception covers."""
    return [
        (path, rx)
        for path, (_, rxs) in exceptions.items()
        for i, rx in enumerate(rxs)
        if all(allowed(p, l, exceptions) == allowed(p, l, exceptions, (path, i)) for p, l in found)
    ]


class LegacyBrandingTest(unittest.TestCase):
    def test_no_unreviewed_ivy_reference(self):
        bad = [f"{p}: {l.strip()[:160]}" for p, l in hits() if not allowed(p, l)]
        self.assertEqual([], bad, "unreviewed legacy branding; rename it or pin a documented exception")

    def test_no_ivy_file_names_outside_the_compatibility_shims(self):
        self.assertEqual([], [f for f in file_names() if f not in SHIMS])

    def test_every_exception_is_needed_and_distinct(self):
        self.assertEqual([], redundant(hits()), "exception matches nothing, or only what another one covers; delete it")

    def test_every_shim_file_exists(self):
        self.assertEqual([], [p for p in SHIMS if not (ROOT / p).is_file()])


class MatcherTest(unittest.TestCase):
    """The guard itself: what it accepts, what it rejects, and how it reads git."""

    def test_the_corrected_readme_claim_cannot_come_back(self):
        old = "Kotlin sources keep the `com.ivy.*` packages so upstream fixes stay easy to apply."
        self.assertFalse(allowed("README.md", old))
        self.assertTrue(allowed("README.md", "a fork of [**Ivy Wallet**](https://github.com/Ivy-Apps/ivy-wallet) by Ivy Apps Ltd"))
        self.assertTrue(allowed("README.md", "a few `com.ivy.*` compatibility classes keep widgets working"))

    def test_old_architecture_labels_cannot_come_back(self):
        self.assertFalse(allowed("docs/FERN_WALLET_MASTER_PLAN.md", '| Ivy legacy | `temp/legacy-code` |'))
        self.assertFalse(allowed("docs/FERN_WALLET_MASTER_PLAN.md", '| Ivy "new architecture" | `shared/data/*` |'))

    def test_storage_identity_allows_only_the_three_names(self):
        path = "shared/base/src/main/java/com/fernwallet/base/storage/StorageIdentity.kt"
        self.assertTrue(allowed(path, '        database = "ivywallet.db",'))
        self.assertFalse(allowed(path, "// uses com.ivy.wallet.LegacyThing"))
        self.assertFalse(allowed(path, 'val x = "ivy_wallet_other"'))

    def test_approved_names_need_exact_identifier_boundaries(self):
        storage = "shared/base/src/main/java/com/fernwallet/base/storage/StorageIdentity.kt"
        for ok in ('"ivywallet.db",', '"ivy_wallet_datastore_v1",', '"ivy_wallet_prefs",'):
            self.assertTrue(allowed(storage, ok), ok)
        for bad in ('"ivy_wallet_datastore_v10",', '"ivywallet.db2",', '"ivy_wallet_prefs_v2",', '"xivywallet.db",',
                    '"ivywallet.db.old",', '"ivy_wallet_prefs.xml2",'):
            self.assertFalse(allowed(storage, bad), bad)
        doc = "docs/Package-Identity.md"
        self.assertTrue(allowed(doc, "| `ivy_wallet_datastore_v1.preferences_pb` | x |"))
        self.assertTrue(allowed(doc, "| `ivy_wallet_prefs.xml` (+ `.bak`) | x |"))
        self.assertFalse(allowed(doc, "| `ivy_wallet_prefs_v2.xml` | x |"))
        self.assertFalse(allowed(doc, "`ivywallet.db2`"))
        self.assertFalse(allowed("app/src/main/AndroidManifest.xml", 'android:name="com.ivy.wallet.PaymentTileServiceX"'))
        self.assertFalse(allowed("README.md", "Ivy Wallets"))

    def test_a_pinned_name_does_not_cover_a_second_reference_on_its_line(self):
        self.assertFalse(allowed("app/src/main/AndroidManifest.xml", 'android:name="com.ivy.wallet.PaymentTileService" tools:x="ivy"'))

    def test_tests_and_unknown_files_get_no_blanket_pass(self):
        self.assertFalse(allowed("app/src/test/java/com/fernwallet/wallet/ComponentIdentitiesTest.kt", "val brand = \"Ivy Wallet\""))
        self.assertFalse(allowed("feature/budgets/src/test/java/BudgetsTest.kt", "// Ivy"))
        self.assertFalse(allowed("app/src/main/java/com/fernwallet/Anything.kt", "// Ivy"))

    def test_redundant_exceptions_are_found(self):
        ex = {"a.md": ("r", ["Ivy Wallet", "Ivy Wallet", "never used"])}
        found = [("a.md", "about Ivy Wallet")]
        self.assertEqual([("a.md", "Ivy Wallet"), ("a.md", "Ivy Wallet"), ("a.md", "never used")], redundant(found, ex))
        self.assertEqual([("a.md", "never used")], redundant(found, {"a.md": ("r", ["Ivy Wallet", "never used"])}))

    def _repo(self, tmp: str, files: dict[str, str]) -> pathlib.Path:
        root = pathlib.Path(tmp)
        subprocess.run(["git", "init", "-q"], cwd=root, check=True)
        for name, text in files.items():
            (root / name).parent.mkdir(parents=True, exist_ok=True)
            (root / name).write_text(text, encoding="utf-8")
        return root

    def test_a_clean_tree_is_not_an_error(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = self._repo(tmp, {"a.txt": "Fern"})
            self.assertEqual([], hits(root))
            self.assertEqual([], file_names(root))

    def test_the_scanner_excludes_itself_everywhere(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = self._repo(tmp, {SELF: "Ivy", "a.txt": "Ivy"})
            self.assertEqual([("a.txt", "Ivy")], hits(root))
            self.assertEqual([], file_names(root))
            (root / "ivy.txt").write_text("x", encoding="utf-8")
            self.assertEqual(["ivy.txt"], file_names(root))

    def test_a_real_git_error_still_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(subprocess.CalledProcessError):
                git(pathlib.Path(tmp), "grep", "-n", "x")  # not a repository: exit 128


if __name__ == "__main__":
    unittest.main()
