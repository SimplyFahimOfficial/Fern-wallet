# Security practices

How Fern Wallet handles vulnerabilities, secrets, dependencies and releases, and what is known to be open.
Reporting policy (short form): [`/SECURITY.md`](../SECURITY.md). Pipeline: [CI_CD.md](CI_CD.md).
Privacy disclosures: [`/PRIVACY.md`](../PRIVACY.md).

## Reporting a vulnerability

Use GitHub's private vulnerability reporting (enabled):
[Report a vulnerability](https://github.com/SimplyFahimOfficial/Fern-wallet/security/advisories/new). Don't open a public
issue. Include the version, device/Android version, steps and impact, and never real financial data, backups or
credentials. Fixes go into the next release; only the latest release is supported.

## What runs automatically

| Area | Tool | Where | Blocks |
|---|---|---|---|
| Secrets in the whole git history | gitleaks (redacted) + GitHub secret scanning & push protection | `security.yml`, GitHub | merge |
| Kotlin/Java SAST | CodeQL `security-extended` | `codeql.yml` | merge (via code scanning ruleset: High+) |
| Android security lint | lint checks promoted to errors in `app/build.gradle.kts` (WebView JS/interfaces, trust-all TLS, hostname verifiers, unsafe intents and PendingIntents, world-readable files, insecure random, crypto `getInstance`, exported providers, hard-coded debuggable …) | `android-checks.yml` | merge |
| Shipped manifest | `scripts/ci/check_apk_policy.py` + `.github/apk-policy.json`: permissions and exported components allowlist, not debuggable, no cleartext, backup off | `android-checks.yml`, `release.yml` | merge, release |
| New vulnerable dependencies | GitHub dependency review | `dependency-review.yml` | merge (High+) |
| Known vulnerabilities in shipped dependencies | osv-scanner on the CycloneDX Software Bill of Materials (SBOM) of `:app` `releaseRuntimeClasspath` | `security.yml`, `release.yml` | release; `main` goes red |
| Workflow security | zizmor, actionlint, CodeQL `actions`; unit tests for the `scripts/ci` gates | `workflow-audit.yml`, `codeql.yml` | merge |
| Gradle wrapper integrity | `wrapper-validation`, `setup-gradle` | every Gradle job | merge, release |
| Release artifact integrity | signature/cert checks, SHA-256 sums, Sigstore provenance | `release.yml` | release |

## Severity policy

| Severity | Examples | Pull request | Release |
|---|---|---|---|
| **Critical** (CVSS ≥ 9) | leaked live credential; RCE in a shipped dependency | block | block |
| **High** (CVSS ≥ 7) | path traversal; auth bypass; High CVE in a shipped dependency; new exported component or permission not in the policy | block | block |
| **Medium** (CVSS ≥ 4) | Medium CVE; logic flaw needing user interaction | report; fix in the next release | report |
| **Low** | hardening gaps, Low CVEs | report | report |
| **Informational** | style, defence-in-depth suggestions | report | – |
| *Unknown* (advisory without a score) | | report on PRs | block until triaged |

Exceptions are explicit, scoped and reviewed in a PR, never broad patterns:

- **Dependencies:** `osv-scanner.toml` `[[IgnoredVulns]]` with `id`, `reason` and `ignoreUntil` (an expiry date).
- **Secrets:** `.gitleaksignore`, exact fingerprints (`commit:file:rule:line`) only, with the reason above each line.
- **Lint:** fix security findings; `app/lint-baseline.xml` is only for pre-existing, non-security legacy issues.
- **Workflows:** inline `# zizmor: ignore[<audit>]` with a justification on that line; `.github/zizmor.yml` only for
  tool incompatibilities.

## Secret management

- **Release signing** uses four secrets (`SIGNING_KEYSTORE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`,
  `SIGNING_KEY_PASSWORD`). They belong in the `release` environment, restricted to `v*` tags, with a required
  reviewer ([RELEASE.md](RELEASE.md#one-time-setup-repository-owner)). Only `release.yml`'s `build` job reads them;
  the keystore is decoded with `umask 077` into `RUNNER_TEMP` and deleted in an `always()` step; the build runs
  with `--no-configuration-cache --no-daemon` so values aren't written to disk caches; no cache is used.
- **No other secrets** are used by any workflow. PR workflows, including from forks, get a read-only token.
- **Never commit** keystores, `keystore.properties`, `google-services.json` or Play credentials; `.gitignore` covers
  them. `debug.jks` is a deliberately **public** debug key (password in `app/build.gradle.kts`) for `debug`/`demo`
  builds; anything signed with it must never be distributed, and `release.yml` rejects it.
- If a secret is ever committed: **revoke or rotate it first**, then remove it. Deleting it from the tree, or even
  rewriting history, doesn't invalidate a credential that was public.

### Secrets in git history

gitleaks found 7 secrets in old commits inherited from upstream Ivy Wallet (2021–2022). They are not in the current
tree and are listed by fingerprint in `.gitleaksignore`:

| Commit | File | What | Status / owner action |
|---|---|---|---|
| `ad0622d28`, `d16abaf03` | `app/google-services.json`, `google-services.json` | Firebase Android API key of upstream project `com.ivy.wallet` (2 keys, 2 commits) | Not Fern Wallet's credential and unused since Firebase was removed (`a6d35bc3d`). Firebase Android keys are client identifiers, but anyone can use them against that Firebase project. Notify the upstream owner (Ivy Apps) if not already done. |
| `ceb0e7650`, `102665fb1` | `app/src/main/java/com/ivy/wallet/network/service/GithubService.kt` | GitHub token of an upstream service account, committed whole and in two halves | GitHub automatically revokes classic PATs found in public repositories. Treat it as compromised regardless; the upstream owner must confirm it is revoked. Nothing in Fern Wallet uses it. |

Rewriting public history would break every fork and clone and wouldn't revoke anything, so it is not planned.

#### Test vectors that gitleaks reports (PR-11), and why they are not secrets

Commit `4488447194db` (the encryption container of PR-11) adds known-answer vectors for the backup encryption. gitleaks'
`generic-api-key` rule takes five of their 64 hex digit values for keys. Each was checked, none is a credential, and each is
exempted by its exact fingerprint (commit, file, rule, line), never by path or pattern, so the same value added anywhere
else, or any other secret in the same files, is still reported. Secret scanning itself is unchanged.

| Fingerprint line | What the value is | How it was verified |
|---|---|---|
| `BackupCryptoTest.kt:57` | The AES-256 key of GCM test case 16, a constant printed in the GCM specification (McGrew and Viega) and reused by every AES-GCM test suite | The same test checks the specification's ciphertext and tag with it |
| `vectors.json:7` | `PBKDF2-HMAC-SHA256("passwd", "salt", 1)` (first 32 of the 64 bytes of RFC 7914, section 11) | `BackupCryptoTest` compares it with the RFC value |
| `vectors.json:13` and `:19` | `PBKDF2-HMAC-SHA256("password", "salt", 1)` and `(..., 2)`, published test values | `BackupCryptoTest` compares both with the published values |
| `vectors.json:25` | PBKDF2 output for the test password written in the same file, with a fixed salt (`00 01 02 ... 0f`) and 1,000 rounds | `generate_vectors.py` recomputes it from those public inputs |

The squash merge of PR #85 (`3b19794edb21`) re-created the same files in one new commit, so a full-history scan reported the
same five values a second time under that commit (`BackupCryptoTest.kt:61`, the AES key having moved from line 57, and
`vectors.json:7`, `:13`, `:19`, `:25`). They were checked again on 2026-12-15: each value is byte for byte the one of
`4488447194db`, the four PBKDF2 values were recomputed with Python's `hashlib` and equal the stored ones (the first also
equals the RFC 7914 value), and the AES key is the specification's `feffe992...` constant. The squash commit's five
fingerprints are exempted in the same way, and no other value in those commits is.

`main`'s history was later rewritten (noticed 2027-01-01), which made `3b19794edb21` into `950a6e8547d7`. Both test files are
the same blobs in the two commits, and the five fingerprints under the new hash are exempted in the same way.

No backup, device, service or account uses any of them, and they cannot be turned into one. To check again, run
`PYTHONPATH=<dir with the cryptography package> python3 shared/data/core/src/test/resources/backup-crypto/generate_vectors.py`
and compare its output with `vectors.json`, then run `gitleaks git --gitleaks-ignore-path .gitleaksignore .`: it must report
no leaks. With the fifteen lines (five per commit) removed it reports five for each of the three commits the clone holds:
only `950a6e8547d7` in a fresh clone of `main` alone.

## Dependency updates

- Dependabot (`.github/dependabot.yml`): security updates as soon as an advisory exists; version updates weekly
  with a **7-day cooldown** (security updates skip it). Kotlin/KSP and AGP-tied libraries are grouped because they
  must move together; other minor/patch updates are grouped; majors get individual PRs.
- Every update goes through the full PR validation, including the emulator tests and the release smoke test.
- **JitPack** builds artifacts from mutable git tags, so `settings.gradle.kts` allows it to serve only
  `com.github.Ivy-Apps` (the detekt rule set) and that group only from JitPack (`exclusiveContent`).
- **Licenses**: Fern Wallet is GPL-3.0. Dependency review reports licenses of new dependencies but can't enforce an
  allowlist (Android/Play SDK licenses aren't SPDX). Check new dependencies by hand. The Google
  Play libraries (review, Play Services tasks) were removed in PR-13 and the `foss` flavor fails its build if one
  returns. Bundled artwork and its licences are listed in [ICON_LICENSES.md](../ICON_LICENSES.md) and
  [LOGO_LICENSES.md](../LOGO_LICENSES.md).

## Android application security review

Findings from the October 2026 audit (manifest, components, storage, network, crypto, logging). Fixed items link
to the change; open items are tracked here until fixed.

| ID | Severity | Finding | Status |
|---|---|---|---|
| F1 | **High** | **Zip Slip in backup import**: `ZipUtils.unzip` wrote entries to `destination + entryName` without checking for `../`. A crafted "backup" could overwrite the database or `shared_prefs` (e.g. disable the app lock) on Android 9–13; Android 14+ blocks `..` entries itself. | **Fixed**: absolute entry names are rejected and every entry must resolve inside the destination (`resolveZipEntry`); regression tests in `shared/base/.../ZipUtilsTest.kt`. |
| F2 | Medium | App lock unlocks without a prompt when the device has no secure lock screen (`AppLockedScreen.kt`, `hasLockScreen()` → `onContinueWithoutAuthentication`). | Fixed in PR-03 (SEC-01): no unauthenticated unlock; the lock needs a credential to turn on or off; without one the app stays locked with recovery guidance. |
| F3 | Medium | Re-lock timeout counts 1-second coroutine ticks (`RootViewModel.startUserInactiveTimeCounter`); time while the process is frozen isn't counted, so the app can resume unlocked long after 60 s. | Fixed in PR-03 (SEC-01): `LockPolicy` on `elapsedRealtime`, checked on return; choice of immediately, 1 or 5 minutes. |
| F4 | Low | The lock is UI-only (`BIOMETRIC_WEAK`, no `CryptoObject`); Room DB and preferences are not encrypted. | Accepted (design decision, reviewed in PR-03). The lock gates the UI only; data at rest relies on Android file-based encryption. A `CryptoObject` would protect nothing without an encrypted secret to release, so CodeQL's `java/android/insecure-local-authentication` alert on `RootActivity` is a known, accepted finding: dismiss it as "Won't fix" in Security > Code scanning, citing this row. Revisit only with SEC-08 database encryption. |
| F5 | Low | `FLAG_SECURE` only on focus loss and only with the lock on; screenshots/recording allowed while in use. | Fixed in PR-03 (SEC-03): "Hide in recent apps" and "Block screenshots" settings. |
| F6 | Low | Exported widget receivers act on custom actions from any app (relaunch with `CLEAR_TASK`). | Accepted after PR-03: the receivers only open Add transaction, which the exported activity's own intent filter allows anyway; the app lock applies, and `CLEAR_TASK` is no longer used. |
| F7 | Low | `RootViewModel` calls `getSerializableExtra` on extras from the exported activity; only `IllegalArgumentException` is caught, so another app can crash it. | Fixed in PR-03 (SEC-05): string extra only; any unparcelling error counts as no extra. |
| F8 | Low | Credit-card reminders show card name and amount due; no redacted lock-screen version; posted even when the app is locked. | Fixed in PR-03 (SEC-04): private visibility with a redacted public version; redacted everywhere while the app lock is on. |
| F9 | Low | `androidx.compose.ui.tooling.PreviewActivity` ships exported in release because `ui-tooling` is an `implementation` dependency. It refuses to run in non-debuggable apps. | Fixed in PR-03 (SEC-07): `ui-tooling` is debug-only; allowlist entry removed. |
| F10 | Low | `allowBackup=false`, but no `dataExtractionRules`, so Android 12+ device-to-device transfer can still copy app data. | Fixed in PR-03 (SEC-07): `dataExtractionRules` exclude cloud backup and device transfer. |
| F11 | Low | Release logcat isn't stripped (`Log.w`, many `printStackTrace()`); no user data seen in them. | Fixed in PR-03 (SEC-07): Timber only (no tree in release); R8 strips `Log.v/d/i`. |
| F12 | Low | Exchange rates come from an unpinned `@latest` CDN path, with no timeouts and no sanity checks on values. | Fixed (PR-05): nothing is downloaded. The permission was removed then; it is back only for the user-started logo import (PRIVACY.md), whose client cannot be used for rates, and the app-wide image loader refuses every connection. |
| F13 | Low | Backup/CSV import reads whole files, decodes JSON twice, has no size limits and disables CSV validators. | Backups: fixed earlier (size limits) and in PR-11 (UTF-8 streaming, one decode, `OutOfMemoryError` mapped to `TOO_LARGE`); CSV import: open. |
| F14 | Info | `debug.jks` and its password are public; `demo` builds are signed with it. | Accepted (documented). |
| F15 | Info | Default `taskAffinity` on minSdk 28 (task-hijacking class issues on Android 9/10). | Open. |
| F16 | Info | `androidx.security:security-crypto` and `com.google.android.play:app-update` are declared but unused. | Fixed in PR-03 (SEC-07): both removed. |

Checked and fine: no WebView; no custom TLS/TrustManager/HostnameVerifier; cleartext disabled; every
`PendingIntent` is `FLAG_IMMUTABLE` with an explicit intent; one FileProvider, not exported, sharing only
`cache/support_share/` (the support QR code); no deep links; release builds are
minified and not debuggable; Timber logs only in debug builds; no analytics/crash SDKs; no hard-coded production
secrets in the current tree.

## Supply chain

- Actions pinned to full SHAs; zizmor online audits detect impostor commits and known-vulnerable action versions.
- Tools downloaded in CI are pinned and SHA-256 verified.
- Gradle wrapper jar validated in every Gradle job; `distributionSha256Sum` pins the distribution.
- SBOM (CycloneDX 1.6) for every release, scanned before signing. It is kept as the `release-dist` workflow artifact
  (7 days), not published; `security.yml` also uploads one for every `main` build.
- Sigstore build provenance for the APK and AAB (`gh attestation verify`); `play-publish.yml` checks it before uploading.
- **Security floors** for build and test tooling (`security-floors` in `gradle/libs.versions.toml`, with the advisory
  beside each). The plugins (AGP, Hilt, Paparazzi, CycloneDX, wrapper upgrade, lint) ask for older versions of Bouncy
  Castle, Guava, commons-io, commons-lang3, httpclient, jose4j, jdom2, FreeMarker and jsoup. The root
  `build.gradle.kts` and `buildSrc` raise them; a floor never lowers a version. None of these is on the app's release classpath today (the rule would apply there
  too, so check that when adding an app dependency). Delete a
  floor once nothing asks for less. Jackson has its own platform floor in the root build.
- Not done, by decision: **Gradle dependency verification** (`verification-metadata.xml`) and **dependency
  locking**. Both are valuable but Dependabot doesn't update `verification-metadata.xml` or Gradle lockfiles, so every
  Dependabot PR would fail. Revisit if Dependabot gains support, or regenerate them in a trusted workflow.

## Manual and legal reviews still needed

Automated checks don't establish legal compliance. The owner should review:

1. PRIVACY.md against the behaviour described there, after each feature change (the APK policy forces a review
   when permissions change; `INTERNET` is allowlisted only for the one-time logo import, and the unit test
   `NetworkIsolationTest` fails if any other code uses a network API).
2. Whether GDPR, India's DPDP Act 2023 or other laws apply to your distribution, and whether you need a contact
   address that isn't a public issue tracker.
3. Data-safety forms if you publish to Google Play (network used only for a user-started logo import, no data sent or collected, on-device storage).
4. Repository settings in [CI_CD.md → Repository settings](CI_CD.md#repository-settings-manual).
