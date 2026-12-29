# Release readiness

> **Status note.** The one-time logo import ([PRIVACY.md](../PRIVACY.md)) added the `INTERNET` permission. Statements below that say "no `INTERNET`" describe the build they were measured on; the current policy is `.github/apk-policy.json`.

## PR-14: independent production-readiness audit (after #88)

Same evidence levels as below. Environment: Linux x86_64 sandbox, JDK 21.0.13 (Corretto), Android SDK platform 37.1,
build-tools 36.0.0, no emulator, no device.

**Gates (run, after the review round below):** `testDebugUnitTest --continue` 1,858 tests (`:app` in both flavors), 0 failed,
except in the last local run the six `SearchPaparazziTest` goldens of an untouched module, which crashed in layoutlib
(`BackgroundThread`: looper null, an initialisation race under load) and passed when that module was run again, as in
every earlier run and in CI; `verifyPaparazziDebug` pass, no golden changed; `detekt` clean; `assertModuleGraph` pass; `lintRelease` +
`lint_gate.py` no errors (407 warnings, 38 hints, as in PR-13); CI script tests pass; `assembleFossRelease
assemblePlayRelease bundlePlayRelease` with a throwaway key: v2 signature verifies, `check_apk_policy.py` passes both APKs
(543 of 543 saved icons) and the bundle. Every regression test below was run against the code before its fix (or with
the fix removed) and failed there.

| # | Severity | Defect (evidence) | Fix | Test |
|--:|---|---|---|---|
| 1 | High | Card amounts lost their decimal point in locales that group with "." (de, es, it, nl, pt-BR, tr, id, da). Pay card, Edit card and the statement form pre-fill `BigDecimal.toPlainString()` ("1234.56"); `normalizeAmount()` stripped the locale's grouping "." first, so a suggested payment of 1234.56 was saved as 123456, and saving an unchanged card multiplied a limit or opening balance with decimals by 10, 100 or 1,000 | Stored values and typed text are kept apart: fields are pre-filled with `CardFormValidator.formatAmount` (every digit, the locale's decimal separator, no grouping) and read with `parseAmount` (`AmountText.kt`), which reads that back exactly in every locale; typed text keeps its old reading, a lone separator before three digits ("1.500") following the locale; grouping is validated (groups of three, or Indian two-then-three), so "1.500.50", "12,3,4" and "1e5" are refused; digits of any script and the Arabic separators are accepted | `CardFormValidatorTest` (four locales, 3+ decimals), `AmountTextTest` (round trip over eight locales) |
| 2 | High | Generic CSV import (`ParseFields.parsePositiveDouble`) dropped commas: "12,50" became 1250, "1.234,56" 1.23456, "1 234.56" 1.234 and "1.500.50" 1.5, "1e5" 15, "12a34" 1234; a ';' file had every comma replaced by a space before parsing; the multiplier multiplied a `Double` (115 ÷ 100 was 1.1500000000000001) | Same strict reader. The file's decimal separator is what its amounts prove (a decimal, both separators, or repeated grouping such as "1.234.567"); it decides a lone "1,250". When no row proves one, or rows disagree, such a value is refused with the reason, never guessed. A sign, currency symbol or code and parentheses around the number are ignored; anything inside it is refused. Transaction and receiving amounts use the same rule, and the mapping preview uses the same function on the same columns as the import. The multiplier moves the decimal point exactly. ';' files are parsed with ';' as the separator | `CSVImporterV2Test` (26), `CSVViewModelTest` |
| 3 | Medium | CSV "Date first" (the default) read a year-first date as year-day-month: "2026-05-01" became 5 January | Year-month-day is tried first; year-day-month only when that fails | `CSVImporterV2Test` |
| 4 | Medium | Restore: an account without a currency (older and Ivy backups) took the wallet's base currency from *before* the restore (`AccountMapper.toDomain` → `getBaseCurrency()`), while the backup's settings then set another base currency | `importableAccounts` fills it from the backup's base currency, the one matching already used | `BackupRestoreIdentityTest` |
| 5 | Medium | Deleting a category only deleted its row; transactions, planned payments and budgets kept the dead id, so expenses counted in totals but in no pie-chart slice or report category (`PieChartAct` slices are existing categories plus "Unspecified" = null), and new occurrences carried it. A failed delete was an uncaught exception | `DeleteCategoryUseCase`, one Room transaction: `categoryId` set to null on transactions and planned payments; the id removed from budgets; a budget that listed only this category is deleted (an empty list means "every category"), and the dialog says so. On failure or cancellation nothing changes, the repository caches are reset and the exception (or cancellation) propagates; the screen shows "Nothing was changed" | `DeleteCategoryRoomTest` (real Room: effects, budgets, rollback on failure, rollback on cancellation) |
| 6 | Medium | Loans: "You owe / are owed" added loans of different currencies as raw numbers; paid amounts summed in `Double`, so ten payments of 0.1 on a loan of 1 left it pending (0.9999999999999999) | `loanTotals` converts each outstanding balance with `ExchangeRatesLogic`; a loan without a rate is left out and its currency shown with `MissingRatesNotice` (also when no total is left); `paidAndTotal` sums in `BigDecimal` | `PaidAndTotalTest` (precision, conversion, missing rate, settled loan) |
| 7 | Low | `EditPlannedViewModel.start` crashed (`findById(...)!!`) when its rule was gone (paid from a reminder, account deleted) and the screen restarted | Closes the screen | read |
| 8 | Low | F-Droid recipe ignored only `-rc` tags, but `RELEASE.md` allows any `-suffix` prerelease | `UpdateCheckIgnore: '-'` | read |

### Review round on PR #90 (HeyDeer, Vorflux, CI)

All review comments (twelve, then five and one on later pushes) were reproduced or checked against the code; every one held.

