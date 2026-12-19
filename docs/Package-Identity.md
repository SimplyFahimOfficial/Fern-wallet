# Package identity

| | Before (Ivy Wallet) | Now (Fern Wallet) |
|---|---|---|
| `applicationId` (release) | `com.ivy.wallet` | `com.fernwallet.app` |
| debug / demo | `com.ivy.wallet.debug` (both) | `com.fernwallet.app.debug` / `com.fernwallet.app.demo` |
| app module `namespace` (R / BuildConfig) | `com.ivy.wallet` | `com.fernwallet.app` |
| Shortcut intent action | `ivy.wallet.intent.action.add_transaction` | `com.fernwallet.app.intent.action.ADD_TRANSACTION` |
| Widget click actions | `com.ivy.wallet.ACTION_ADD_*` | `com.fernwallet.app.ACTION_ADD_*` |

The ID follows the developer's existing convention (`com.quantummpv.app`).

## Source packages

All Kotlin packages and module namespaces moved from `com.ivy.*` to `com.fernwallet.*` (`com.ivy.data.db` is now
`com.fernwallet.data.db`, `com.ivy.wallet` is `com.fernwallet.wallet`), `ivy.automate.*` (CI tools) to `fern.automate.*`,
the `ivy.*` Gradle convention plugins to `fern.*`, and `Ivy*` classes to `Fern*`. Two names changed differently because
the `Fern` name was taken: the legacy `IvyTheme` and `IvyTypography` are `FernLegacyTheme` and `FernLegacyTypography`, and
the private "Ivy" colour palette is `VioletLight` and `VioletDark`. The app module keeps `com.fernwallet.app` as its
namespace, so `R` and `BuildConfig` are unchanged.

## What intentionally did not change (legacy identities, migration is PR-16)

- **On-device storage names** (`ivywallet.db`, `ivy_wallet_datastore_v1`, `ivy_wallet`, `ivy_wallet_prefs`).
  These are private to each app install; renaming them would require migrations and would risk losing data.
  No database migration or destructive fallback was added. The Room schema folder follows the database class
  (`shared/data/core/schemas/com.fernwallet.data.db.FernRoomDatabase/`); its history was moved, not edited.
- **Launcher-icon aliases** `com.ivy.wallet.Launcher{Default,Mono,Graphite,Midnight}` (`AppIcon`, the manifest and
  `.github/apk-policy.json`). Android stores the enabled icon per component name, so a new name would reset the icon
  a user picked.
- **The `Ivy` appearance preset** is stored as `preset=Ivy` in `appearance_v1` and in backups. It is shown as
  "Violet" (`AppearancePreset.Ivy`).
- **The debug keystore password** (`IVY7834!DEbug`) belongs to the committed `debug.jks`.
- **External names:** the upstream repository and `Ivy-Apps` account (attribution, the `com.github.Ivy-Apps`
  detekt-explicit dependency and its `IvyExplicit` rule set id), and Gradle's own Apache Ivy publishing plugin.
- **Historical references:** `.gitleaksignore` fingerprints and the "before" column above.

Home-screen widgets and the Quick Settings tile are components of renamed classes, so Android treats them as new ones.
Nothing was published under this application ID yet (see below), so no installed widget is affected.

## Consequences of the new application ID

- Android treats Fern Wallet as a **different app**: it installs next to Ivy Wallet and does **not** receive
  Ivy Wallet's data or updates. Each app's data is sandboxed, so it cannot be migrated automatically.
  Move data with **Ivy Wallet → Settings → Backup data**, then **Fern Wallet → Settings → Import data**.
- No release of this fork existed under the old ID (the repository had no GitHub releases), so no existing
  Fern Wallet users are affected.
- Home-screen widgets, pinned shortcuts and the Quick Settings tile from Ivy Wallet must be re-added for Fern Wallet.

## External configuration (cannot be done from this repository)

- **Firebase:** the upstream `google-services.json` belonged to Ivy Apps' Firebase project (`ivy-widget`) and only
  registered `com.ivy.wallet`. Firebase (Crashlytics and the Firestore poll) was removed instead of reusing it.
  To add crash reporting again, create your own Firebase project for `com.fernwallet.app`, and update `PRIVACY.md`.
- **Google Play:** publishing on Play would need a new Play Console listing for `com.fernwallet.app`
  (`fastlane/Appfile` already uses it). The old Play listing and its signing key belong to Ivy Apps.
- **Release signing key:** create your own and add it as GitHub secrets (see `docs/RELEASE.md`).
