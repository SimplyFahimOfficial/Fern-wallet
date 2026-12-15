# Backup format, encryption and scheduled backups

Status: implemented in PR-11 (`FIN-09`, `NEW-01`, `SEC-08` proposal A, `REL-03`). Code: `shared/data/core/.../backup/`
(`BackupArchive`, `BackupCrypto`, `BackupImages`, `BackupPreferences`, `BackupDataUseCase`) and `.../backup/auto/`.
Everything here is local: Fern Wallet has no `INTERNET` permission (the release APK policy check fails if one appears).

## 1. Format versions

A backup is a ZIP file, or, from format 4, optionally one encrypted container around that ZIP (section 4).

| Format | Introduced | ZIP content | JSON text | Written by |
|-------:|------------|-------------|-----------|------------|
| 1 | Ivy Wallet | `data*.json` (or a bare JSON file) | UTF-16 with BOM | never again |
| 2 | Ivy Wallet / Fern | `data.json` | UTF-16 with BOM | "previous format" export, wallet without exchange rates |
| 3 | PR-05 | `data.json` | UTF-16 with BOM | "previous format" export, wallet with exchange rates |
| 4 | PR-11 | `data.json`, then `media/*` | UTF-8 | default export, scheduled backups, the pre-restore copy |

The master plan called PR-11's format "v3", but PR-05 had already shipped 3 for exchange rates. Reusing 3 would have let
builds from PR-05 to PR-10 read a file that has images and settings they ignore, so PR-11 writes **4**. A version that
only knows 3 refuses a 4 with "made by a newer version" (`NEWER_VERSION`) and restores nothing; the reverse is
always possible: this version reads 1, 2, 3 and 4 and keeps reading them.

`formatVersion` is the field of `data.json`. A missing one means 1. Unknown JSON keys are ignored, so a later version can add
keys without bumping the number, as long as an older reader that ignores them still restores a correct wallet.

### "Previous format" export

Settings > Back up data > Use the previous format writes format 2 or 3 exactly as before PR-11 (UTF-16, one entry, no
images, the five original preferences). It stays for one release so a backup can still be opened in an older Fern or in
Ivy Wallet. Both exporters can be combined with a password, but then only **a Fern version that knows password
protection** can open the file (an older Fern or Ivy Wallet sees an unknown file), so the export dialog says so when both
are chosen.

## 2. Format 4 ZIP layout

```
data.json            UTF-8 JSON, first entry, so a reader can start decoding before it has seen an image
media/<id>.png       account logo (re-encoded by the app: square, at most 256 px)
media/<id>.jpg       account card background (at most 1080 px on the long side)
```

* `data.json` has every table of format 3 plus `dataStorePrefs` (section 3) and more keys in `sharedPrefs`.
* In an account, `customLogoPath` and `backgroundImagePath` hold the **entry name** (`media/<id>.png`), never a path of the
  device that made the backup. A path that names no entry (an absolute path, `../x`, a missing file) becomes "no image".
* Files before format 4 keep carrying device paths; they are read as before (the app only ever uses a path that points
  inside its own `account_media` folder).
* Entry names are validated by `BackupImages`: `media/` + 1 to 64 characters of `[A-Za-z0-9_-]` (the first not a symbol) +
  `.png` or `.jpg`. A different name below `media/`, a duplicate, or more than 512 images makes the file "not a backup".
  Entries elsewhere are read in memory and ignored; no entry is ever extracted to disk, so `../` names cannot write anywhere.
* An image's type and size are read from its header, never by decoding: PNG `IHDR`, JPEG start-of-frame. The type must
  match the extension, each side must be 1 to 4096 and the area at most 16 million pixels, or the file is refused as damaged.
  The bytes are never stored as they are: each referenced image is decoded and written again by `AccountMediaStore`, the
  same code that handles a picked image, to a new file name inside the private folder.

### Limits (uncompressed, so a zip bomb can't use them up)

