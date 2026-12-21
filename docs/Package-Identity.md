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

## On-device storage (PR-16)

| Store | Legacy name | Fern name |
|---|---|---|
| Room database (`databases/`) | `ivywallet.db` (+ `-wal`, `-shm`, `-journal`) | `fernwallet.db` |
| Preferences DataStore (`files/datastore/`) | `ivy_wallet_datastore_v1.preferences_pb` | `fern_wallet_datastore_v1.preferences_pb` |
| SharedPreferences (`shared_prefs/`) | `ivy_wallet_prefs.xml` (+ `.bak`) | `fern_wallet_prefs.xml` |

`StorageIdentity` (`shared/base`) moves an older install's files on its first start, in `FernAndroidApp.onCreate`
before anything opens them; the Room database, the DataStore and `SharedPrefs` take their names from it.

- **Move, don't copy.** Each store is one atomic rename in its own directory: no extra space, no duplicate, and a
  kill at any moment leaves either the old or the new name. Before the database moves, its WAL is checkpointed into
  the file (`wal_checkpoint(TRUNCATE)`) and must be left empty, so the one file holds every committed write; an
  unfinished SharedPreferences write is resolved the way SharedPreferences does (the `.bak` wins).
- **Never an empty wallet.** A store that can't be moved (unreadable database, blocked checkpoint, full or
  read-only storage, or a Fern-named file or WAL of unknown origin already there) keeps its legacy name and is
  opened there, unchanged. The platform's corrupt-database handler, which deletes the file, is replaced during
  the checkpoint.
- **What a move removes.** Exactly three things, never a wallet: the old database's `-shm` and its empty
  `-wal`/`-journal` after the database was renamed; an unfinished `ivy_wallet_prefs.xml` that is replaced by its
  `.bak` (SharedPreferences' own recovery rule: the backup is the last complete write); and the migration's own
  bookkeeping (the failure stamp below). A conflict, a failed move or a corrupt file removes nothing.
- **Startup cost.** `StorageIdentity.names` runs on the main thread before Hilt builds anything that opens storage,
  because every consumer needs the name. In the steady state (nothing left under a legacy name) it is a few `stat`
  calls and opens no database. The one-time move is one open, one `wal_checkpoint(TRUNCATE)` (the WAL is bounded
  by SQLite's auto-checkpoint, about 4 MB, unless a reader keeps it from being checkpointed, in which case the move
  fails safely) and one rename. A database move that fails is tried again at each of the first three starts (the
  first attempt counts); after the third failure the database is left alone for 24 hours since the last failure (`fernwallet.db.move-failed` holds the count, its modification
  time the last attempt), so a wallet that can't be moved costs a `stat` per start, not an open. The DataStore and preferences are plain renames
  and are tried at every start. The legacy file
  stays in use throughout, a success removes the stamp, and a clock that went backwards just retries.
- **Conflicts.** A `<fern name>.moved` marker next to each store records that its Fern files are the wallet. If
  legacy files appear later (an older build installed over this one, possible while every build has version code
  206), they are kept and not used. Without the marker, Fern-named files are of unknown origin: the legacy files
  stay in use and neither is touched. Ordinary migration never deletes either wallet.
- **Delete all data erases both.** `LogoutLogic` empties the wallet that is open through its database and stores, then
  `WalletStorage.deleteInactive()` deletes the other identity's files: database, `-wal`, `-shm`, `-journal`,
  DataStore with its `.tmp`, preferences with their `.bak`, and the `.moved` markers and failure stamp that belong
  to files that are gone. A marker stays with the Fern wallet that is open. This happens after the rows were
  erased and is part of the unfinished-wipe state: if a file can't be deleted, or the process dies first, the wipe
  stays pending (the app shows only the wipe screen, imports and reminders refuse) and the next start finishes it.
  "Deleted" is never reported while one of those files remains. An older build that is installed afterwards finds
  no wallet and starts a new one; the next upgrade keeps the Fern wallet (its marker) and the next "Delete all
  data" removes that one too.
- **Unchanged:** database contents and schema history (`room_master_table`, migrations 105 to 134, the schema
  folder `shared/data/core/schemas/com.fernwallet.data.db.FernRoomDatabase/`), preference keys, the DataStore
  keys, Keystore aliases and wrapped backup passwords (stored inside these files), backup formats, WorkManager's
  and Glance's own files.
- **Kept legacy:** `datastore/ivy_wallet.preferences_pb`, written by a store old versions had and nothing has read
  since; it is not moved, only deleted by "Delete all data" (`LogoutLogic`).
- Tests: `StorageMigrationTest` (fresh install, older install with every table filled, a killed process's WAL,
  interrupted moves, repeated runs, `.bak`, both conflict cases, a stray Fern WAL, failed renames, a corrupt
  database, the retry backoff and the no-open steady state, and Room and `SharedPrefs` opening the resolved
  names), `WalletStorageTest` (what is removed and kept for either identity, mixed stores, stuck files, downgrade
  and upgrade after a deletion) and `DeleteAllStorageRoomTest` (the real wipe with both identities populated,
  either in use, a deletion that fails, a wipe killed half-way, a restart, a downgrade after a deletion).

## What intentionally did not change (legacy identities)

- **Launcher-icon aliases** `com.ivy.wallet.Launcher{Default,Mono,Graphite,Midnight}` (`AppIcon`, the manifest and
  `.github/apk-policy.json`). Android stores the enabled icon per component name, so a new name would reset the icon
  a user picked.
- **The `Ivy` appearance preset** is stored as `preset=Ivy` in `appearance_v1` and in backups. It is shown as
  "Violet" (`AppearancePreset.Ivy`).
- **The debug keystore** `debug.jks` (owner `O=Ivy Apps`) and its password (`IVY7834!DEbug`). A new key would change the signature and Android would refuse to update installed debug, demo and benchmark builds. Release signing is separate (`SIGNING_*` secrets) and never uses it.
- **External names:** the upstream repository and `Ivy-Apps` account (attribution, the `com.github.Ivy-Apps`
  detekt-explicit dependency and its `IvyExplicit` rule set id), and Gradle's own Apache Ivy publishing plugin.
- **Historical references:** `.gitleaksignore` fingerprints and the "before" column above.
- **Enforcement:** `scripts/ci/tests/test_legacy_branding.py` pins every allowed legacy reference to its file and wording; any other one, and any pinned one that is no longer needed, fails CI.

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
the update; tapping it does nothing. The shims and aliases stay while builds from before the rename (including
sideloaded ones) can still be upgraded; removing them would drop the user's widgets, tile, icon or scheduled jobs.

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
