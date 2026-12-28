# Performance

> **Status note.** The one-time logo import ([PRIVACY.md](../PRIVACY.md)) added the `INTERNET` permission. Statements below that say "no `INTERNET`" describe the build they were measured on; the current policy is `.github/apk-policy.json`.

How Fern Wallet's performance is measured, what was measured so far, and what was not. Written for
master plan PR-04 (`PERF-07`, `PERF-01`, `MOT-07`, `PERF-08` size reporting, `PERF-06` stability
configuration). Rule for this file: a number appears only if it was measured, with the conditions
it was measured under. Everything else is listed under [Not measured](#not-measured).

## What PR-04 added

| Piece | Where | Ships in release? |
|---|---|---|
| Reference data set generator | `benchmark/seed` (`BenchmarkSeed`) | No |
| Macrobenchmarks and the baseline profile generator | `benchmark/macro` | No (test APK) |
| Microbenchmarks of DAO and ledger hot paths | `benchmark/micro` | No (test APK) |
| Seed entry point (`BenchmarkSeedProvider`) | `app/src/benchmark` | **No**: only `benchmarkRelease` and `nonMinifiedRelease` |
| Frame jank logging (`JankLogging`, JankStats) | `app/src/debug` | **No**: debug builds only |
| Trace sections `FernHomeReload`, `FernSearch`, `FernSaveTransaction` | `traceAsync` in `shared/base` | Yes, free when no trace is recording; nothing is recorded or sent |
| `ReportDrawnWhen` on Home's first load | `HomeTab` | Yes, a platform call that marks "Home is drawn" (also for an empty wallet) |
| Startup provider restored, WorkManager's initializer removed | `AndroidManifest.xml` | Yes |
| Splash screen (`core-splashscreen`) | `RootActivity`, `Theme.Fern.Starting` | Yes |
| Compose stability configuration | `compose_compiler_config.conf` | Build time only |
| APK size report, startup check, manual profile workflow | `scripts/ci`, `.github/workflows` | CI only |

### How the benchmark builds stay out of production

- The Baseline Profile plugin adds two copies of `release`: `benchmarkRelease` and `nonMinifiedRelease`.
  `app/build.gradle.kts` gives both the application ID suffix `.benchmark` (their data never mixes
  with a real wallet and they can't update a real install), the public debug key (nobody can publish
  them as a release), and the seed provider with `:benchmark:seed`. No other variant has either.
- `release.yml` builds `:app:assembleRelease :app:bundleRelease` only, and both release checks run
  `scripts/ci/check_apk_policy.py`, which fails on an exported component that is not allowlisted (the
  seed provider is exported) and on a package other than `dev.fern.wallet`.
- The seed provider is exported so that `content call` can reach it, but it answers only the shell
  (and root) and the app itself, checked by UID, which an app can't fake. The macrobenchmarks call
  it through UiAutomation's shell. It only fills a wallet that has no accounts, and it writes the
  seeding day, exchange rates and onboarding flags before the accounts, so a failed attempt can be
  retried.
- The data set is invented (`Benchmark Account 01`, generic titles, round exchange rates). No real
  financial data is used or needed.
- Checked on the release APK built for this PR: no class from `com.fernwallet.benchmark`,
  `BenchmarkSeed`, `JankLogging` or `androidx.metrics.performance` in any `classes*.dex`.

## Compatibility check

Verified by building, on the toolchain the project uses (AGP 9.5.0, Gradle 9.9.3, Kotlin 2.4.21 with
AGP's built-in Kotlin, JDK 21):

| Component | Version | Result |
|---|---|---|
| `androidx.baselineprofile` Gradle plugin | 1.5.0 | Applied to `:app` (consumer) and `:benchmark:macro` (producer). `:app:assembleBenchmarkRelease`, `:app:assembleNonMinifiedRelease` and `:benchmark:macro:assembleBenchmarkRelease` build; `:app:generateBaselineProfile --dry-run` resolves. 1.5.0 is the first release that doesn't need `android.newDsl=false` on AGP 9 (benchmark release notes, 1.5.0-alpha01). |
| `androidx.benchmark` plugin and `benchmark-junit4` | 1.5.0 | `:benchmark:micro:assembleAndroidTest` builds. |
| `benchmark-macro-junit4` (UiAutomator 2.4) | 1.5.0 | Compiles and packages. |
| `androidx.profileinstaller` | 1.4.1 | Explicit dependency (it was only transitive). |
| `androidx.core:core-splashscreen` | 1.2.0 | Builds; theme resolves in the release APK. |
| `androidx.metrics:metrics-performance` (JankStats) | 1.0.0 | `debugImplementation` only. |

What a build cannot show: that the plugin's generate and collect tasks run correctly on a device with
AGP 9.5. That is the first thing to check when the manual workflow runs (see
[Limitations](#limitations)).

The Gradle plugins are on the `buildSrc` classpath next to AGP (not in the `plugins {}` block of a
module) because the project has no plugin repository for AndroidX plugins and they must share AGP's
class loader.

## Reference data set

`BenchmarkSeed.generate(today)`: 20,000 settled transactions spread over the five years before
`today` (expenses 80 %, incomes 12 %, transfers 8 %), 10 accounts, 30 categories, three currencies
(USD base, EUR and INR accounts, fixed made-up rates), 20 planned payment rules (monthly and weekly)
with three upcoming occurrences each (60 more rows), wallet name "Benchmark". Seeded random numbers
and ids derived from names: the same `today` gives the same wallet on every run, and
`BenchmarkSeedTest` pins counts, ranges, references and the strings the journeys look for.

- Macrobenchmarks seed the installed benchmark build through `BenchmarkSeedProvider` (it imports the
  wallet with the app's own backup import, marks onboarding and the disclaimer done, and refuses to
  touch a wallet that already has accounts) with `today` = the device's current UTC date. Benchmarks seed in
  their setup block, after the compilation reset (which reinstalls the app, and so empties it, on
  unrooted devices below Android 14). The profile generator seeds before `collect`, so the import
  isn't recorded; it therefore needs Android 14 or newer, or a rooted device. The dates are relative to the seeding day, so
  `Journeys.seed()` fails with a message if the wallet was seeded on an earlier day: uninstall the
  benchmark app (`adb uninstall dev.fern.wallet.benchmark`) to start from the reference wallet.
  A benchmark build from before the application ID changed blocks the new one (both declare the same seed
  provider): remove it with `adb uninstall com.fernwallet.app.benchmark`.
  The save journey adds a few rows per run, so uninstall between campaigns you want to compare.
- Microbenchmarks use a fixed date (2026-12-31, the last day of the month queried), so their data is
  identical on every day.

## Running the benchmarks

Device requirements:

- A physical device. Emulators run (`androidx.benchmark.suppressErrors=EMULATOR`) but their timings
  are not comparable and CI does not use them for numbers.
- Android 10 (API 29) or newer for the trace-section metrics (on Android 9 the journeys run with
  frame and startup timing only); Android 14 or newer, or a rooted device, to generate a baseline
  profile.
- Reference devices from the master plan: one low-end phone (about 2019 to 2020, 3 to 4 GB RAM,
  Android 10 or 11) and one current mid-range phone at 120 Hz.
- Screen on and unlocked, charging, battery saver off, no other app running, same device and same
  Android build for every run you compare. Lock clocks when the device allows it
  (`./gradlew :benchmark:micro:lockClocks`, rooted devices).

```
# Macrobenchmarks: startup (with and without the profile), Home scroll, open account, search, save
./gradlew :benchmark:macro:connectedBenchmarkReleaseAndroidTest

# Microbenchmarks: DAO queries, the balance fold and the ledger pass on the 20,000-transaction wallet
./gradlew :benchmark:micro:connectedReleaseAndroidTest

# The seed data set itself (JVM, runs in the normal unit test job)
./gradlew :benchmark:seed:testDebugUnitTest
```

Results are written as `*-benchmarkData.json` plus Perfetto traces under
`benchmark/*/build/outputs/connected_android_test_additional_output/`.

Journeys and metrics:

| Test | Metric | Notes |
|---|---|---|
| `StartupBenchmark.coldWithoutProfile` / `coldWithProfile` / `coldAsInstalled` | `timeToInitialDisplayMs`, `timeToFullDisplayMs`, `FernHomeReload` | Full display is `ReportDrawnWhen` once Home's first reload has finished. 10 iterations. |
| `JourneyBenchmarks.scrollHome` | frame duration and overrun | 3 flings down, 3 up |
| `JourneyBenchmarks.openAccount` | frame timing | Accounts tab, account card, back (container transform) |
| `JourneyBenchmarks.search` | frame timing, `FernSearch` | opens the hub, types "Coffee" |
| `JourneyBenchmarks.saveTransaction` | frame timing, `FernSaveTransaction` | through the ADD_TRANSACTION intent, keypad "12", Skip, Add |
| `LedgerAndDaoBenchmarks` | ns per operation | a full month, one account's transactions and the transfers into it (all time), title search, count, save one row, `foldTransactions` for that account and for the whole wallet. The suspend calls go through `runBlocking`: compare a benchmark only with itself. |

Budgets to compare against are in the master plan, section 11.1. They are starting points, not
claims about the current app.

To measure whether the startup provider fix matters on a sideload, compare two builds on the same
device: this branch, and this branch with the old provider block in `app/src/main/AndroidManifest.xml`
(replace the `<provider android:name="androidx.startup.InitializationProvider" ...>` element, with
its `<meta-data>`, by the one from `2908614f4`: the same element with
`tools:node="remove"` and no children). `CompilationMode.Partial` installs the
profile through the profile installer's broadcast, which works in both, so use
`CompilationMode.Ignore` for that comparison (install, start once, wait for idle dexopt, then start
cold) and check the result with `adb shell dumpsys package dexopt`: the package should report
`status=speed-profile`.

## Baseline profile

`app/src/main/baseline-prof.txt` is still the **handwritten** profile. It is replaced only after a
generated one has been produced, validated and measured:

1. Run the manual workflow **Baseline profile** (Actions, "Run workflow"). It builds the
   `nonMinifiedRelease` variant, drives the journeys on an API 34 emulator, refuses a profile with
   fewer than 500 rules or without rules for `RootActivity`, Home, Accounts, account transactions,
   Search and the editor, requires a `startup-prof.txt` that has `RootActivity` and no Search rules,
   and uploads both files as the `baseline-prof` artifact. (Or, on a device with Android 14 or newer,
   or a rooted one: `./gradlew :app:generateBaselineProfile`.) As AndroidX recommends there are two
   collections (`BaselineProfileGenerator`): `startup` records launch only and also feeds the
   startup profile; `journeys` records scroll, account, search and save and goes only into the
   baseline profile.
2. Commit both files in `app/src/main/generated/baselineProfiles/` (`baseline-prof.txt` and
   `startup-prof.txt`).
3. Build the release APK, run `StartupBenchmark` before and after on a device, and record both in
   the table below.
4. Only if it is not worse: delete `app/src/main/baseline-prof.txt` in the same pull request.

**State after PR-2 (run on CI, nothing adopted).** The workflow was dispatched on an emulator for the first time. It
failed at the start because the baseline profile plugin 1.5.0 passed no instrumentation arguments with AGP 9.5 (every test
ran, and failed for want of `targetAppId`); the module now sets them itself when the workflow passes
`-Pfern.benchmark.emulator=true`. The startup collection and the first part of the journeys then ran (launch,
the list scroll, which needed the list looked up again after Home redrew). It still stops in `openAccount`, which
does not find the "Accounts" tab of the redesigned floating bar by its content description, even after scrolling up
to bring the bar back; that selector needs a look on a device or a UI dump. So **no profile was adopted**: the
handwritten `baseline-prof.txt` stays, and it has no entry for the floating bar, the sheet or the dialogs.
The journeys for those surfaces were not added, because they could not be tried.

The workflow never runs on pull requests or pushes. Emulator profiles are good enough to cover the
code paths; they say nothing about timing. The wallet is seeded before each collection, so the import
isn't recorded; that is why generation needs Android 14 or newer or a rooted device (below that the
collection reinstalls the app and empties it). The profile filter also excludes the benchmark
packages. None of this has run yet: the workflow is untested until someone dispatches it.

## Results

### Measured here

Same machine, same toolchain (JDK 21.0.13, AGP 9.5.0, Gradle 9.9.3), clean build of `:app:assembleRelease`
with a throwaway signing key, minified and resource-shrunk exactly as CI does. Before is `main` at
`2908614f4` (PR-03 merged), after is this branch.

| | Before | After | Change |
|---|---|---|---|
| Release APK, file size | 11,826,338 B | 11,892,768 B | +66,430 B (+0.56 %) |
| Code (`classes*.dex`), compressed | 6,717.6 KiB | 6,750.1 KiB | +32.5 KiB |
| Resource table, compressed | 1,885.4 KiB | 1,917.5 KiB | +32.1 KiB |
| Resources (`res/`), compressed | 2,496.3 KiB | 2,496.7 KiB | +0.4 KiB |
| `assets/dexopt/baseline.prof` | 15,010 B | 15,098 B | +88 B |
| Merged release manifest: `androidx.startup.InitializationProvider` | absent | present | `ProfileInstallerInitializer`, `EmojiCompatInitializer`, `ProcessLifecycleInitializer`, OkHttp `PlatformInitializer`; no `WorkManagerInitializer` |
| `check_apk_policy.py` on the APK | n/a (no startup rule) | passes | the same check **fails** on the "before" APK: "InitializationProvider is missing" |
| Unstable classes in Compose compiler reports (27 modules) | 175 | 114 | -61 |
| Stable classes | 519 | 563 | +44 |
| Unstable fields of type `UUID`, `Instant`, `LocalDate`, `LocalTime`, `LocalDateTime` | 154 | 0 | |
| Composables in the CI stability baseline (`fern-compose-stability-baseline.txt`) | 129 | 63 | -66, none added |
| JVM unit tests (all modules, `testDebugUnitTest`) | | 860 passed, 0 failed | counted with 7 seed tests; the 8th (Journeys consistency) passed on its own |

The increase comes with the new runtime pieces (`core-splashscreen`, the explicit `profileinstaller`,
the restored startup provider and its initializers, the splash theme). Bytes were not attributed per
library. No font, asset or existing dependency was removed or changed for size (`PERF-08` here is
reporting only).

Compose stability: with strong skipping on (the default for this Kotlin version) a composable with an
unstable parameter is still skippable but compares that parameter by identity. The number of
skippable composables did not change (246 non-skippable in both). What changed is that equal values
in different instances now compare equal. The effect on frame time was not measured.

### Not measured

No Android device or emulator was available in the environment this was built in (no hardware
virtualisation, no attached device). So, honestly:

- No benchmark has been run. There are no startup, scroll, account-open, search, save or
  microbenchmark numbers, before or after. The speed-up from restoring the startup provider, from the
  splash screen and from the stability configuration is **unmeasured**.
- No baseline profile has been generated, so the handwritten one stays and the PR does not claim a
  better profile.
- The macrobenchmark journeys were written against the code and its strings, not run. Their
  selectors (text, content descriptions, "scrollable") may need a fix on the first run; each failure
  names the element it could not find.
- The splash screen was not seen on a device or emulator.
- Nothing in the repository asserts that Home's `isLoaded` (the input of `timeToFullDisplayMs`) is
  set after a reload, including an empty wallet: `HomeViewModel` has too many dependencies for a
  unit test without a larger refactor, and the benchmark is not run in CI. The first startup
  benchmark run on a device shows it (`timeToFullDisplayMs` present).
- `HiltWorker` injection after the manifest change was checked in the merged manifest (no
  `WorkManagerInitializer`, `FernAndroidApp` is the `Configuration.Provider`) but not by running a
  worker. The release smoke test and the emulator test jobs in CI exercise the app start; run a
  reminder worker on a device before releasing.

When the numbers exist, put them here, in the same table shape, with the device, Android build,
commit, iteration count and the median plus spread.

| Metric | Device | Before | After |
|---|---|---|---|
| Cold start, time to initial display (median of 10) | | | |
| Cold start, time to full display (median of 10) | | | |
| Home scroll, 99th percentile frame time | | | |
| Open account, frames over budget | | | |
| `FernSaveTransaction` (median) | | | |
| `FernSearch` (median) | | | |

## Startup and splash

- **Startup provider (`PERF-01`).** The manifest used to remove the whole `InitializationProvider`
  to stop WorkManager's default initializer, which also stopped `ProfileInstallerInitializer` (the
  thing that installs the baseline profile on installs that don't come from Play) and every other
  AndroidX initializer. Now only `androidx.work.WorkManagerInitializer` is removed from the merged
  provider, so `FernAndroidApp` stays the `Configuration.Provider` that gives workers their Hilt
  factory. `scripts/ci/check_apk_policy.py` fails a release APK without the provider, without
  `ProfileInstallerInitializer`, or with `WorkManagerInitializer` or the debug-only `JankLogging`.
  Side effect: the provider now also starts `EmojiCompatInitializer` (background thread, after
  start; it uses the device's emoji font provider and the app makes no request),
  `ProcessLifecycleInitializer` and OkHttp's `PlatformInitializer`.
- **Splash (`MOT-07`).** `RootActivity` starts with `Theme.Fern.Starting`
  (`Theme.SplashScreen`, window background colour as before, the Fern icon) and calls
  `installSplashScreen()` before `super.onCreate`. The splash stays until a composition that has
  something to show: the lock screen (`appLocked == true`), or, once the app is known to be unlocked,
  the wipe screen or a first navigation entry. `RootViewModel.start` publishes the lock state only
  after finishing an interrupted wipe and loading the theme, so no wallet content is composed before.
  The condition is released from a `SideEffect`, so the splash is removed in the frame that already
  holds the content.
  A 3-second cap releases it if start never completes; the window then shows the blank background it
  showed before this change.
  Limit: the splash background follows the *system* dark mode (resources `values` and
  `values-night`). If the app's own theme differs from the system's, the splash can still be the
  other shade for a moment; the content itself is never shown in the wrong theme.

## Trace sections

`traceAsync("FernHomeReload" | "FernSearch" | "FernSaveTransaction") { ... }` wraps Home's reload,
the search and the transaction save. They are async sections (these spans suspend and resume on
other threads), recorded on Android 10 and newer, and cost nothing when no trace is running. Open a
Perfetto trace or use `TraceSectionMetric` to read them. Nothing is logged or sent.

## APK size reporting

CI's "Release build & APK policy" job runs `scripts/ci/apk_size_report.py` on the release APK and
writes the total, the size by kind of content (code, resource table, resources, assets, native
libraries, profile) and the ten largest files to the job summary. It never fails the build.

To compare with another build: `python3 scripts/ci/apk_size_report.py new.apk --compare old.apk`
(for example the APK of the latest `main` run, which CI uploads as `release-apk-ci-signed`).

## PR-05: indexes, search and APK size

### Measured here (JVM, not a device)

Conditions: the PR-04 reference wallet (`BenchmarkSeed.generate(2026-12-31)`: 20,060 transaction rows),
loaded into an in-memory Room database under Robolectric 4.18.1 (its native SQLite), JDK 21, 8 cores. Each
query: median of 30 runs after 5 warm-up runs. "Without indexes" is the same database with the ten v133
indexes dropped, so both columns read identical data. A throwaway test produced these numbers and was not
committed (it needs `:benchmark:seed` on the ui-tests classpath); `LedgerAndDaoBenchmarks` measures the same
queries on a device.

| Query (DAO) | Without indexes | With indexes |
|---|---|---|
| One month, all accounts (`findAllBetween`, Home) | 6.6 ms / 5.1 ms (two runs) | 2.0 ms / 2.3 ms |
| One account, one month (`findAllByAccountAndBetween`) | 2.8 / 3.5 ms | 0.75 / 0.75 ms |
| One account, all time | 12.8 / 12.6 ms | 9.9 / 9.8 ms |
| Transfers into one account, all time (`findAllToAccountAndBetween`) | 3.0 / 2.9 ms | 1.2 / 1.2 ms |
| One category, one month (`findAllByCategoryAndBetween`) | 2.4 / 2.4 ms | 0.35 / 0.47 ms |
| Due in the next year (`findAllDueToBetween`) | 2.5 / 2.5 ms | 0.66 / 0.86 ms |
| Bulk insert of the 20,060 transactions (`saveMany`, 6 alternating runs) | median 100 ms | median 189 ms |

All-time account queries return about a tenth of the wallet, so they gain least; the cost there is reading
the rows.

**Write cost, and whether every index earns it.** A second throwaway run (same conditions; median of the
last 5 of 7 runs, fresh database each run) measured the bulk insert, a real backup import of the same wallet
(`BackupDataUseCase.importJson`: JSON parsing, id matching and the Room writes in one transaction) and the
lookups the three sparse indexes serve (20 queries each):

| Index set | `saveMany` 20,060 rows | Backup import | 20 × `findAllByRecurringRuleId` | 20 × `findAllByLoanId` |
|---|---|---|---|---|
| All 10 (this PR) | 174 ms | 224 ms | 14.6 ms | 9.6 ms |
| Without loanId, loanRecordId, recurringRuleId | 144 ms | 192 ms | 92.6 ms | 36.6 ms |
| Also without dueDate | 135 ms | 179 ms | 90.3 ms | 34.9 ms |
| None (schema 132) | 87 ms | 126 ms | 39.7 ms | 33.4 ms |

Decision: keep all ten. The import of a 20,000-transaction wallet costs about 100 ms more, once; each of the
three sparse indexes costs about 10 ms of it. Without them, the lookups that planned payments, loans and the
upcoming/overdue sections run per rule or per loan get 4 to 6 times slower, and with the other indexes present
SQLite then walks the `dateTime` index for the `ORDER BY` instead (slower than a table scan, as the
recurring-rule column shows). No index duplicates another: each composite starts with a different column,
and none can serve a plain date range.

Search, on the same data: the old path loaded every transaction (`findAll`, DAO time alone 155 ms and 137 ms
in the two runs, before mapping 20,060 rows to domain objects) on each keystroke. The new path runs one
`LIKE` query per pause in typing (12.7 ms and 16.1 ms for "coffee"; a substring `LIKE` can't use an index,
so it scans, as `QueryPlanRoomTest` records) and maps only the matching rows.

Release APK, same machine and toolchain, `:app:assembleRelease` with a throwaway key: `main` at `de8f11311`
11,892,768 B; this branch 11,528,441 B (-364,327 B, -3.1 %): Ktor, its OkHttp 5 engine, the remote data
source and the GitHub screens are gone; the Hilt worker factories, the missing-rate notice and backup rates
are added. Coil's OkHttp 4 stays (see Limitations).

### Not measured

No device run, as before: the device microbenchmarks and macrobenchmarks have still not been run, so there
is no on-device before/after for queries, Home, search or the widget. JVM SQLite timings show the relative
effect of an index, not phone timings.

## PR-06: ledger

### Measured here (JVM, not a device)

**The balance fold.** `foldTransactions` recursed with `transactions.drop(1)`, copying the rest of the list
on every step. A throwaway test (not committed) ran the deleted recursive fold, copied verbatim, against the
new loop on the same in-memory ledgers: 10 accounts, 3 currencies, 8 % transfers, `AccountValueFunctions::balance`.
JDK 21 (Corretto), 8 cores, median of 5 to 15 runs after 3 warm-up runs.

| Wallet size | Old fold, every account (what one balance needed) | New fold, every account | Ledger, one pass (`accountSums`) | Old fold, whole wallet | New fold, whole wallet |
|---|---|---|---|---|---|
| 2,000 | 5.6 ms | 1.0 ms | 0.8 ms | 12.5 ms | 0.6 ms |
| 5,000 | 8.2 ms | 0.8 ms | 0.8 ms | 58 ms | 0.6 ms |
| 20,000 | 102 ms | 2.0 ms | 2.1 ms | 864 ms | 1.7 ms |

The old cost grows with the square of each account's history (about 2,200 rows per account at 20,000); the
new one is linear. `LedgerAndDaoBenchmarks.foldOneAccount`, `foldWholeWallet` and the new `ledgerWholeWallet`
measure the same on a device.

**Queries per reload, counted from the code** (the reference wallet: 10 accounts, all in the balance, 3
currencies, no cards; "rows mapped" are transaction rows turned into domain objects):

| Surface | Before | After |
|---|---|---|
| Home (balance, month income and expense, missing-rate notice) | 62: 2 per account for the month (20), a rate per converted income and expense (12), 2 per account for all time plus the account list (21), a rate per converted balance (6), the notice's account list and rates (3) | 6, in one read transaction (an account without a currency of its own takes the settings row's currency, with no query of its own): settings, accounts, cards, all-time history, the month, rates; all read fresh (no repository memo), transactions mapped once, against those accounts (no per-row account lookup), summed off the main thread |
| Accounts | about 104: per account 2 all-time + 2 month (40) and a rate (6), the wallet balance twice (54), the notice (3), the account list; 3 more per card; all-time history mapped 3 times | 6, plus each card's statement overrides; history mapped once and shared with the card tiles |
| Balance widget | about 63 (Home's, plus the settings read), in the worker | 6, plus the worker's own settings read |

These counts are from reading the old and new code, not from a query log.

### Not measured

No device run. The read transaction takes the database's write lock while the reads run, so a save
waits for them; how long that is on a phone, and whether it matters, is not measured (it is a few
milliseconds of reads on the JVM, and deferred until a device run shows otherwise). The table above is JVM timing of the pure calculation and a count of queries, not a Home
reload on a phone.

## PR-08: Compose 1.13.1, Material 3 1.5.0

### Measured here (JVM and build, not a device)

Same machine and toolchain (JDK 21.0.13, AGP 9.5.0, Gradle 9.9.3), clean `:app:assembleRelease` and
`:app:bundleRelease` with a throwaway signing key, as CI does. Before is `main` at `8a581265c` (PR-07
merged), after is this branch.

| | Before | After | Change |
|---|---|---|---|
| Release APK | 11,588,041 B | 12,189,724 B | +601,683 B (+5.2 %) |
| Release AAB | 13,608,683 B | 14,508,682 B | +899,999 B (+6.6 %) |
| Code (`classes.dex`), compressed | 6,425.0 KiB | 6,968.3 KiB | +556,380 B |
| Resource table | 1,932.2 KiB | 1,958.7 KiB | +27,060 B |
| Baseline profile in the APK (ours merged with the libraries') | 15.9 KiB | 17.3 KiB | +1,343 B |
| Permissions in APK | 8 | 8 | identical, no `INTERNET`; `check_apk_policy.py` passes on APK and AAB, before and after |
| JVM tests (app modules, `testDebugUnitTest` and Paparazzi) | 971 | 974 | +3 (`BalanceWidgetRenderTest`); 0 failed both |
| Android lint | 0 errors, 914 warnings, 32 hints | 0 errors, 908 warnings, 38 hints | the new Compose lint errors were fixed in code |

The size growth is the new Compose, Material 3, foundation and Glance code that R8 keeps for the
components the app uses; it was not attributed per library, and nothing else changed for size.

### Same behaviour, checked

- Balance widget: `BalanceWidgetRenderTest` renders `WalletBalanceWidget` to `RemoteViews` through Glance's
  public `compose()` and reads the text views: balance, income and expense; only the "Balance hidden" notice
  when the setting or the app lock hides the amounts. It passes on Glance 1.1.0 (main) and 1.2.0 (this branch).
- Container transform: `SharedContainerTransitionTest` renders real frames and `NavigationTest` runs the
  back stack; both are unchanged and pass.
- Screenshots: four goldens differed and were reviewed pixel by pixel (see `PLAT-01`): one component
  default pinned to its old look, two goldens re-recorded for a Material 3 disabled-button token change.

### Not measured

No Android device or emulator was available, so the PR-04 macrobenchmarks and microbenchmarks were not run
and there are no before and after startup, scroll or frame numbers. To compare, build `main` and this branch
with `:app:assembleBenchmarkRelease` and run the commands in "Running the benchmarks" on the same device;
the expectation in `PLAT-01` ("not worse than before") is open until someone does. Also not checked on a device:
predictive back, its cancellation, the corner morph and reduced motion, and the widget on a launcher.

## PR-09: target SDK 36 and state restoration

Measured here (JVM and build, same toolchain as PR-08), release APK and AAB with a throwaway key, after PR-08 (`b3129fd`)
and with this branch:

| | Before | After | Change |
|---|---|---|---|
| Release APK | 12,189,724 B | 12,256,560 B | +66,836 B (+0.5 %) |
| Release AAB | 14,508,682 B | 14,594,232 B | +85,550 B (+0.5 %) |
| `targetSdkVersion` / permissions | 34 / 8 | 36 / the same 8 | no `INTERNET`; `check_apk_policy.py` passes on APK and AAB |
| Native libraries | | 8 files, `LOAD` alignment 16,384 B, `zipalign -c -P 16` passes | |
| JVM tests (with the CI tooling tests) | 1,024 | 1,084 | +60 new, 0 failed |

The growth is the serialization of screens, the entry owners and the drafts. `RepositoryMemo` copies its map on every
write (a few hundred items at most per repository); it was not timed. **Not measured**: startup, scrolling and the
transitions on a device (the PR-04 benchmarks need one), and the cost of saving and restoring the back stack.

## PR-12: filters, trends and budgets

### Measured here (JVM, Robolectric SQLite, not a device)
`LargeWalletRoomTest`: 100,000 settled transactions over ten years, 12 accounts, three currencies. Wall time of the statement
after a warm-up run, one machine, so compare only with itself:

| Query | Time |
|---|---|
| Trend, 6 or 12 months (one statement, includes summing the opening history) | 0.23 s |
| Trend, all 120 months, one statement | 0.22 s |
| Trend, all 120 months, before `CROSS JOIN` and `INDEXED BY` (SQLite built a temporary index of the table) | 1.9 s |
| Category spend, 4 months | 0.008 s |
| Search by text (`LIKE`, the same cost as before PR-12) | 0.10 s |
| One month and one type (date index) | 0.005 s |
| Amount range 20 to 50 USD (converted in SQL) | 0.13 s |

The trend statements return a row per period, account and kind (at most 120 x 12 x 4 here), never the transactions. The plan of
the trend statement is asserted (the date index, no automatic index, no table scan), so a change that brings the 1.9 s plan back
fails a test. The cache keeps the result until a commit to `transactions`, `accounts` or `credit_cards`, or until a transaction dated in the future falls due (16 entries at most; the clock moving on does not make a new entry).
`InsightsAndSearchBenchmarks` (`benchmark/micro`) measures the same statements on the 20,000-transaction reference wallet; it
compiles but was not run (no device).

### Not measured
Anything on a device; chart frame times; the first Reports frame with the insights card (it loads after the report); memory.

## PR-13: release build size

Measured here (build only, same machine and toolchain, throwaway key), `main` at `2d28b679d` against this branch:

| | `main` | PR-13 |
|---|---|---|
| Release APK (`foss`) | 12,850,419 B | 12,902,348 B (+51,929, +0.4 %) |
| Release AAB (`play`) | 15,221,833 B | 15,354,313 B |
| Saved-icon drawables in the APK (`ic_vue_*`, `ic_custom_*`) | 20 of 543 | 543 of 543 |
| Bitmaps | 5 PNG, 1,212,381 B of source | 5 lossless WebP, 616,380 B (APK: 354 KB less, pixels identical) |

The saved-icon fix costs 420 KB: the resource shrinker was removing icons that the app looks up by name at run time
(`app/src/main/res/raw/keep.xml` keeps them, and `check_apk_policy.py --drawables-dir` fails a build that loses one). The
lossless recompression of the five bitmaps pays for most of it. Largest APK entries after the change: `classes.dex`
7.4 MiB, `resources.arsc` 2.1 MiB, three onboarding WebP files of about 160 to 180 KiB each, eleven font files of about 85 KiB.
No runtime measurement was made (no device); the budgets of 11.1 stay unchecked until someone runs the benchmarks above.

## Redesign Part 2: glass and lens controls

### Measured here (build and JVM, not a device)

| | `main` (470c69f) | Part 2 |
|---|---|---|
| Release APK (`foss`, unsigned) | 13,339,132 B | 13,637,824 B (+298,692 B, +2.2 %) |

Same machine, JDK 21, `./gradlew :app:assembleFossRelease --no-configuration-cache`. The growth is Haze (`haze`,
`haze-glass`) plus about 1,200 lines of Kotlin; it was not split further.

What the design guarantees, checked in code and tests (not timed):

- One shared backdrop state and one blur or refraction effect per screen (the floating bar). That effect reads
  **two** source nodes: Home and Accounts each carry `glassSource`, once both have been visited, and both are placed
  while the tabs cross-fade. So a measurement taken during a tab change includes both tabs' recording. The FAB,
  switches, segmented controls, the day picker and slide-to-confirm are drawn lenses and capture nothing.
- In the opaque tier (Android 11 and lower, battery saver, low RAM, thermal `MODERATE` or worse, high-contrast text)
  `glassSource` adds no modifier, so no capture or render effect exists. `GlassTierTest` pins the rule.
- A moving lens does not recompose (animated values are read in `drawWithContent`/`drawBehind`), reuses one clipping
  `Path`, keeps the mean segment width instead of computing it, and keeps its gradients while its position and size do
  not change (`GlassBrushes`). It is **not** allocation-free: every frame still makes a `Rect` and a `RoundRect`, and the
  gradients are rebuilt while the lens height changes (held, stretched by speed). No allocation count was measured.
- The bar renders and works in all three tiers under Robolectric (`FloatingBarTest`); that proves it does not crash and
  selects, not that it looks right or is fast.

### Not measured

- **Everything that needs a device:** frame time and jank while scrolling Home under the bar, graphics memory, first-draw
  stall of the blur and refraction shaders (Haze reports frozen frames at the first draw on a 2 GB API 31 emulator, which
  is why low-RAM devices take the opaque tier), thermal behaviour, and how blur and refraction actually look. The sandbox
  that built this had no emulator or device (no KVM). Paparazzi shows only the opaque tier.
- **The baseline before glass.** Because nothing was run, no baseline exists yet either.
- What the bar costs while it is hidden by scrolling: it stays composed, so its effect may keep running. Not checked.

### How to measure it (the protocol to run before keeping a tier)

1. On a low-end device (about 2 GB RAM, Android 12) and a current one, install the `benchmarkRelease` build of
   commit `470c69f` (the baseline) and of this change. See "Running the benchmarks" above.
2. Run the Home scrolling journey in `benchmark/macro` (`JourneyBenchmarks`) on each. Compare frame overrun and CPU frame
   duration; check graphics memory with `dumpsys gfxinfo` after the run.
3. Repeat with battery saver on (forces the opaque tier) to separate the cost of the effect from the cost of the new bar.
4. Keep a tier only if it stays inside the budget in plan section 23; otherwise make it fall back (`resolveGlassTier`).

## Limitations

- Everything under [Not measured](#not-measured).
- Benchmarks are manual by design: emulator and shared-runner timings are too noisy to gate a pull
  request. Run them on a device before a release and before and after any change in the areas of
  `PERF-02`, `PERF-03`, `PERF-04`.
- The benchmark and baseline-profile modules apply the AndroidX plugins with AGP 9.5.0 in a
  combination the plugin authors list as supported from 1.5.0, but only the build was exercised.
- `foldTransactions` is one loop since PR-06 (`PERF-03` step 1); `ledgerWholeWallet` measures the ledger's
  pass. The DAO microbenchmarks run on schema 133 (with the `PERF-02` indexes) since PR-05.
- Coil 2 depends on OkHttp 4, so OkHttp classes are still in the APK although Fern never uses them for
  the network (Coil only loads local files). Without the `INTERNET` permission no socket can connect.