| Finding | Resolution |
|---|---|
| A pre-filled three-decimal amount ("12.345") read as 12345 in German (HeyDeer) | Row 1: stored values are formatted for the locale and read back exactly |
| "12.3.4" / "1.500.50" accepted as 1234 / 150050 (HeyDeer, Vorflux) | Row 1: grouping structure validated, malformed text refused |
| Arabic separators refused (HeyDeer) | The device's own decimal and grouping characters and the Arabic ones are accepted, digits of every script too |
| "1.234.567" did not count as evidence for "1.250" (HeyDeer) | Row 2: repeated grouping proves the convention |
| A file of whole-euro amounts ("1.250", no decimals) read 1000× too small (Vorflux) | Row 2: with nothing in the file to decide, such a value is refused with the reason (Vorflux suggested reading it as grouping; refused instead, since a three-decimal currency such as KWD writes the same text) |
| The mapping preview and the import read "1,250" differently (HeyDeer) | Row 2: one function, one set of columns, for both |
| Loans with no rate left out without a word (HeyDeer, Vorflux) | Row 6: currencies named by the notice |
| The conversion half of the loan fix had no test (Vorflux) | `loanTotals` tests |
| Second round: `٫٥٠` lost its leading Arabic decimal separator and imported as 50 (HeyDeer) | The CSV number part keeps any decimal separator right before the first digit |
| Second round: a column of only undecidable amounts failed the mapping, so Continue was disabled with no reason (HeyDeer, Vorflux) | Such values show "is ',' or '.' the decimal separator?" in the preview and don't fail the column; the review lists each refused row with the reason, and the file's other rows import. Letting the user choose the convention would be a new setting: not added |
| Second round: the preview/import parity test re-implemented the preview (Vorflux) | `CSVViewModel.amountStatus` and `fileDecimalSeparator` are called by the test, on a file whose evidence is beyond the 20 sampled rows |
| Second round: a leading '+' was refused in card fields (Vorflux) | One leading sign, '+' or '-', is accepted again; "+-1" and "1+2" stay invalid |
| Third round: `lookUpLatest` called the throwing `loadedTransaction()` accessor (Vorflux; unreachable today) | It takes the nullable property; null keeps what was looked up |
| Budgets kept the deleted category (Vorflux) | Row 5 |
| A failed category delete crashed the app (Vorflux) | Row 5 |