| What | Limit | Result when exceeded |
|------|-------|----------------------|
| `data.json` and all non-image entries together, format 4 (UTF-8) | 128 MiB (`BackupArchive.MAX_JSON_BYTES`) | `TOO_LARGE` |
| The same, UTF-16 files (formats 1 to 3, bare legacy JSON) | 256 MiB (`MAX_LEGACY_JSON_BYTES`), the limit before format 4 | `TOO_LARGE` |
| One image | 4 MiB | `TOO_LARGE` |
| All images together | 64 MiB | `TOO_LARGE` |
| Images (`media/` entries) | 512 (`MAX_MEDIA_ENTRIES`, enforced by the reader) | `NOT_A_BACKUP` |
| Entries | 544 | `NOT_A_BACKUP` |
| Encrypted container | `MAX_LEGACY_JSON_BYTES` + all images + 1 MiB (`BackupCrypto.MAX_FILE_BYTES`) | `TOO_LARGE` |

The JSON limit is picked after looking at the first 64 bytes of the entry, so an old 256 MiB UTF-16 backup keeps restoring
while a format 4 file must fit 128 MiB. For format 4 the 128 MiB counts **everything that isn't an image together**: entries
before the JSON are counted against it when the JSON is read, and entries after it are cut off at what is left. The UTF-16
byte-order mark counts as 2 of the 256 MiB, in the reader and in the previous-format writer.

**The writer enforces what the reader accepts**, so Fern never reports a backup as saved that it would then refuse:
the JSON is at most 128 MiB (otherwise `BackupTooLargeException`, shown as "too large", nothing written), and images beyond 512
or 64 MiB in total, and images that vanished between being found and being written, are **left out and counted**
(`BackupWriteResult.mediaOmitted`). The confirmation and the scheduled-backup status say how many images were left out; the
counts of images saved are those of the file, not of what was meant to be written. `encryptTo` refuses an over-size
payload before deriving a key.

128 MiB is a reasoned bound, **not a measured one**: 100,000 transactions are about 60 MB as UTF-8 (about 120 MB as the
UTF-16 of format 3). `REL-03` asked for a limit tested on the low-end reference device; no device was available, so
`BackupV4AndroidTest.aHundredThousandTransactionsRoundTrip` is there to be run on a small-heap emulator, and an
`OutOfMemoryError` while reading is caught at the import boundary and shown as `TOO_LARGE` instead of crashing.

### Memory (REL-03)

