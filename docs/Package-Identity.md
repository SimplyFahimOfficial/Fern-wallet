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

## Compatibility components (builds from before the package rename)

Android stores widgets, the Quick Settings tile, the chosen launcher icon and WorkManager jobs by class name, so
the old `com.ivy` names stay where a renamed class would drop installed state:

| Stored by | Old name | Handled by |
|---|---|---|
| WorkManager (`AutoBackupWorker`, `CreditCardReminderWorker`, `TransactionReminderWorker`, `WalletBalanceWidgetWorker`) | `com.ivy.data.backup.auto.*`, `com.ivy.wallet.domain.deprecated.logic.notification.*`, `com.ivy.widget.balance.*` | `LegacyWorkerNames.kt` maps them in the worker factory. The periodic jobs (backup, reminders) keep their ids, constraints and unique-work names (KEEP); nothing is re-enqueued. A pending one-time refresh of the balance widget or card reminders is replaced by one job under the current name, as before. |
| Home-screen widgets | `com.ivy.widget.transaction.AddTransactionWidget`, `...AddTransactionWidgetCompact`, `com.ivy.widget.balance.WalletBalanceWidgetReceiver` | Empty subclasses in `com.ivy.*`, declared in the manifest with `widgetFeatures="hide_from_picker"` (a hint to the launcher, so the picker may list a widget twice on some launchers). |
| Quick Settings tile | `com.ivy.wallet.PaymentTileService` | The only tile declaration (a subclass of the real service), so the tile editor has no duplicate. |
| Launcher icon | `com.ivy.wallet.Launcher*` | Unchanged names (see above). |

Shortcuts (`xml/shortcuts.xml`) and the app's pending intents name no old class (an action, or the current
classes), so they need nothing. A notification posted before the update keeps an intent that Android cancels with
the update; tapping it does nothing. Remove these shims, and rename the aliases, with the storage migration
(PR-16) once no build from before the rename can be upgraded.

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
