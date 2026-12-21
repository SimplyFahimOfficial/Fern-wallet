"""No unreviewed "Ivy" reference in a tracked file or file name.

Every exception below is a compatibility identity (renaming it would drop installed state), an attribution or
licence notice, a name owned by a third party, or history. Add a new one only with a reason. Docs that describe the
migration (Package-Identity, CHANGELOG, ...) and tests that pin the legacy names are listed by path.
"""
import pathlib
import re
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
TESTS = r"(^|/)(src/(test|androidTest)|scripts/ci/tests)/"

# (path regex, line regex or None for any line, reason)
ALLOWED = [
    # Compatibility: Android stores these by class name (docs/Package-Identity.md).
    (r"^app/src/main/AndroidManifest\.xml$", r"com\.ivy\.", "launcher aliases, widgets, tile of pre-rename installs"),
    (r"^app/src/main/java/com/ivy/wallet/PaymentTileService\.kt$", r"com\.ivy\.", "Quick Settings tile shim"),
    (r"^widget/[^/]+/src/main/java/com/ivy/.+\.kt$", r"com\.ivy\.", "widget receiver shims"),
    (r"^widget/balance/src/main/java/com/fernwallet/widget/balance/WalletBalanceWidget\.kt$", r"com\.ivy\.", "widget ids"),
    (r"^app/src/main/java/com/fernwallet/wallet/LegacyWorkerNames\.kt$", r"com\.ivy", "WorkManager class-name mapping"),
    (r"^shared/base/src/main/java/com/fernwallet/base/legacy/WidgetRefresh\.kt$", r"com\.ivy", "legacy widget receivers"),
    (r"^shared/domain/src/main/java/com/fernwallet/domain/appicon/AppIcon\.kt$", r"com\.ivy\.wallet", "launcher alias ids"),
    (r"^\.github/apk-policy\.json$", r"com\.ivy\.(wallet|widget)\.", "APK policy for the shims above"),
    (r"^shared/base/src/main/java/com/fernwallet/base/storage/StorageIdentity\.kt$", r"ivy", "legacy storage names to migrate"),
    (r"^temp/legacy-code/src/main/java/com/fernwallet/legacy/LogoutLogic\.kt$", r"ivy_wallet\.preferences_pb", "legacy file wipe"),
    # Persisted preference value `preset=Ivy`, shown as "Violet".
    (r"^shared/ui/core/src/main/java/com/fernwallet/design/system/appearance/(Appearance|Presets)\.kt$", r"\bIvy\b", "persisted preset name"),
    (r"^feature/settings/src/main/java/com/fernwallet/settings/appearance/AppearanceLabels\.kt$", r"AppearancePreset\.Ivy", "persisted preset name"),
    # Debug keystore: changing it would break updates of installed debug builds. Release signing is separate.
    (r"^app/build\.gradle\.kts$", r"IVY7834", "debug.jks password"),
    (r"^\.github/workflows/release\.yml$", r"O=Ivy Apps", "refuses a release signed with the committed debug key"),
    # Third-party names.
    (r"^settings\.gradle\.kts$", r"Ivy-Apps", "JitPack group of detekt-explicit"),
    (r"^gradle/libs\.versions\.toml$", r"Ivy-Apps", "detekt-explicit dependency"),
    (r"^config/detekt/config\.yml$", r"IvyExplicit", "rule set id defined by detekt-explicit"),
    (r"^config/detekt/baseline\.yml$", r"ivy-publish", "Gradle's Apache Ivy publishing plugin"),
    (r"^shared/data/core/src/main/resources/fern/card_catalogue\.json$", r"privy", "substring of a card name"),
    # Attribution, licence and history.
    (r"^shared/base/src/main/java/com/fernwallet/base/links/AppLinks\.kt$", r"Ivy", "upstream repository link"),
    (r"^feature/attributions/.+/AttributionsProvider\.kt$", r"Ivy", "credits screen"),
    (r"^(README|CONTRIBUTING|PRIVACY|ICON_LICENSES|CHANGELOG)\.md$", None, "attribution and history"),
    (r"^\.gitleaksignore$", None, "fingerprints of upstream history"),
    (r"^docs/(Package-Identity|FERN_WALLET_MASTER_PLAN|BACKUP_FORMAT|SECURITY|RELEASE_READINESS)\.md$", None, "migration, format and history docs"),
    # Import of Ivy Wallet exports.
    (r"^temp/legacy-code/src/main/.+/csv/.+\.kt$", r"Ivy", "describes the Ivy export format"),
    (r"^shared/data/core/src/androidTest/", None, "Ivy backup fixtures"),
    # Tests that pin the legacy names.
    (TESTS, None, "tests of the legacy identities"),
    (r"^temp/legacy-code/src/test/", None, "tests of the legacy identities"),
]
COMPILED = [(re.compile(p), re.compile(line, re.I) if line else None) for p, line, _ in ALLOWED]


def allowed(path: str, line: str) -> bool:
    return any(p.search(path) and (l is None or l.search(line)) for p, l in COMPILED)


class LegacyBrandingTest(unittest.TestCase):
    def test_no_unreviewed_ivy_reference(self):
        out = subprocess.check_output(
            ["git", "grep", "--untracked", "-I", "-n", "-i", "ivy"], cwd=ROOT, text=True, errors="replace"
        )
        bad = []
        for hit in out.splitlines():
            path, _, rest = hit.partition(":")
            _, _, line = rest.partition(":")
            if path != "scripts/ci/tests/test_legacy_branding.py" and not allowed(path, line):
                bad.append(hit[:200])
        self.assertEqual([], bad, "unreviewed legacy branding; rename it or add a documented exception")

    def test_no_ivy_file_names_outside_the_compatibility_shims(self):
        files = subprocess.check_output(
            ["git", "ls-files", "--cached", "--others", "--exclude-standard"], cwd=ROOT, text=True
        ).splitlines()
        shims = re.compile(r"/src/main/java/com/ivy/.+\.kt$")
        bad = [f for f in files if re.search("ivy", f, re.I) and not shims.search(f) and f != "scripts/ci/tests/test_legacy_branding.py"]
        self.assertEqual([], bad)

    def test_every_exception_is_still_needed(self):
        out = subprocess.check_output(["git", "grep", "--untracked", "-I", "-n", "-i", "ivy"], cwd=ROOT, text=True, errors="replace")
        hits = [(h.partition(":")[0], h.partition(":")[2].partition(":")[2]) for h in out.splitlines()]
        stale = [p for (p, l, _), (cp, cl) in zip(ALLOWED, COMPILED) if not any(cp.search(a) and (cl is None or cl.search(b)) for a, b in hits)]
        self.assertEqual([], stale, "exception matches nothing; delete it")


if __name__ == "__main__":
    unittest.main()