Export writes the JSON straight into the ZIP as UTF-8 (`encodeToStream`), and the pre-restore copy is streamed the same
way. Import keeps the JSON bytes once (UTF-8, half the size of format 3's UTF-16) and decodes them as a stream, so there is
no string copy next to the bytes. A password protected backup is held in memory twice while it is opened (the file and the
decrypted ZIP); the decrypted bytes are wiped as soon as they are parsed.

An encrypted export builds the ZIP in a `BackupBuffer` (no copy on growth beyond the buffer itself, no `toByteArray`), and
`BackupCrypto.encryptTo` writes the header and then the ciphertext to the output without joining them; the plain buffer is
wiped afterwards. A scheduled run checks the stored file by streaming its SHA-256 and inspecting the bytes it already holds in
memory, so there is no second copy. Running out of memory is caught at the boundaries (manual export, import, scheduled run).
A manual export that fails, is too large or is cancelled before it was fully written deletes the document the system picker
had just created, so no empty or half file is left under a backup's name (a file that was written completely is kept).

## 3. What a format 4 backup contains

* Every table: accounts, categories, transactions (including skipped occurrences), budgets, loans and records, planned
  payment rules, tags and their links, credit cards and statements, settings, **exchange rates with manual overrides and
  dates**.
* **Account images** (logos and card backgrounds) as `media/` entries.
* **SharedPreferences** (`sharedPrefs`): show notifications, planned reminder days, hide balance, hide income, transfers as
  income and expense, start day of month, category sort order, and the app lock flag (see the rule below).
* **DataStore preferences** (`dataStorePrefs`, an allow-list in `DataStoreBackupPreferences`): `appearance_v1` (the encoded
  appearance: presets and colour overrides), the ten `feature_*` switches, and the Home support card switch. A test in
  `:shared:domain` fails when a feature switch is added and not decided on here.

Never in a backup: the app lock timeout, "hide in recents", "block screenshots", one-time flags (accepted disclaimer, dismissed
cards, notification permission asked), the dedup keys of reminders, anything of scheduled backups (folder, password,
status), and any other DataStore key (a leftover GitHub token from an old version is one: it is not on the list).

Values from a file are checked before they are stored: numbers must be in range (start day 1 to 31, reminder days one of the
offered options), booleans exactly `true` or `false`, the appearance text at most 32 KiB of printable ASCII. A value that
fails is ignored.

**Security settings only tighten.** A backup can turn the app lock on, never off, exactly as before; the other security
settings are not restored at all, because restoring one from an unauthenticated file would loosen it.

### Restore semantics

Unchanged from earlier versions, and tested by the same suites:

* The file is read, authenticated (if encrypted) and validated completely before anything is written.
* Accounts and categories merge with the wallet's own by id, then by unique name (`BackupIdentity`); transfers to missing
  accounts ask the user first.
* A copy of the wallet is saved, then everything is written in **one database transaction**; any failure leaves the database as it
  was and removes the copy. A copy that would be too large for Undo to read back refuses the restore (`TOO_LARGE`) instead of
  changing the wallet without one. A copy whose write failed in any way (an I/O error, running out of memory) leaves no
  `.partial` file.
* New in format 4: the images are stored (under new random names) after the checks and before the transaction, and deleted again
  on any exit that is not a commit: a refusal, a failure, a cancellation or running out of memory (a `finally`). A restore never deletes an existing image file, so Undo (which restores the
  old rows with their old paths) finds them. Files that no account uses any more stay until "Delete all data";
  this is a known, small leak.
* Preferences are applied after the transaction commits. Undo puts the SharedPreferences and the DataStore back from the
  copy exactly, including a preference that was unset.
* **Undo order.** Undo reads the current DataStore, applies the copy's preferences, then restores the database in a
  transaction. If the database step fails, the DataStore is put back as it was read, and **the copy is kept** (Undo
  returns false and can be tried again). The copy is deleted only after both steps succeeded.

## 4. Password protection (`BackupCrypto`)

Optional. The user types a password; it is never stored for manual backups. The whole format 1 to 4 ZIP is encrypted as one
AES-256-GCM message. Only `javax.crypto` is used: `SecretKeyFactory("PBKDF2WithHmacSHA256")`, `Cipher("AES/GCM/NoPadding")` and
`SecureRandom`. No algorithm is implemented by hand.

All numbers are big endian.

| Bytes | Field |
|------:|-------|
| 8 | magic `46 45 52 4E 45 4E 43 00` ("FERNENC" and a zero) |
| 1 | container version, `1` |
| 1 | KDF id, `1` = PBKDF2-HMAC-SHA256 |
| 1 | cipher id, `1` = AES-256-GCM with a 128 bit tag |
| 1 | flags, `0` (reserved: anything else is refused as a newer file) |
| 4 | PBKDF2 iteration count |
| 1 | salt length, 16 to 32 |
| n | salt, `SecureRandom`, 16 bytes, new for every file |
| 1 | nonce length, `12` |
| 12 | nonce, `SecureRandom`, new for every file |
| rest | ciphertext, then the 16 byte tag |

* **Key**: `PBKDF2-HMAC-SHA256(NFKC(password) as UTF-8, salt, iterations)`, 256 bits. The default is **600,000** iterations (the
  OWASP Password Storage Cheat Sheet value for this PRF). The reader accepts **100,000 to 2,000,000**; a header outside that
  is refused before any key is derived, so a crafted file can neither skip the work nor cost minutes. The password must be
  1 to 1,024 characters when opening; a new one needs 8 to 1,024 (`BackupCrypto.isAcceptableLength`). The same bounds are
  enforced by the dialogs (`NewPasswordFields`), the scheduled-backup controller (`PASSWORD_TOO_SHORT`/`PASSWORD_TOO_LONG`) and
  `BackupCrypto`, so no layer accepts a password another would refuse.
* **Authentication**: the header, every byte before the ciphertext, is the GCM additional authenticated data. Changing the version,
  iteration count, salt or nonce fails authentication exactly like changing the ciphertext.
* **Decryption** releases no plaintext before the tag has been checked (the JCA APIs return it only from `doFinal`), and the
  archive parser only ever sees authenticated bytes. A wrong password, a flipped bit, a cut file and an appended byte all end as
  `WRONG_PASSWORD_OR_CORRUPTED`; the two causes cannot be told apart and the message says so. Nothing is written to the wallet
  until after that.
* **Why not chunked**: a chunked GCM stream would be a protocol of our own to get wrong; one message is simple and standard.
  The cost is memory (twice the file), covered by the limits above.

### Who owns a password, and when it is wiped

A password is a `CharArray` and every holder wipes the array it owns. A dialog hands over a **copy** (`copyOf()`) and wipes its
own as it leaves the screen, so the request no longer depends on the dialog's lifetime. `BackupRequest` owns its copy.
Settings export wipes the copy when the file has been written, when it fails, **when the file picker is cancelled**
(`IvyWalletCtx.onCreateFileCancelled`, called by `RootActivity` when no document is returned) and in `onCleared`.
`AutoBackupViewModel.enableEncryption` owns its array and wipes it in a `finally`; both view-model launches start `ATOMIC`, so
the body, and its wipe, run even when the screen is gone before it starts.

### Test vectors

`shared/data/core/src/test/resources/backup-crypto/vectors.json` is produced by `generate_vectors.py` with Python's `hashlib` and
`cryptography`, which share no code with the app. `BackupCryptoTest` checks: the published PBKDF2-HMAC-SHA256 values (RFC 7914,
RFC 6070 style), NIST AES-GCM test case 16, that the independent file decrypts, that our encryption of the same inputs is
byte for byte the same file, that a decomposed Unicode password opens it (NFKC), every single-byte change, random multi-byte
fuzzing, truncation at every length, appended bytes, spliced files, every header bound, and the unique salt and nonce.

## 5. Scheduled backups (`NEW-01`)

Settings > Automatic backups. WorkManager periodic work (daily or weekly, `requiresBatteryNotLow`, **no network constraint**) plus
a unique "Back up now" job. The destination is a folder chosen with the system folder picker (`ACTION_OPEN_DOCUMENT_TREE`):
no storage permission, only that tree, a persisted read and write grant. Fern writes the files; if another app syncs
the folder, that app does the syncing.

### A run (`AutoBackupRunner`)

0. **Settings are changed atomically.** `AutoBackupStore` keeps a revision that every change to the settings, the saved password
   and `clear()` bumps, and `transaction {}` (one process-wide lock) makes a read-modify-write of those one step. The
   controller (`chooseFolder`, `enableEncryption`, `disableEncryption`, `forgetEverything`, `setKeep`, ...) only changes
   them through it, so a half-changed state (encryption on with no password) is never visible, and `Delete all data` can't
   interleave with a change.
1. Skipped if off, no folder, or "Delete all data" is running or unfinished. One run at a time per process.
2. The folder's grant must still exist, or `PERMISSION_REVOKED` (not retried; the user chooses the folder again).
3. If encryption is on, the password is unwrapped from the Keystore. If that fails the run fails with
   `CREDENTIALS_UNAVAILABLE`. **It never writes a plain file instead.**
4. The backup is built **in memory** while no restore, Undo or wipe is writing the wallet (`withStableWallet`; a restore that holds
   the wallet for over a minute makes the run fail as `WALLET_BUSY` and retry).
5. The wallet is held only while the bytes are built (memory), not while the storage provider writes. The run records the
   settings revision first. The file is written and then **read back**: same size, same SHA-256 as the bytes built, and the
   bytes must open as a backup (decrypted with the same password) with the same format, account, transaction and image counts
   (images that were left out are not compared).
6. Publishing depends on the provider (`BackupFolder.canRename`, from `FLAG_SUPPORTS_RENAME`):
   * **With rename:** write `<name>.part`, verify, then rename to `<name>` with the wallet held. A `null` from `rename` despite
     the flag fails the run (`WRITE_FAILED`).
   * **Without rename:** create the marker `<name>.incomplete` first, then `<name>`, write and verify, then **delete the
     marker** to publish. A `<name>` that has a marker is unfinished: never listed, counted or kept. Nothing is copied under the
     wallet lock. The marker's name is checked as the provider made it: recovery pairs a marker with its file by name, so a
     marker the provider renamed fails the run before the file is created. `SafBackupFolder.create` asks the new document itself for its display name (not a folder listing, which a provider may answer from a cache); if it can't say, the document is deleted and the run fails. If that deletion can't be confirmed either (`BackupFolderCleanupException`), the marker stays, so the file that may exist is never taken for a backup; the next run removes both.
   Before publishing, with the wallet held and the store locked, the run checks that the revision is unchanged and that
   scheduled backups are still on; otherwise the result is `Superseded`: the file is discarded and the run starts again from
   the current settings (at most 3 attempts, then it is skipped). So a run that began as plain can never publish a plain file
   after encryption was turned on, and a changed password never leaves a file only the old one opens. If "Delete all data"
   ran during the write, the file is deleted and nothing becomes final.
7. Only after that, older files **with Fern's own names** beyond the newest *N* (3, 5, 10 or 30; default 5) are deleted, oldest
   first. The new file is never a candidate and at least one is always kept. Files with other names are never listed for deletion.
8. Failure at any step, or cancellation, deletes the `.part` file (or the file and its marker, marker last, so an interrupted
   cleanup leaves the marker that says the file is unfinished) and leaves every earlier backup alone. **A marker is deleted only
   after its file was deleted (or was already gone)**: if the provider can't delete the file, the marker stays, at the end of
   the run and at the start of the next ones, so the file is never mistaken for a backup. `.part` files, markers and the
   files they mark left by a killed process are deleted at the start of the next run and were never counted as backups, so a
   retention pass can't delete a good backup in favour of an incomplete one.

Failures are shown in Settings with what happened and what to do: folder permission revoked, folder full, write failed, file
didn't read back, password unreadable, not enough memory, a restore was running. Messages carry no data, and logs hold only the
exception's class name.

### The saved password (`BackupCredentialVault`)

* Manual backups never keep the password. For scheduled encrypted backups the user types a password in a dialog that says plainly
  what keeping it means, and confirms.
* It is stored only as `v1:` + Base64(IV + AES-256-GCM(password)) under a non-exportable **Android Keystore** key
  (`fern_auto_backup_password_v1`, no user-authentication requirement, because no user is there). The key is replaced when the
  password is set again and deleted with "Delete all data".
* Turning encryption off is a separate, confirmed action that also deletes the saved password.
* Switching scheduled backups off keeps the folder grant on purpose, so switching them on again works without choosing the folder
  again. Choosing another folder and "Delete all data" release it. If Android refuses to keep a chosen folder (`keepAccess`
  returns false), nothing is saved and the screen says the folder can't be kept.
* Errors of a change (folder access, password not saved, password too short or too long, any other failure as `NOT_CHANGED`
  without saying what) are shown in a dialog, not dropped.
* Changes are queued in the order of the taps: the view model takes its (fair) mutex on the calling thread and only then
  runs the change on IO, so two taps on the retention or interval controls can't be applied in reverse.
* Not recoverable: if the password is forgotten, or the Keystore key is lost, encrypted backups cannot be opened. Fern says so
  where the password is set.

### Delete all data

Cancels the work (periodic and "Back up now"), gives back the folder grant, deletes the saved password and key, clears the settings. Backup files already in the
folder (and exports saved elsewhere) are the user's and stay, as the confirmation says.

## 6. Threat model

| Threat | Handled by | Residual risk |
|--------|-----------|---------------|
| Someone gets a backup file (cloud folder, messenger, lost drive) | Optional AES-256-GCM; the UI recommends it for synced folders | Plain backups are readable by design; a weak password can be guessed offline (PBKDF2 slows it, doesn't stop it) |
| A crafted or damaged file | Header-only image checks, size limits, entry validation, in-memory parsing, one transaction, authentication before parsing | A file can still be large enough to hit memory limits on a small device (shown as `TOO_LARGE`) |
| Tampering with an encrypted file | GCM tag over the header and the ciphertext | None found; any change is rejected before restore |
| A tampered **plain** file | Values are validated; security settings only tighten | A plain file can contain any wallet data: restoring it is restoring that data. Use a password if the file travels |
| Downgrade by editing the iteration count | The header is authenticated; bounds 100,000 to 2,000,000 | A file made by someone else with few iterations opens for whoever knows its password; that is their file |
| Another app reads the saved scheduled-backup password | App-private storage + Keystore wrapping | Code running as Fern on an unlocked device can ask the Keystore to unwrap it, as the scheduled run does. Root or a debugger defeats this. This is the cost of unattended encryption |
| Android backup/transfer copying the wrapped password | `allowBackup=false`, data extraction rules; the key can't leave the Keystore | A wrapped value without its key is useless, and scheduled backups would need to be set up again |
| A scheduled run races "Delete all data" or a restore | `withStableWallet` and the wipe token; publishing only with the wallet held | None known |
| A run races a change of encryption, password or folder | Settings revision checked at the moment of publishing, under the same locks as the change | None known |
| A crash or a full disk while writing | `.part` / marker protocol; leftovers removed next run and never counted | A provider whose delete fails leaves the leftover until it can be deleted |
| Silent fallback to plain text | Run fails with `CREDENTIALS_UNAVAILABLE`; turning encryption off is a confirmed action | None |
| The pre-restore copy (for Undo) | Stays in app-private storage and is deleted by "Delete all data" | It is a plain copy of the wallet as it was before the restore, as it has been since the Undo feature; the app's own storage protection applies |
| Passwords in memory | Char arrays wiped after use; never in saved instance state, logs or files; no readable decrypted copy is ever written to a file | The JVM can't wipe `String`s (Unicode normalisation and the text field copy the password into immutable strings); they live until garbage collected |

Out of scope: an attacker with root or forensic access to an unlocked device, malicious firmware, and anything about the cloud
service that syncs a folder.

## 7. Recovery limitations (tell users)

* A forgotten password cannot be recovered, by the user, by the developers or by Fern.
* After a restore on a new phone, scheduled backups are **off**: the folder grant, the schedule and the saved password belong to the
  device. Choose the folder again in Settings > Automatic backups.
* Restoring a password protected backup needs the original password even if the Keystore still holds it.
* A scheduled backup is restored from Settings > Import data by picking the file in the backup folder.
* Format 4 files can't be opened by a version that only knows format 3 or earlier. Use "previous format" to make a backup for one.
* The scheduler is inexact (Doze, battery saver): a run may be late. Settings warns when the last backup is more than twice the
  schedule old.
* Restores add new image files and never delete old ones, so storage grows by the size of the images in each restored backup until
  "Delete all data".

## 8. Tests

JVM: `BackupArchiveV4Test`, `BackupArchiveRejectionTest`, `BackupArchiveTest` (formats and rejections), `BackupCryptoTest` (vectors,
tamper, bounds), `BackupV4UseCaseTest` (round trip, images, preferences, rollback, Undo, encrypted restore, old format),
`BackupPreferencesTest`, `BackupFeatureKeysTest`, `AutoBackupRunnerTest` (fake folder with injected failures: revoked grant, full
folder, interrupted write, corrupt read-back, killed process, cancellation, wipe and restore races, retention, no-rename
providers), `AutoBackupSafetyTest` (changes of encryption, password, folder and schedule while a run is in flight, marker
protocol, retention, oversize and omitted images, password limits, folder access), `BackupLimitsTest` (reader and writer limits,
the 256 MiB legacy case, the byte-order mark, the shared 128 MiB of everything but images), `BackupResilienceTest` (cleanup after failure, cancellation and out of memory, failed Undo keeps its
copy, honest counts), `AutoBackupControllerTest`, `CredentialWrapperTest`, `AutoBackupStatusUiTest`.
Robolectric: `AutoBackupWorkTest` (the real WorkManager: constraints, periodic interval, replace and keep policies),
`BackupDialogsTest` (password dialogs and the automatic backup screen), `BackupPasswordOwnershipTest` (a request keeps its
password after the dialog is gone; the arrays are wiped), `AtomicWritesRoomTest` (wipe).
Paparazzi: `AutoBackupScreenPaparazziTest`. Instrumented (emulator job): `BackupV4AndroidTest` with the real Room, ImageDecoder and
DataStore, and `BackupDataUseCaseAndroidTest`.