**CI: `EditorRecreationTest` expected 12.3, got 0.0** (failed on the PR's first push, passed on `main` and locally).
Two causes, both real:
- *The test.* `EditTransactionViewModel.start` sets `loadedTransaction`, reads the transaction's tags (IO), shows it and
  only then starts the draft watcher. The test waited for `loadedTransaction`, typed, and gave the draft a fixed 0.5 s to
  reach the `SavedStateHandle`. A probe right after typing showed `draftJob=null draft=null`; with the wait removed the
  test fails exactly as CI did. It now waits for the draft itself and asserts its amount and title; no delay remains.
- *The editor (a production defect the stricter test then exposed).* `display(transaction)` suspends for its lookups
  (the account, the category) and then set `amount` from the transaction it was *called with*. An amount typed during
  those lookups (the amount keypad opens with a new transaction) was reset to 0, in the screen and in the draft. Seen in
  a full local run under load: the editor held 12.3, then its draft held 0.0. `display` now looks up the latest
  transaction (`lookUpLatest`: again if input changed it meanwhile) and applies everything without suspending.
  `LookUpLatestTest` reproduces the interleaving deterministically; a 40-iteration loop of the Robolectric test did not hit
  the window on either version, so that test alone cannot prove it.

### Review round 4: a deleted category could return through a stale save

`DeleteCategoryUseCase` clears the references and deletes the category in one transaction, but every writer is a bare
`@Upsert`: a save by a screen or worker that loaded the category earlier ran after that commit and wrote the dead id
back (reproduced; the tests below fail without the guard). Paths: the transaction editor, bulk editor, loan records,
planned-payment save and `rebuild`/`topUpAll` regeneration, CSV and backup writes, budget edit and reorder.

- **Fix, at the one place all of them go through.** `RoomDbModule` now provides `WriteTransactionDao`,
  `WritePlannedPaymentRuleDao` and `WriteBudgetDao` wrapped by `CategoryChecked*Dao` (`CategoryReferences.kt`). Each save
  runs in one Room transaction that first reads the `categories` table (`CategoryDao.findExistingIds`; never the
  repository cache), then writes. Room serializes write transactions, so a save either runs before a deletion (which then
  clears what it wrote) or after (and sees the category gone). No schema change, no migration.
- **Policy.** Transactions and planned payments: the established "Unspecified" (`categoryId = null`). Budgets: the dead
  id is dropped from the list; a single save (edit, reorder) that would leave a budget that had categories with none is
  refused with `DeletedCategoryException` and a message (`BudgetCreator`; reorder skips that budget), never saved empty,
  which would mean every category. A bulk save (backup restore, Undo) drops dead ids from mixed lists and leaves a budget
  with only dead ones exactly as it is, so a restore of data an older version corrupted neither fails nor widens it.
- **`DeleteCategoryUseCase`** reads the live ids too, so a budget that also lists a long-deleted id is cleaned instead of
  making every deletion fail.
- **Backup restore, Undo and CSV import** save categories before the rows that use them in the same transaction, which
  the check sees (tested). One consequence: a backup row with a category id that is in no category of the backup is now
  restored uncategorised instead of dangling.
- **Tests (`DeletedCategoryWritesRoomTest`, real Room, 16):** stale save of transactions, rules and budgets after a
  deletion; regeneration of a stale rule (uncategorised, stable on repeat); the providers Hilt uses return the checked
  writers; an interleaving in each direction (a deletion starting during a save's transaction waits for it; a save
  starting during a deletion waits and finds the category gone); a race of 4 savers against a deletion, 12 rounds;
  rollback after a failing write and after a failing deletion. Mutation checks: no check, the check outside the
  transaction, a budget saved empty, and the use case writing back dead ids each fail the tests aimed at them.
- **Not changed:** a stale editor still *shows* a deleted category until it is reopened; saving stores it uncategorised
  without a message. Messaging every such save would be a new interaction.

### Review round 5: restore and Undo of a budget whose categories are all missing

The bulk budget write (`WhenNoCategoryIsLeft.KEEP_AS_IS`, used by restore and Undo) kept a budget's ids when none of its
categories exists, silently. It is now an explicit, reported rule. Older versions left the ids behind when a category
was deleted, so backups with such budgets exist; they must restore completely.

| Case | Restore | Undo |
|---|---|---|
| some categories missing | restored with the others (dead ids dropped); named on the result screen | same rows as before, dead ids dropped |
| every category missing | restored exactly as it is (ids kept), succeeds; named, with "counts no spending until you edit it" | restored exactly as it was; named in the message after Undo |
| nothing missing, unrestricted budget, deleted budget | unchanged, not named | unchanged |

Why the ids are kept: the alternatives each break a stated rule. Emptying the list makes a budget for every category;
dropping the budget loses user data; refusing fails an otherwise valid restore. The ids also let the budget cover its
categories again if a later restore brings them back. Editing such a budget works: the edit path (`REFUSE`) drops the
dead ids and asks for a category, never saving it empty.

- **How it is decided.** `insertDataToDb` saves the categories, then the budgets, then asks
  `CategoryReferenceGuard.categoryLosses` against the `categories` table in the same transaction, so a category of the
  wallet that is not in the backup counts as present (a restore merges). A rolled-back restore or Undo reports nothing.
- **Reporting.** `ImportResult.budgetsMissingCategories` renders on the result screen (long lists scroll inside a bounded
  area so Finish stays reachable). `BackupDataUseCase.undoLastImportReporting()` returns an `UndoReport`;
  `undoLastImport(): Boolean` is unchanged for its callers. Undo names only budgets that now cover nothing, since
  dropping a dead id from a list that still has a live one changes no coverage.
- **Tests.** `BackupBudgetCategoriesRoomTest` (10, real Room, the app's writers and the real `BackupDataUseCase`):
  partial and total loss, a category present in the wallet but not the backup, a legacy-format backup (no
  `period`/`createdAt`), a hidden budget, Undo, Undo with nothing to undo, a restore that fails after its budgets were
  written (nothing persists or is reported) and an Undo that fails (nothing half-undone, retry works). Mutations
  (widen to every category, throw, stop reporting on restore, stop reporting on Undo, report hidden budgets) each fail
  the tests aimed at them. `ImportResultPaparazziTest` (3 cases, light and dark) shows the note, the baseline without
  it, and a 24-budget list.

### Correction: `EditorRecreationTest` had a second cause

Round 3 explained the `expected 12.3, got 0.0` failure as typing that arrives *before* the editor's draft watcher
starts. It failed again in a full run, with the editor holding 12.3 and the draft `0.0`. A probe showed the other
ordering: the watcher is a `snapshotFlow`, which only sees a change after `Snapshot.sendApplyNotifications()`. A running
app's frame loop sends that; a Robolectric test without a composition does not. So the test passed only if the typing
came *before* the watcher. Not a production defect. `awaitMain` now sends the notification as a frame would, and a new
test types only after the watcher is running (deterministic: it fails on every run when the notification is removed).
The earlier "passes 40 times in a row" evidence proved nothing, since that loop never reached this ordering.

**Behaviour that changed on purpose:** a CSV value such as "8,300" in a file with no other evidence is now refused
(it was read as 8300); one existing test's receiving amount was written "8,300.00" so it keeps testing the transfer.

**Checked, not changed (read unless noted):** Ledger transfer signs, `toAmount`, missing rates and soft-deleted rows;
`Exchange` (DECIMAL128, no 1:1 fallback); budget and credit-card division guards; recurrence month-end and leap days;
planned-payment top-up idempotency; save, duplicate and delete of transactions (one transaction, double-tap guarded);
account and card deletion; migrations 130 to 134 against the exported schemas; backup crypto (PBKDF2 600k, GCM, header as
AAD), streaming size limits, no zip-slip; app lock (elapsed realtime, fail closed, no first-frame leak), FLAG_SECURE and
recents, widget hiding, notification visibility, FileProvider (`cache-path` only), immutable PendingIntents, no logging in
release. OkHttp is in the release dex (pulled in by Coil 2, **run**: 133 `okhttp3` entries in the R8 mapping). At the time of this audit
without the `INTERNET` permission it could not reach the network; since the logo import the permission exists, so the app-wide image
loader (`OfflineImages`) refuses every connection and only the import (`GuardedHttp`) opens one.

**Remaining risks (not fixed: a design decision or not reachable today):**
- Automatic-backup retention selects by file name, so two devices backing up into one synced folder delete each other's
  backups beyond the kept count. Fixing it changes the file names; owner decision.
- The generic CSV import commits outside `BackupDataUseCase.csvImport` (the wipe and restore lock). The review screen
  must stay open across a wipe for it to matter, which navigation does not allow today.
- Restore checks only the account references of transactions; dangling category, loan or tag ids in a hand-edited
  backup are imported as they are. Deleting an account leaves its loans pointing at it.
- "Hide balance" covers Home, Balance, Reports and the widget; the Accounts tab and reminder texts still show amounts
  (`PRIVACY.md` documents the reminders). Extending it is a feature.
- `CreditCardReminderWorker` retries a failed top-up without a cap (bounded by WorkManager's 5 h backoff).
- The Pay card suggestion for a source in another currency is rounded to 2 decimals and converted through a `Double`;
  it is a suggestion the user can edit.
- A budget whose stored category list cannot be parsed reads as "every category" (legacy `Budget.parseIdsString`); not
  reachable from the app's own writes.
- Any app can send `RootActivity` a "mark paid / skip" intent for a planned payment whose UUID it knows (UUIDs are not
  exposed); it still needs the user to open or unlock the app.
- Everything in section 9 below (device, emulator, Play Console, F-Droid) is still **not verified**.

**Verdict: CONDITIONALLY READY.** Apart from the shared-folder retention risk above, no known open defect loses or
corrupts data on the paths checked. Before the first tag: the
emulator jobs of CI, the device checklist of section 9 and the Play signing-certificate check. (The Iconsax icons were
replaced with licensed artwork in PR-16, [ICON_LICENSES.md](../ICON_LICENSES.md).)

## PR-13

The final audit before the first release of the plan in [FERN_WALLET_MASTER_PLAN.md](FERN_WALLET_MASTER_PLAN.md). It
records what was checked, what was fixed, what was left and why, and exactly what could not be verified. Evidence
levels: **run** (a command ran here and its result is quoted), **read** (code review, no run), **not verified**
(needs a device or a service that was not available).

Environment of every "run" below: Linux x86_64 sandbox, JDK 21 (Corretto 21.0.13), Gradle 9.9.3, AGP 9.5.0, Android SDK
platform 37.1, no emulator and no device (no KVM).

## 1. Result

| Gate | Result |
|---|---|
| `./gradlew testDebugUnitTest --continue` (all modules, `:app` in both flavors) | **run**: 1,660 tests, 0 failed, 0 skipped |
| `./gradlew verifyPaparazziDebug` | **run**: all pass except two Balance (Light) goldens, which changed on purpose and were reviewed image by image and re-recorded (section 5) |
| `./gradlew detekt` | **run**: clean (after fixing 3 findings in this PR's own code) |
| `./gradlew assertModuleGraph` | **run**: passes |
| `./gradlew lintRelease` + `scripts/ci/lint_gate.py` | **run**: no errors (407 warnings, 38 hints; not compared with `main`) |
| CI script tests (`python3 -m unittest discover ...`) | **run**: 95 tests pass (4 new, for the icon check) |
| `:ci-actions:*:test`, Compose stability | **run**: pass; 0 unstable composables |
| Release build, both flavors + Play bundle, throwaway key | **run**: builds; v2 signature verifies; `check_apk_policy.py` passes for both APKs and the bundle |
| `actionlint` 1.7.12 on all workflows | **run**: clean (shellcheck was not installed, so the shell inside `run:` blocks was not linted) |
| Emulator jobs: androidTest (Room migrations, backup), release smoke test | **not verified**: no emulator here; the jobs run in CI |
| Anything on a physical device | **not verified** (section 9) |

## 2. Build flavors, identity, signing, offline

See [STORE_DISTRIBUTION.md](STORE_DISTRIBUTION.md#build-flavors). Checked on the built APKs:

- **Identity.** Both flavors: package `com.fernwallet.app` (the ID when this was measured), label "Fern Wallet", `minSdk 28`, `targetSdk 36`. Against the
  APK of `main`: the same package, SDK levels, ABIs, label and permission list; the only manifest difference is that the
  two Play-library entries (`com.google.android.gms.version`, `PlayCoreDialogWrapperActivity`) are gone. The Room schema is
  untouched (version 134), so installing the new APK over `main`'s runs no new migration.
- **Signing.** Release signing is the same `signingConfigs.release` for both; with the `SIGNING_*` variables unset the APK is
  left unsigned (a source build used to fail with "Keystore file not set"). `release.yml` still refuses anything not signed
  with the release key, the public debug key or a CI key. **Updates in place depend on the certificate, not the flavor**:
  GitHub to GitHub works; GitHub to or from Play works only if Play's app-signing key is Fern's release certificate
  (`RELEASE_CERT_SHA256`, to check in Play Console, **not verified**); official F-Droid builds are signed by F-Droid's key,
  so there is no in-place update between F-Droid and either of the others (backup, reinstall, import). See
  [STORE_DISTRIBUTION.md](STORE_DISTRIBUTION.md#updating-between-channels).
- **Offline.** Since PR-05 no `INTERNET` permission; the logo import (PR #95) allowlists it for that one feature in both
  APKs and the bundle, and `check_apk_policy.py` checks the bundle against the allowlist too. Permissions: the 8 of `main` and `INTERNET`.
- **No proprietary libraries.** No `com.google.android.gms`, `com.google.android.play` or `com.google.firebase` class in
  the dex of either flavor, none among the 245 SBOM components, and the Gradle guard fails `foss` if one is added
  (tried: a Play library as `fossImplementation` fails and names five artifacts; as `playImplementation` it passes).
- **Flavors differ only by name today.** The classes, members and sizes of the two dex files are identical (one obfuscated
  identifier differs). The master plan's `SUP-02` wanted the Play review call behind the `play` flavor; the call was
  unreachable (`rateUsCard()` was in no list, `reviewFernWallet()` had no other caller) and was deleted with the libraries
  only it used, so there is nothing to put behind the flavor.

## 3. Defects found and fixed in this PR

| # | Finding | Severity | Fix | Proof |
|--:|---|---|---|---|
| 1 | **Saved icons disappeared from release builds.** Icons are stored by name and resolved with `Resources.getIdentifier`; the resource shrinker removed 523 of 543 `ic_vue_*` / `ic_custom_*` drawables, so a saved category or account icon fell back to the default (`docs/compat/icon-ids.txt` promises they keep resolving). | High (user data, every release build) | `app/src/main/res/raw/keep.xml` | the APK of `main` had 20 of 543; now 543 of 543. `check_apk_policy.py --drawables-dir` fails a build that loses any, in `android-checks.yml` and `release.yml`; it fails on `main`'s APK and passes on the new one. Cost: +420 KB |
| 2 | **Legacy CSV import invented a date.** A date that could not be parsed became "one year before now" and the transaction was imported. | High (silent wrong money data) | the row is rejected and counted as failed (same for a due date); blank dates behave as before | regression test on real Room data; fails against the old importer. The first version of this fix was itself reviewed: see section 3a |
| 3 | **Legacy CSV import never recorded its failed rows** (`persistentListOf().add()` returns a new list that was discarded). | Medium | mutable list | same test |
| 4 | Small status text failed WCAG AA on light themes (income 1.98:1, overdue 3.27:1, against 4.5:1). | Medium (accessibility) | `FernPalette.smallText`, used for field errors, the wrong-password message, budget status and the net-worth figures | `ContrastAaTest` over every preset, mode and surface; fails (with those numbers) when the helper is reduced to the raw colour |
| 5 | Fixed 48 dp height of the two CSV buttons clipped text at large font sizes. | Low | `heightIn(min = 48.dp)` | read |
| 6 | `./gradlew testDebugUnitTest` and `lintRelease` would have silently skipped `:app` once flavors existed. | Medium (CI blind spot) | aliases registered in `app/build.gradle.kts` | **run**: `:app:testFossDebugUnitTest` and `:app:testPlayDebugUnitTest` both ran in the 1,660 tests |

### 3a. Review round on PR #87 (HeyDeer, Sourcery)

The first CSV fix introduced problems of its own. All were reproduced, fixed and covered by tests that fail against the
previous code (when first written, 12 of the 14 tests of `CsvImportIntegrityTest` failed on the old importer; the class was later split, see 3c; `JoinTransferLegsTest`).

| # | Finding | Resolution |
|--:|---|---|
| 1 | Financisto pairing took the next *surviving* row, so a transfer whose second half was rejected consumed an unrelated transaction as its destination | The join sees every row in file order, rejected ones included. A transfer owns the row after it: both succeed or both are refused, also when the first half is the rejected one, when both name the same account, or when there is no row after it. *Refined in 3b: the row after it is taken as its other half only when the file's evidence fits.* |
| 2 | An account (or category) was created before the row was fully validated, so a rejected row left one behind | Rows are checked first without creating anything; accounts and categories are created only for rows that survive the join and the transfer checks |
| 3 | A blank date with a time column and a valid due date was rejected (the time was read as the date) | The time belongs to the date: a blank date is no date, and the due date alone imports. A date with a blank time is read without it |
| 4 | Dates were normalised silently: 31 April became 30 April, 24:00 became midnight | Every pattern is strict (`ResolverStyle.STRICT`, `u` for the year); a date that does not exist rejects the row. Leap days still import |
| 5 | Failed rows (and parse text and exception messages) reached the debug log | Only counts and the exception class are logged, in both CSV flows; a runtime test captures Timber during an import and a static test guards the view models |
| 6 | Rows that could not be saved (a transfer with no destination or to itself, `NaN` or infinite amounts) were counted as imported | Those rows are rejected before anything is created; the count is of transactions actually saved, and every failed row, whatever the reason, is in the result |
| 7 | The benchmark seed might not reach flavored benchmark variants | **Checked, no change needed:** `fossBenchmarkRelease` and `fossNonMinifiedRelease` compile and assemble, `benchmark:seed` is on exactly their classpaths and on none of release, play or debug, the seed provider is in the benchmark APK and absent from release. CI now compiles those variants so a future flavor change cannot break it silently |
| 8 | Docs promised in-place updates between all channels | Corrected: in-place updates depend on the signing certificate; official F-Droid builds carry F-Droid's key, Play's depends on its app-signing key. Backup, reinstall, import is the documented path (`STORE_DISTRIBUTION.md`, "Updating between channels") |
| 9 | The landscape step only checked that a setting was written, and the cleanup reset fixed defaults | The step asserts the display's real rotation: landscape on API 36+, portrait (the lock holds) below, and says which. The original rotation, auto-rotate, font scale, animation scale and any display override are saved first and restored on success, on a failed check and on a signal; an unset setting is deleted again. 8 tests drive the real script against a fake device; four mutations of the script are caught |

### 3b. Second review round on PR #87 (HeyDeer, Vorflux, CI)

| # | Finding | Resolution |
|--:|---|---|
| 1 | A transfer's receiving amount was not validated: `NaN` or `1e999` threw while saving, after earlier rows were saved (reproduced: `NumberFormatException` in `build`, so the screen showed no import although rows were written); zero and negative values were silently replaced by the sending amount | A supplied receiving amount must be a finite number above zero, otherwise the row is rejected before anything is created. **Not supplied** (no such column in the format, a short row, a blank cell) keeps the old fallback to the sending amount, as every format without the column needs |
| 2 | Financisto pairing consumed the next row even when the transfer's counterpart was missing from the file entirely | The next row is the counterpart only when the file says so: **opposite signs, two different accounts and the same moment** (when both rows could be read). The same sign, or another moment, means the counterpart is missing: the transfer is refused alone and the next row stays what it is. If an amount or account could not be read, or both rows name one account, both are refused and listed. The direction follows the sign, not the row order |
| 3 | Account names were not normalised: `Cash ` and `Cash` passed the self-transfer check, then persistence trimmed one of them | Names are trimmed once, where they are read, with the rule persistence uses (`NotBlankTrimmedString`); the comparison, the lookup of an existing account or category, and the stored name now agree, so no second account is created for a name with spaces around it |
| 4 | The store-switching docs said a backup "restores everything" | They now say what a backup leaves out (images beyond 512 or 64 MiB, scheduled-backup settings and their folder grant, the app lock timeout and the other security settings, the launcher icon, widgets, recent searches, one-time flags), tell the user to read the confirmation and to keep the file before uninstalling, and list what is restored |
| 5 | ShellCheck SC2034 in `smoke_test_apk.sh` (an unused loop variable) | A counter loop. `shellcheck scripts/ci/*.sh` is clean (0.10.0, the CI command) |
| 6 | Guard comments and the icon guard: `keep.xml` named a guard that does not read `icon-ids.txt`; the gate repeated the families of `keep.xml` in a second list; a family outside the scanned directory was not covered; signing was skipped when a password was set without a keystore | The gate reads the families from `keep.xml` (one list); a test fails when `ItemIcon.kt` or the picker resolves a family that is not kept, and when a kept icon lives outside the scanned directory; the comment names the real guards. Signing: password set but no keystore stops the build with a clear message (it does not fall back to unsigned, which would hide a mistake); the unsigned case warns once on `assemble`/`bundle` of a release. The benchmark seed comment stays: it was checked last round and is checked again by CI |

One slip of mine in this round is worth recording, because it is the failure this PR exists to prevent: a comment I added to
`keep.xml` contained two hyphens in a row, which XML forbids. The shrinker ignores a malformed `keep.xml` without any message,
the build still succeeded, and the release APK had 20 of 543 icons again; only the APK check on the artifact (not the build's
exit code) showed it. The gate now parses `keep.xml` and fails on malformed XML (tested on the real file), and the APK was
rebuilt and re-checked: 543 of 543 in both flavors.

CI found two other things on the previous push: the `Detekt & Android lint` job failed with **HTTP 429 from Maven Central** while
resolving Kotlin's own plugin BOM, before compiling anything (infrastructure, retried; detekt is clean locally on the same code),
and `CI scripts tests` failed on the ShellCheck step above, the only failure in that job (its 107 tests passed). The emulator jobs
(smoke test on API 34 and 36, foss and play; integration tests) passed.

### 3c. A malformed transfer must not take the first row of the pair after it

A transfer whose amount or account cannot be read advanced the join by two rows unconditionally, on the guess that the next row
was its other half. When that next row was really the first row of a valid pair, it was refused with the orphan and its second
row was left alone, to be booked as a **false income** (reproduced on a real database: refused rows `[2, 3]` instead of `[2]`).

The rule now looks one row further. The row after a transfer that cannot be booked is kept out of the refusal only when it is
itself a transfer that forms a **clean, fully verified pair** (opposite signs, two accounts, the same moment) with the row after
it: it has its counterpart already, so it cannot also be the orphan's. This also covers a rejected row whose fit with the next one
is only a guess (its moment is unknown), since the verified pair is the stronger evidence. In every other case the old, safe
behaviour stays: the orphan and the row after it are both refused and listed, so nothing is booked as an income or expense on a
guess. Valid cross-currency pairs (two different amounts) and pairs listed with the positive row first keep their direction.

Tests: `JoinTransferLegsTest` has 24 tests, 12 of them new in this round (5 of the new ones fail on the previous logic, the others
pin what must not change). The database tests are in two classes on a shared `CsvImportFixture`, and **both must be run**:
`CsvImportFinancistoTest` (17 tests) holds the Financisto ones, including the five new regressions, and `CsvImportIntegrityTest`
(15 tests) holds the generic-format ones; the 27 that existed before this round plus the five make 32. Four of the five new
regressions fail on the previous logic; the fifth (an orphan followed by an unrelated row) pins behaviour that must not change. Two
of the five compare a before and after snapshot of accounts, categories and transactions, and three assert the stored rows. Signed
local builds are documented with `--no-configuration-cache`, like CI, and the README no longer says the flavors share a signing key.

Known limits of the pairing: Financisto's second row is recognised by the evidence above, and the evidence cannot separate a real
counterpart from an unrelated row that *happens* to be of the opposite sign, on another account, at exactly the same moment (for
instance an income of 15 at the second a transfer of 100 was made). Such a row is paired. And an orphan that is followed by a
row which is not typed as a transfer is refused together with it, even if that row was an unrelated transaction: the file cannot
say which, and booking it alone could be a false income. Both are listed as failed rows, so the user sees them. No real Financisto export exists in the
repository to check any of this against; the amounts are not compared because a transfer between two currencies has two amounts.

## 4. Optimization and clean-up (measured)

Release APK, same machine and toolchain, throwaway key. `main` is `2d28b679d`.

| | `main` | this PR |
|---|---|---|
| APK (foss) | 12,850,419 B | 12,902,348 B (+51,929, +0.4%) |
| AAB (play) | 15,221,833 B | 15,354,313 B |
| saved-icon drawables in the APK | 20 of 543 | 543 of 543 (+420 KB, the price of fix 1) |

What was changed to pay for the icons, and what was looked at and left:

- **Done.** Five bitmaps (three onboarding illustrations, the widget preview, the Fortune City logo) re-encoded as
  lossless WebP: 1,212,381 to 616,380 bytes of source, **354 KB less in the APK**. Alpha and the pixels composited over
  three backgrounds are identical to the PNGs, and every other Paparazzi golden is unchanged. Resource names are unchanged.
- **Done, repository only (not in any APK; the shrinker already removed them).** 17 unreferenced font files, the
  byte-identical second copy of all 28 fonts in `temp/old-design`, five unreferenced images, ten Kotlin files that nothing
  references (each checked for a whole-word reference to every declaration over the whole tree) and the debug helper
  `TransactionReminderLogic.testNow()`.
- **Done, dependencies.** Removed `review-ktx`, `play-services-tasks`, `kotlinx-coroutines-play-services` (never imported),
  `material3-window-size-class` (never used), and `keval`, `recyclerview` and `opencsv` from `:app` (the modules that
  import them declare them). `dependenciesInfo` no longer puts an encrypted block in the APK.
- **Left.** Fonts as variable files or subsetted (11 static TTFs, 1.5 MB): subsetting would break scripts the translations
  use and no tool here measures a variable font. About 70 unused strings (counted by a survey, not re-verified): removing them would delete translations, which
  this PR preserves, and the shrinker already drops them. `classes.dex` (7.4 MB) and `resources.arsc` (2.2 MB): no
  measured bottleneck; the R8 rules are unchanged (the leftover Retrofit rules are inert).
- **Runtime performance: not measured.** There is no device here, so no macrobenchmark or microbenchmark was run and no
  runtime change was made; the PR-04 to PR-12 numbers in [PERFORMANCE.md](PERFORMANCE.md) stand. The query-plan and
  large-wallet JVM tests pass.

## 5. Accessibility (practical level)

State after this PR, from code and tests (no TalkBack run):

| Area | State |
|---|---|
| Contrast | AA tested for secondary text, tabs, account card ink and, new, status colours as small text on every preset. Not covered: large decorative uses of the raw colours (fills, bars, 3:1 graphics) |
| Touch targets | Fern components and the shared icon buttons are 48 dp (tested). Compose widens the hit area of smaller pointer targets to 48 dp (the existing test relies on it); small swatches (36 to 44 dp) are therefore tappable but close together |
| Large fonts | Component-level tests at 150% and 200%; no whole-screen 200% goldens (Home, editor, Settings) |
| Reduced motion | `ANIMATOR_DURATION_SCALE == 0` is honoured by every count-up, pulse, wave, chart and transition that Compose would not already skip; no infinite animation exists. The flag is read in `onResume` |
| TalkBack | Roles, labels, headings, state and live regions on the secondary screens (PR-10), charts and filters (PR-12). The editor still leans on legacy components with thin semantics |
| Tablet and landscape | Content is capped at 600 dp and centred; from 600 dp the portrait lock stops applying (target SDK 36); `WideWindowTest`; the smoke test rotates a tablet-sized window and asserts the display really reached landscape on API 36 and up (below that the portrait lock holds, which it asserts too, and it says landscape was not exercised) |
| **TST-05 automated checks** | **Not done.** The Compose accessibility checks were tried on the JVM and are inert under Robolectric (a 16 dp unlabeled clickable passes), so they were not added as a false assurance; they need the emulator job |

Manual TalkBack script for the release checklist (a physical device): add a transaction; pay a credit card; read the Home
balance; change month; open Net worth and cash flow and move through a chart; turn the app lock on and unlock.

Goldens: the two Balance (Light) images differ only in text colour (the "Assets" figure and the "after planned payments"
line, bright mint and orange become the same hues, darker); layout and charts are identical.

Deferred by decision: comprehensive localization, right-to-left, translation coverage thresholds (`DSN-09`). Existing
translations are untouched, including the strings of the deleted rate-us card. Note for whoever reopens it:
`supportsRtl="false"` with the Arabic locale shipped means Arabic renders left-to-right.

## 6. Security, privacy, financial integrity audits

Read-only review of the current tree (**read**); the table lists what was found, not generic advice.

| Area | Result |
|---|---|
| Manifest | `allowBackup=false`, data-extraction rules exclude cloud backup and device transfer, no cleartext, no network-security config, `INTERNET` and `ACCESS_NETWORK_STATE` removed; every exported component is in `apk-policy.json` and CI enforces it. `RECEIVE_BOOT_COMPLETED` has no receiver of its own (WorkManager's), harmless. Default `taskAffinity` on `RootActivity` (`F15`) stays open: changing the affinity of an exported `singleTask` activity cannot be checked without a device |
| Privacy | no logging tree in release; reminders private on the lock screen and redacted while the app is locked; widget not offered on the lock screen; clipboard only for the support UPI id; no analytics SDK. The privacy page was corrected (it described a Play review dialog that no longer exists) |
| Money | balances and totals use the single `Ledger` with `BigDecimal`; conversion returns "no rate", never 0 or 1:1; division-by-zero guarded in budgets, insights, credit-card utilisation. Fixed here: the legacy CSV importer (section 3) |
| Backup and restore | read, decrypted and validated before any write; pre-restore snapshot, one Room transaction, rollback of images, Undo; size and entry limits; no path is derived from an archive entry name (the zip-slip class); a process-wide mutex serialises import, Undo, CSV import and the wipe; `OutOfMemoryError` maps to "too large"; encrypted files bounded. The PR-11 tests cover these |
| Migrations | chain 105 to 134 with no gap, 34 exported schemas, no destructive fallback, 133 to 134 additive; migration tests exist (androidTest 106 to 134 on an empty database, 125 to 134 with data, per-step tests) and JVM schema tests for 130 to 134. **Not run here** (emulator). The 105 to 106 step is in no test (the test starts at 106) |
| Concurrency and reliability | no `GlobalScope` or `runBlocking`; workers have unique names and bounded retries; multi-step money writes use one Room transaction; reminders and auto-backup survive reboot through WorkManager; the wipe is resumable |

Accepted or deferred, with the reason (none loses data, crashes the app or leaks private data):

| Item | Why it stays |
|---|---|
| Money stored as `Double` in Room (and `SUM` in SQL) | a schema change; all arithmetic on read is `BigDecimal` and rounded `HALF_EVEN`; `FIN-07` long term |
| `TransactionsViewModel` and onboarding still use the legacy `WalletAccountLogic` for upcoming and overdue totals | not compared with `Ledger` (PR-10 deferral); a risk to verify, not a proven defect |
| Pay-credit-card suggestion rounds to 2 decimals for every currency | a suggestion the user can edit (`sourceAmountEdited`); low |
| `applySharedPrefs` in restore is outside the `try` that guards the DataStore preferences | it would throw only if `SharedPreferences.apply` did; low |
| Share of an exported CSV or backup passes the picker's URI in `EXTRA_STREAM` without an explicit grant | Android grants read access for an `ACTION_SEND` stream itself; not changed without a device to try it; **not verified** |
| Daily reminder keeps its absolute time after a time-zone or DST change | once-a-day nudge; schedule is KEEP |
| Account images are not cleaned up after an import | leak of private files until "Delete all data", not loss |
| A restore merges into the wallet rather than replacing it | documented behaviour; say so in the release notes |
| Gradle dependency verification, locking | decided in `docs/SECURITY.md` (`SUP-01`) |
| `RECEIVE_BOOT_COMPLETED`, `taskAffinity` | see Manifest above |

## 7. PR-10 and PR-12 carry-over

Reviewed against "does it block a release": none does.

| Item | Decision |
|---|---|
| Move Reports, Budgets, Planned payments, Loans, pie chart, Categories onto the ledger; delete `ExchangeRatesLogic`, `Legacy*` value functions, `WalletAccountLogic` | **Deferred.** Each has filters, planned items or stored conversions the ledger does not model; a move changes numbers and needs its own decision and tests. The Reports-equals-ledger property test and the Room test stay in force |
| The 14 remaining `isLegacy` screens | **Deferred**, one flip per change, no user-visible effect |
| CSV preset consolidation, removing `CSVImporter` | **Deferred.** No real export file of any supported app exists in the repository, so nothing can prove a replacement. The importer now fails visibly instead of inventing dates (section 3) |
| Merged add-transaction widget receiver | **Deferred.** It would orphan placed widgets and cannot be tested without a device |
| Cloud-sync leftovers (the "delete cloud data" dialog, `isSynced` writes) | **Dialog removed since** (the Settings reorganisation: its event, handler and `LogoutLogic.cloudLogout()`, which only navigated home, had no caller). `isSynced` writes are **deferred, checked**: the column stays because removing it is a migration |
| Fake DAOs to a test-fixtures source set | **Deferred** (test hygiene, touches six modules) |
| Visual restyling of secondary screens, fixed 30 sp balance sizes in Categories, Loans and Pie chart | **Deferred** (product decision; they would be tested at 200% font on a device) |
| Disclaimer legal clauses and the Import strings in other languages | **Deferred** (owner-reviewed text; translations preserved, English fallback) |
| PR-10.1 #10 (colour conflict resolution) and #14 (`AmountFormat` cache) | **Deferred** as recorded there; no measurement shows a cost |
| PR-12: Home list selection, budget rollover, stored running balance | **Not built**, not required |
| Both: device runs of anything | **Not verified** (section 9) |

## 8. Documentation and metadata updated

`README.md`, `CONTRIBUTING.md`, `PRIVACY.md`, `CHANGELOG.md`, `docs/STORE_DISTRIBUTION.md`, `docs/RELEASE.md`, `docs/CI_CD.md`,
`docs/CI-Troubleshooting.md`, `docs/SECURITY.md`, `docs/PERFORMANCE.md`, `fdroid/README.md`, `fdroid/dev.fern.wallet.yml`
(draft), `fastlane/Fastfile`, and the master plan (status, `SUP-02`, `PERF-08`, `TST-05`, `TST-07`, PR-13, section 23.3).
There is no `AGENTS.md` in the repository; `CONTRIBUTING.md`, `docs/Guidelines.md` and the master plan were followed.

## 9. What was not verified, and what to do before publishing

Replaced by the owner run-sheet below, which is the current list. CI covers the emulator jobs (migrations, backup,
accessibility checks, the release smoke test on API 34 and 36, foss and play). Nothing has run on a physical device.

| # | Before the first tag | Owner | Needs |
|---|---|---|---|
| 1 | Device matrix, API 28, 31, 34 and 36, phone and tablet: install `main`'s APK, load a reference wallet, upgrade, check balances, planned payments, card statements and category and account icons; restore a backup both ways, and check the previous build refuses a new backup cleanly. | Repository owner | Devices |
| 2 | Macrobenchmarks (`benchmark/macro`) on a low-end device (about 2 GB RAM, Android 12) and a current phone, with and without battery saver: the three glass tiers against the budgets in plan section 11.1. Also run the search microbenchmarks (`InsightsAndSearchBenchmarks` in `benchmark/micro`). | Repository owner | Devices |
| 3 | TalkBack and 200% font scale over the redesigned screens; keyboard and D-pad on the lens controls. | Repository owner | Device |
| 4 | Lock, notification and privacy checklists; widgets on a real launcher (the compact widget's three buttons are spoken); the launcher shows exactly one icon and the picker switches between all four; share a backup to another app. | Repository owner | Device |
| 5 | A real folder provider (Drive, Nextcloud, SD card) for automatic backups; the Keystore-wrapped password on hardware. | Repository owner | Device, account |
| 6 | Keyboard and predictive back with `FernSheet` on API 28 and 29; the long-press card menu placement. | Repository owner | Device |
| 7 | Choose the first version number and tag (`prepare_release.yml`); release notes from `CHANGELOG.md`. | Repository owner | Decision |
| 8 | Play Console: app signing certificate SHA-256 equals `RELEASE_CERT_SHA256`; data-safety form (network only for the user-started logo import); internal testing track first. | Repository owner | Play account |
| 9 | `fdroid lint`, `fdroid build` and the F-Droid scanner after the first tag. | Repository owner | The tag |

Rollback of this PR: revert the commits. The keep rule, the importer and the contrast helper are independent. The flavors
are one commit: revert it and the CI paths return to `app/build/outputs/apk/release/`.
