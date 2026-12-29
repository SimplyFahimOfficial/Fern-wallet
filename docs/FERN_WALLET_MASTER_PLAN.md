# Fern Wallet: modernization, design and improvement master plan

Current state (2026-12-25): PR-01 to PR-09 and PR-11 to PR-16 are implemented, PR-10 in part, and so are redesign parts 1 to 3 and the three gap-audit PRs (#102 money path, #103 search, background work and backup fixtures, and the release gate, which adds the `TST-05` checks). The database schema is **135**. Owner decision 9 (24.4) narrows "offline": `INTERNET` is allowed for the one-time logo import only. What is left needs a device or an account: see the run-sheet in `docs/RELEASE_READINESS.md`. The paragraph below is the history up to PR-13 and is not rewritten.

Status at PR-13: **PR-01 to PR-09 and PR-11 to PR-13 are implemented, PR-10 in part** (PR-13: the `play` and `foss` flavors (`SUP-02`), a release-blocking icon fix, the final audit in `docs/RELEASE_READINESS.md`, `PERF-08` measured, `TST-07` extended; localization, right-to-left and translation coverage (`DSN-09`) and `TST-05` automation are deferred, nothing ran on a device, see PR-13 in section 21; PR-12: `NEW-03`, `NEW-04`, `NEW-06` with `INT-08`, `NEW-08` period and history, `MOT-06`, see section 21; PR-11: `FIN-09`, `NEW-01`, `SEC-08` (A) and `REL-03`, see section 21 and `docs/BACKUP_FORMAT.md`; PR-10 is in progress; PR-09: `PLAT-02` (target 36, unverified on devices), `DSN-08` step 1, `ARCH-03` for the three editors, `ARCH-05` (the memo), `MOT-04`, part of `TST-04`; the roadmap after it was consolidated into PR-10 to PR-13, see section 22; PR-08: `PLAT-01` steps 1 to 5 (Coil stays on 2.7.0, step 6 not done) and `MOT-01` evaluated, see the status notes there; PR-07: `FIN-04`, `NEW-02`, `NEW-05` summary, `INT-02` for skipping a planned payment; PR-06: `ARCH-01` (stubs deleted), `ARCH-02` steps 1, 2 and the Accounts and account-screen part of 3, `FIN-03`, `FIN-07` short term for the ledger, `PERF-03` steps 1 and 2 (step 3 rejected), `PERF-05`, the `PERF-09` write trigger; PR-01: `FIN-01`, `FIN-02`, the PR-01 part of `TST-01`, the `ARCH-01` compile-time guard; PR-02: `FIN-05`, `FIN-06`, `INT-01`, `INT-04` save guards, `SEC-02`, `REL-02` step 1, `FIN-10`; PR-03: `SEC-01`, `SEC-03`, `SEC-04`, `SEC-05`, `SEC-07`, `SEC-09` reduced, `REL-01`; PR-04: `PERF-07` (no device run yet), `PERF-01`, `MOT-07`, `PERF-08` size reporting only, `PERF-06` stability configuration only; measurements are in `docs/PERFORMANCE.md`; PR-05: the permanent offline architecture (owner decision 3 in 24.4, superseding `NEW-07`, `SEC-06` and `PERF-10`), `PERF-02`, `FIN-08` revised for offline, `PERF-04`, `PERF-09`, `TST-02` migration part, and the minimum of `FIN-03` and `FIN-09` that an offline app needs: a missing-rate notice on totals, exchange rates in backups); see the status notes in those records and in section 21. Everything else is still plan only.
Written from a read of the repository at commit `954c1f0e` (see section 2).
Owner decisions recorded on 2026-12-05: Google Play is a future release channel, and account deletion asks the user what to do with transfers. On 2026-12-09: Fern Wallet is permanently offline. Section 24.4 lists them and what they changed.

How to read this document:

- Every finding has an ID (`FIN-01`, `SEC-02` ...). Sections 6 to 17 hold the findings; sections 20 to 23 turn them into pull requests.
- Every finding carries an evidence level:
  - **Verified (code)**: read in the source at the cited path and line.
  - **Verified (reproduced)**: read in the source and the behaviour reproduced outside the app.
  - **Inferred**: follows from the code, but the failing scenario was not executed.
  - **Needs measurement**: the mechanism is clear, the size of the effect is not known.
- Priorities: **P0** critical (security, money, data loss, release blocker), **P1** high value, **P2** meaningful, **P3** optional, **Rejected**.
- No app build, test run, device or emulator was available. Section 25 lists exactly what was and was not checked.

---

## 1. Executive summary

Fern Wallet is a fork of Ivy Wallet `2025.07.17 (206)` with a substantial amount of careful work on top: a credit-card ledger and statement engine, all-or-nothing backup and CSV import, a user-editable colour palette, predictive back with container transforms, and a CI pipeline that is stricter than most open-source Android apps have. That work is good and should be kept.

The main risks are not in the new code. They are in the inherited core that every screen still depends on:

1. **Currency conversion loses precision and can return zero.** Conversions divide `BigDecimal` values with Kotlin's `/`, which keeps the scale of the dividend. Amounts come from `Double.toBigDecimal()`, so `100.0 / 0.511292` gives `195.6`, and `25,000,000.0 / 25,000.0` gives `0` instead of `1000`. Reproduced on a JVM. (`FIN-01`, P0)
2. **Deleting an ordinary account leaves transfers that point at it, and the app then refuses its own backups.** The import check rejects any backup containing a transfer whose destination account does not exist. The fix asks the user, when the account is deleted, whether those transfers are kept on the other accounts or deleted with it. (`FIN-02`, P0)
3. **A missing exchange rate silently becomes 0 in one code path and 1:1 in another.** Totals are wrong with no warning. (`FIN-03`, P1)
4. **Recurring planned payments stop on their own** after 72 occurrences or three years, because occurrences are generated once, when the rule is saved. (`FIN-04`, P1)
5. **Reminders never appear on Android 13+ fresh installs.** The app declares `POST_NOTIFICATIONS` but never asks for it. (`REL-01`, P1)
6. **The app lock can be bypassed by time and configuration**: it unlocks itself when the device has no secure lock screen, its timeout counts coroutine ticks that stop when the process is frozen, and it can be switched off without authenticating. (`SEC-01`, P1)
7. **Baseline profiles are probably not installed on sideloaded builds.** The manifest removes the whole `androidx.startup` provider, which is what installs them. (`PERF-01`, P1)
8. **No table has an index, and balances are recomputed from all history on every Home reload**, with a quadratic fold. (`PERF-02`, `PERF-03`, P1)
9. **The UI toolkit is six minor versions behind**: Compose 1.7.8 and Material 3 1.2.1, against stable 1.13.1 and 1.5.0. Material 3 Expressive, stable shared transitions and newer performance work all sit behind that upgrade. `targetSdk` 34 also blocks Google Play, which the owner plans as a future channel, so API 36 is P1 and a gate for the first Play release. (`PLAT-01`, `PLAT-02`)
10. **Three design systems draw the app.** The newest screens (credit cards, Appearance, Help) are calm and consistent; the inherited ones (Categories, Loans, Exchange rates, Reports) use four different back/close patterns and hard-coded purple and magenta actions. (`DSN-01`, `DSN-02`)

The plan fixes money and data first, then privacy and performance, then upgrades the toolkit, then unifies the design language screen by screen, and only then adds features. It proposes 15 pull requests. It rejects a navigation rewrite, default database encryption, cloud or AI features, and "glass" as a style for content, with reasons in section 19. Selective Liquid Glass on navigation and controls is allowed under the conditions in section 6.4.

---

## 2. Repository snapshot, branch and commit

| Item | Value |
|---|---|
| Repository | `SimplyFahimOfficial/Fern-wallet` |
| Branch inspected | `reason/task-a94160fc`, identical to `origin/main` at the time of reading |
| Commit | `954c1f0e769ac324ffcb8881bb3c52543ea7a2d4` |
| Commit date | 2026-12-03 16:28 +0530 |
| Commit subject | Build(deps): Bump the gradle-minor-and-patch group with 2 updates (#70) |
| History | 1,700 commits (upstream Ivy Wallet plus Fern work) |
| App version | `2025.07.17` (206), inherited from Ivy; first Fern release is still "Unreleased" in `CHANGELOG.md` |
| Application ID | `com.fernwallet.app` at this commit; `dev.fern.wallet` since 2026-12 (Kotlin packages remain `com.fernwallet.*`) |
| Database | Room, version 132, file `ivywallet.db` (`fernwallet.db` since PR-16) |
| SDK levels | `minSdk` 28, `targetSdk` 36 (34 before PR-09), `compileSdk` 37.1 (since PR-08) |
| Toolchain | Kotlin 2.4.21, AGP 9.5.0, Gradle 9.9.3, KSP 2.3.14, JVM target 17 |
| UI | Compose 1.13.1, Material 3 1.5.0, Glance 1.2.0, Coil 2.7.0 (1.7.8, 1.2.1 and 1.1.0 before PR-08) |
| Data | Room 2.8.5, DataStore 1.3.0, kotlinx-serialization 1.13.0, Ktor 3.6.1 |
| DI and async | Hilt 2.60.1, coroutines 1.11.0, WorkManager 2.12.0, Arrow 2.0.0 |
| Licence | GPL-3.0 |

Size of the Kotlin sources (non-test lines, from `wc -l`):

| Area | Files | Lines |
|---|---|---|
| `feature/*` (23 modules) | 211 | 40,912 |
| `temp/legacy-code` | 250 | 29,917 |
| `shared/data/core` | 121 | 6,456 |
| `shared/ui/core` + `shared/ui/navigation` | 38 | 3,894 |
| `temp/old-design` | 34 | 2,772 |
| `shared/domain` | 30 | 1,916 |
| `shared/base` + `shared/data/model` | 59 | 1,571 |
| `app` | 11 | 1,354 |
| `widget/*` | 6 | 628 |
| Tests (`src/test`, `src/androidTest`, excluding `ci-actions`) | 130 | not counted |

A third of the production code is still in the module named `temp/legacy-code`, and it holds the balance, exchange, planned-payment and loan logic.

---

## 3. Current architecture and application assessment

### 3.1 Shape of the app

- **Single activity.** `RootActivity` (`app/src/main/java/com/fernwallet/wallet/RootActivity.kt`) hosts everything. It is portrait-locked and `supportsRtl="false"` in the manifest.
- **Custom navigation.** `Navigation` is an app-wide singleton holding an in-memory back stack of `NavEntry` objects (`shared/ui/navigation/.../Navigation.kt`). `NavigationRoot` shows the current entry through a `SeekableTransitionState` inside a `SharedTransitionLayout`, so predictive back scrubs the real screen transition (`NavigationRoot.kt:96-153`, `:211-239`).
- **Per-entry ViewModels, for new screens only.** `ScreenViewModelStores` gives each back-stack entry its own `ViewModelStore`. Screens flagged `isLegacy = true` (18 of 30 in `Screens.kt`) use the Activity's store instead (`NavigationRoot.kt:186-208`).
- **State.** Newer ViewModels extend `ComposeViewModel` and build state in a `@Composable uiState()`; older ones use FRP helpers (`FPAction`, `then`, `thenMap`) from `temp/legacy-code/.../frp`.
- **Data.** Room with 14 tables. Repositories for accounts, categories, tags, transactions, exchange rates and credit cards sit over read and write DAOs. Screens are told to reload through `DataObserver` events; Room `Flow`s are not used.
- **Money.** Stored as `REAL` (Double) in every table. Parts of the domain use `BigDecimal`, parts use `Double`, and the newest model uses `PositiveDouble`.
- **Background work.** Two periodic WorkManager jobs: a daily "add your transactions" nudge and a credit-card due check. Widgets are two RemoteViews "add transaction" widgets and one Glance balance widget.
- **Network.** Exchange rates from a public JSON CDN on every launch (`MainViewModel.kt:55-58`), plus the GitHub API for the Releases and Contributors screens. No account, analytics or crash reporting. *(Since PR-05: none. The app is permanently offline, see owner decision 3 in 24.4.)*

### 3.2 Three generations of code live together

| Generation | Where | Model | Status |
|---|---|---|---|
| Upstream legacy | `temp/legacy-code`, `temp/old-design`, most `feature/*` screens | `com.fernwallet.base.legacy.Transaction` (`BigDecimal`), FRP actions, `UI.colors/typo/shapes`, `FernModal` | Runs the app |
| Upstream "new architecture" | `shared/data/*`, `shared/domain/usecase/*`, `docs/guidelines` | `com.fernwallet.data.model.Transaction` (`PositiveDouble`), repositories, use cases | Repositories are used; **the balance, stats and exchange use cases are unimplemented stubs** (`ARCH-01`) |
| Fern | `feature/credit-cards`, `shared/domain/creditcard`, `shared/ui/core/.../appearance`, `motion`, `logo`, `undo`, backup and CSV import | `BigDecimal` ledger, pure calculators, `FernPalette`, Material 3 components | Well tested and coherent |

The upstream migration from the first row to the second stopped half way. Fern's own work (third row) is the best code in the repository, but it had to be built beside the legacy core instead of on top of a finished one.

### 3.3 Assessment by area

| Area | Assessment |
|---|---|
| Financial core | Fragile. Two exchange implementations, three transaction models, silent drops of invalid rows, no tests for the legacy calculation path. |
| Credit cards | Strong. Pure calculator, documented rules, unit tests, atomic deletes. |
| Backup and import | Strong after recent work (size limits, single transaction, undo), with one serious interaction with account deletion (`FIN-02`) and some gaps in what is backed up (`FIN-09`). |
| Security and privacy | Honest and well documented (`docs/SECURITY.md` lists 16 findings); 13 of them are still open. |
| Performance | Unmeasured. Several clear mechanisms for slow-down with large histories. |
| Navigation and motion | Ambitious and mostly sound. Worth keeping. |
| Visual design | Split. New screens are consistent; inherited screens are loud and inconsistent with them. |
| Tests and CI | Above average: unit, property, screenshot, Robolectric UI, emulator integration, release smoke test, security gates. Gaps are in the legacy money path and in performance. |
| Localization and accessibility | About half of the strings are untranslated in every locale; RTL is disabled although Arabic is shipped; semantics work has started. |

---

## 4. Existing strengths that should be preserved

These were checked in the code and should not be redesigned.

| Strength | Evidence | Why keep it |
|---|---|---|
| Credit-card engine | `shared/domain/.../creditcard/CreditCardCalculator.kt`, `CardLedger.kt`, tests in `shared/domain/src/test` | Pure functions, explicit rules, `BigDecimal` throughout. Use it as the model for the rest of the domain. |
| All-or-nothing backup import with undo | `BackupDataUseCase.kt:142-227`, `PreRestoreSnapshots.kt`, `BackupArchive.kt` | In-memory read with a size budget, one DB transaction, pre-restore copy. |
| CSV import review step | `feature/import-data/.../csv/domain/CSVImporterV2.kt` | Nothing is written before the user confirms; one transaction. |
| Custom navigation with seekable transitions | `NavigationRoot.kt`, `SharedTransitions.kt` | Predictive back already scrubs screen and container transitions. A library migration would have to rebuild this. |
| Per-entry ViewModel stores | `ScreenViewModelStores.kt` | Fixes a real class of blank-screen bugs. |
| `FernMotion`, `FernHaptics`, `pressScale`, `MotionPreferences` | `shared/ui/core/.../motion/*` | One vocabulary for durations, springs, haptics and reduced motion. |
| `FernPalette` and the Appearance screen | `appearance/Appearance.kt`, `Presets.kt`, `Readability.kt`, `BackgroundContrast.kt` | One palette feeds both the old `UI.colors` and Material 3; contrast is computed, not assumed. |
| Undo for transaction deletes | `UndoController`, `TransactionRepository.deleteByIdRestorable` | Restores the exact row. |
| Account images through the Photo Picker | `AccountMediaStore.kt` | No storage permission, downsampled and re-encoded. |
| Privacy posture | No analytics, no crash SDK, cleartext off, `allowBackup=false`, every `PendingIntent` immutable | This is the product's identity. |
| CI and supply chain | `.github/workflows/*`, `scripts/ci/*`, `.github/apk-policy.json` | SHA-pinned actions, APK manifest allowlist, SBOM scan, signed and attested releases. |
| Honest documentation | `docs/SECURITY.md`, `PLAN.md`, `docs/UI_UX_AUDIT.md`, `CHANGELOG.md` | They state what was not measured. Keep that habit. |
| Fern identity | Fern green `#13876A`, Raleway and Open Sans, the leaf-and-wallet mark, four launcher icons | Recognizable. The design direction in section 6 builds on it. |

---

## 5. Significant weaknesses and improvement opportunities

Ranked by impact. Details are in the sections named in the last column.

| # | Weakness | Findings | Section |
|---|---|---|---|
| 1 | Money can be computed wrongly or silently dropped | `FIN-01`, `FIN-03`, `FIN-06`, `FIN-07` | 12 |
| 2 | Data can be left inconsistent or unrestorable | `FIN-02`, `FIN-05`, `FIN-09`, `SEC-02` | 12 |
| 3 | Promised behaviour silently does nothing | `FIN-04` (recurring payments), `REL-01` (notifications), `PERF-01` (baseline profile) | 11, 12, 17 |
| 4 | App lock is weaker than it looks | `SEC-01`, `SEC-03`, `SEC-04` | 12 |
| 5 | Cost grows with history size | `PERF-02`, `PERF-03`, `PERF-04` | 11 |
| 6 | Toolkit and target SDK are behind | `PLAT-01`, `PLAT-02` | 16 |
| 7 | Half-finished architecture migration | `ARCH-01` to `ARCH-05` | 16 |
| 8 | Fragmented visual language | `DSN-01` to `DSN-09`, `ICO-01` | 6, 7, 10 |
| 9 | Little state survives process death | `ARCH-03` | 16 |
| 10 | No automatic backup | `NEW-01` | 14 |
| 11 | Half of the UI is English-only in every locale | `DSN-09` | 7 |

Status of the earlier audits, re-checked against this commit:

- `docs/UI_UX_AUDIT.md`: items marked "Done" are present in code (`pressScale` in 11 files, `animateItem`, `PredictiveBackHandler`, `FernSwitch` semantics). Still open: `D2` typographic tracking, `D3` Material 3 typography and shapes (`FernMaterial3Theme.kt` passes a colour scheme only), `D5` spacing tokens, `A12` (30 `springBounce*` call sites remain in 11 files), `P2` lifecycle-aware collection (zero uses of `collectAsStateWithLifecycle`), `P4` (`drawColoredShadow` in 19 files). `D1` is resolved: `UI.colors.primary` now comes from the palette accent (`FernLegacyTheme.kt`, `withPalette`), although hard-coded purple remains in places (`DSN-02`).
- `docs/SECURITY.md`: `F1` fixed. `F13` mostly fixed by the new backup and CSV code. `F2` to `F12`, `F15` and `F16` are still open and are carried into section 12.
- `PLAN.md`: phases 1 to 8 are reflected in the code and changelog.

---

## Finding record format

Sections 6 to 17 use one record layout. Substantial findings (all P0 and P1, and the larger P2 items) use every field. Small P2 and P3 items use a compact record; a field that is left out there means "none" or "not applicable".

- **Priority / Category / Evidence** (see the evidence levels at the top)
- **Where**: paths, symbols and lines at commit `954c1f0e`
- **Current**: what the code does today
- **Problem**: what was observed and why it matters
- **Proposal** and **Approach**: what to change and how
- **User benefit**
- **Security and privacy**, **Performance**, **Dependencies**, **Complexity** (S: under a day, M: a few days, L: a week or more)
- **Regression risks**
- **Acceptance criteria**
- **Tests and verification**
- **Related / prerequisites**

---

## 6. Proposed visual identity and design direction

### 6.1 Direction: "Calm ledger"

Fern Wallet already has the start of a recognizable look in its newest screens: a white or near-black canvas, one green, soft 16 to 20 dp cards, tabular numerals, and colour used only where it carries meaning. The inherited screens work against it with full-bleed saturated cards and several competing accent colours. The direction is to finish what the new screens started, not to invent a third style.

Seven rules:

1. **Numbers are the heroes.** One amount style per level of importance, tabular figures everywhere, one rule for where the currency goes.
2. **Colour means something.** Fern green is for action and selection. Income, expense, transfer, upcoming and overdue keep their palette tokens. Account and category colours become small accents (an icon chip, a 4 dp bar, a tinted container at low alpha), not the whole card. Two deliberate exceptions stay: credit-card art and a background the user picked for an account.
3. **One chrome.** A top bar with a back arrow at the top start for pushed screens. A close "X" only for tasks that open as a modal. Primary action at the bottom, in the accent colour.
4. **One shape scale.** 8, 12, 16, 24 dp and full. Cards 16, sheets 28 on the top corners, buttons and chips full.
5. **Depth by tone.** Surfaces step in tone (`Background`, `Card`, `Elevated` already exist as palette tokens). Coloured glows and drop shadows go. The one exception is glass on navigation and floating controls (section 6.4), where depth comes from a lit rim and a soft shadow, never from a coloured glow.
6. **Motion explains.** Keep the existing rule in `FernMotion`: short, decelerating, no bounce on routine financial actions. Chrome and notices (the floating bar, menus, selection indicators, notices) may use the springs `FernMotion.Springs.enter`, `morph` and `shake`. An amount, a balance or a form never overshoots.
7. **Expressive in a few chosen places only.** Material 3 Expressive components are stable in Material 3 1.5.0. Use them where they replace custom code that does the same job (button groups for the income / expense / transfer switch, the FAB menu, loading indicator, split and toggle buttons), and nowhere just for novelty.

### 6.2 Tokens

Proposed mapping. It reuses existing values so most screens do not change size.

| Token | Value | Source today |
|---|---|---|
| Display amount | Open Sans Bold 40 sp, tabular, tracking -0.02 em | `UI.typo.nH1` |
| Headline amount | Open Sans Bold 32 sp | `UI.typo.nH2` |
| Title amount | Open Sans Bold 20 sp | `UI.typo.nB1` |
| Body amount | Open Sans Regular 16 sp | `UI.typo.nB2` |
| Screen title | Raleway ExtraBold 32 sp, tracking -0.02 em | `UI.typo.h2` |
| Section title | Raleway Bold 20 sp | `UI.typo.b1` |
| Body | Raleway Medium 16 sp, line height 24 sp | `UI.typo.b2` |
| Label | Raleway SemiBold 14 sp | new (Material `labelLarge`) |
| Caption | Raleway Bold 12 sp, tracking +0.01 em, line height 16 sp | `UI.typo.c` |
| Spacing | 4, 8, 12, 16, 24, 32 dp | hard-coded today |
| Corner radius | 8, 12, 16, 24 dp, full | `UI.shapes.r4` to `r1`, `rFull` |
| Touch target | 48 dp minimum | Compose default |

Notes:

- Raleway's default numerals are old-style. The app already avoids this by using Open Sans for numbers. Keep that split; it is part of the look.
- The 40 sp Raleway Black headline (`h1`) is used for words like "Manual" and "Automatic" on the Exchange rates screen, where it overpowers the content. Reserve display sizes for amounts and for one title per screen.
- Both families are published as variable fonts under the SIL Open Font License. Moving to variable files is an asset-size item (`PERF-08`), not a visual change.

### 6.3 Themes

| Theme | Decision |
|---|---|
| Light, Dark | Keep. Already driven by `FernPalette`. |
| AMOLED | Keep. Today only `Background` and `NavBar` go to pure black (`Appearance.kt`, `resolve`). Check that `Card` and `Elevated` stay distinguishable on pure black at low brightness; adjust the preset if not. |
| Presets (Fern, Violet (stored as `Ivy`), Midnight, Ember) | Keep. |
| Dynamic colour (Material You) | Add as one more preset on Android 12+ (`DSN-06`). It maps the system scheme to the 19 `ColorToken`s; the semantic money colours stay fixed so income is never an arbitrary wallpaper colour. |
| Per-token custom colours | Keep, with the existing readability checks. |
| Contrast | Secondary text is 4.5:1 on background, cards and sheets, the selected tab (its label is text) 4.5:1, the unselected tab icon 3:1, in every preset in light, dark and AMOLED (PR-10 Part A audit). Fern and Ivy light secondary text went from `#939199` to `#6D6B71`, Ember light to `#736760`; the dark ones and the selected tab changed by a few percent; no other colour moved. `ContrastAaTest` holds the numbers. |

### 6.4 Translucency, blur and "glass"

Allowed selectively, on conditions. This replaces the earlier decision to allow one optional bar scrim and no dependency.

What the earlier evaluation found, and still holds:

- `Modifier.blur` and `RenderEffect` need API 31; `minSdk` is 28. Every glass surface needs a plain fallback, so every such surface has to look right twice.
- Blur behind text lowers contrast in a way that depends on the content underneath. For amounts that is a correctness risk, not a style choice.
- Real-time blur over a scrolling list costs GPU time on every frame. The devices that most need help are the ones that pay most.

Decision:

1. **Where.** Glass is for chrome and transient controls: the floating navigation bar and FAB, the FAB menu and its backdrop, floating menus and popovers, a floating search bar, segmented controls, switches, date selectors and sheet headers. Content is never glass: not amounts, not transaction rows, not cards, not forms. Those stay on opaque surfaces from the palette.
2. **How.** A control whose background is its own content (a segmented control, a switch, a date selector) draws its own lens (rim, soft shadow, a magnified copy of its label) and captures nothing. A surface over scrolling content uses one backdrop source per screen, with no glass inside another glass and no glass in list items. A dependency is allowed for that: Haze (Apache-2.0), pinned, wrapped in one file so it can be replaced by the platform's own backdrop blur once that is stable in Compose. Its real API and its compatibility with the app's Compose, Kotlin and SDK versions are verified before it is adopted.
3. **Tiers, chosen automatically.** Opaque colour with a drawn rim on API 28 to 30, and whenever "Reduce transparency" is on, the device reports low RAM, battery saver is on, or the device is hot. Blur and tint on API 31 and 32. Blur, refraction and a lit rim on API 33 and later. "Remove animations" stops the motion, not the glass. Every tier has the same layout and the same motion.
4. **Privacy.** Glass samples only what is on the same screen. Nothing is captured from behind the lock screen, from another screen or from recents. A hidden amount is never behind glass.
5. **Measured, not assumed.** A baseline is recorded on the current build first (frame time, idle frames, graphics memory, startup). Glass ships only if it stays inside the budget in section 23 on a low-end device; where it does not, that tier falls back. Numbers in the performance document are marked as measured or as projected.

This is `DSN-10`.

**Amended in redesign Part 2 (what was verified and what was decided).**

- **Haze 2.3.0 is adopted** (`dev.chrisbanes.haze:haze` and `haze-glass`), pinned in `gradle/libs.versions.toml` and imported in one file, `shared/ui/core/.../ui/glass/FernGlass.kt`. Checked against Maven Central metadata: built with Kotlin 2.4.21, Compose 1.13.0, `activity` 1.13.0 and `lifecycle` 2.11.0 (this project: Kotlin 2.4.21, Compose 1.13.1, `activity` 1.13.0, `lifecycle` 2.11.1), so there is no version skew. Apache-2.0, which GPL-3.0 can include. Maven Central only, no Google or proprietary artifacts, no native libraries, no network access of its own, so the F-Droid readiness audit (`fdroid-readiness.yml`) has nothing new to flag. Measured cost: the unsigned `foss` release APK grows from 13,339,132 B to 13,637,824 B (+298,692 B, +2.2 %), same machine and toolchain.
- **One backdrop, explicit sources.** The floating bar's one effect samples `HazeInput.Sources` (the Home and Accounts tabs, each marked with `glassSource`: two source nodes, one effect, one shared state), never `HazeInput.Backdrop`, which can read other window content. While the app is locked `RootActivity` composes `AppLockedScreen` instead of `NavigationRoot`, so no source exists to sample. Sheets, dialogs and notices are separate windows or sit above the source, so they are never captured either.
- **Tiers** are `resolveGlassTier` in `GlassTier.kt` (one pure function, unit-tested): opaque below Android 12 and whenever battery saver, a low-RAM device, thermal status `MODERATE` or worse, or "Reduce transparency" is on; blur on Android 12 and 12L; refraction on Android 13 and later. In the opaque tier `glassSource` adds nothing, so nothing is captured. Android has no public "Reduce transparency" setting; the signal used is the system "High contrast text" setting. A device that uses neither gets blur. No new setting was added.
- **Only the floating bar captures.** The FAB, switches, segmented controls, the day picker and slide-to-confirm are drawn lenses (sheen, rim, neutral shadow, a magnified copy of their own content) and capture nothing. The FAB keeps the accent colour as its surface: a near-opaque tint over a blur would show no blur.
- **Contrast is a test, not an impression.** `GlassContrastTest` composites the bar tint over pure white and pure black (a blur cannot be more extreme than its source) for every preset in light, dark and AMOLED. The tint is 86 %, the selected tab sits on its own lens fill (`barLensFill`), and the lens fill was moved only 12 % towards the sheet colour because a larger step failed 4.5:1 for two presets in dark mode.
- **One rule for the chrome.** `hideBarsOnScroll` (`FloatingBar.kt`) is the nested-scroll rule Home and Accounts share; a tab kept under the other reports nothing about the bar, and `FloatingBarMetrics.ContentClearance` is the room both lists keep at their end.
- **App theme, not system night mode.** Haze picks its light or dark glass from the system's night mode, so the bar's glass is wrapped in `ProvideGlassAppearance`, which follows the app's own (possibly forced) theme.
- **Lens controls stay reachable by keyboard** (`lensFocusable`: Tab and arrows to focus, Enter, Space or the D-pad centre to activate, a focus ring) and by a screen reader (semantics click). Pointer handling stays with the container's lens gestures, so none of the three can fire a selection twice.
- **Not glass, still:** amounts, transaction cards, forms, sheets, dialogs and the Ding-style notices stay opaque.

### 6.5 Design findings

#### DSN-01 One theme: map type, shape and spacing into Material 3
- **Priority / Category / Evidence**: P2 / Design system / Verified (code)
- **Status**: **Partly implemented in PR-10 Part A.** `FernTokens.kt` holds the one type scale (`FernTypography`, moved out of `FernWalletDesign`, which now reads it), the radius scale (`FernRadius`, same 32/24/20/16 values) and `FernSpacing`; `FernMaterial3Theme` passes a Material `Typography` and `Shapes` built from them, so Material components are Raleway and use the Fern radii (checked by `FernTokensTest`; goldens: only the Disclaimer, Loans, credit-card form, Attributions, OpenSourceCard and the shared-testing demo changed, Roboto to Raleway, reviewed one by one). **Not done:** tracking and line heights for Fern's own styles (audit item `D2`; they would shift every golden, so they wait for Part B's golden pass), Paparazzi at font scale 1.5, and replacing hard-coded spacing at call sites (`FernSpacing` is used by new components only). **Audit follow-up (Part A):** large-font coverage added: `FernLargeFontPaparazziTest` (bars, states, rows and the Material text roles at 150% and 200% font size, light and dark) and `LargeFontLayoutTest` (measured, not looked at: no text runs out of its box, amounts are never cut, a bottom action stays at least 48 dp, a long top-bar title ends in an ellipsis). Found by the 200% golden: a transaction row squeezed its title to "A ver…" beside the amount, so from 150% the amount now drops under the text and the title may use two lines. Still open: Home, Edit transaction and Settings at 150%.
- **Where**: `shared/ui/core/.../design/system/FernMaterial3Theme.kt` (`MaterialTheme(colorScheme = colorScheme, content = content)`); `temp/old-design/.../api/systems/FernWalletDesign.kt` (typography, shapes); usage counts: `UI.colors.` 618, `UI.typo.` 518, `UI.shapes.` 217, `MaterialTheme.colorScheme` 27, `MaterialTheme.typography` 23, `MaterialTheme.shapes` 0.
- **Current**: Material 3 gets Fern colours but default Roboto type and default shapes. The old system has Raleway and Open Sans and its own radii. Spacing is hard-coded per call site.
- **Problem**: A Material 3 component (text field, date picker, bottom sheet, snackbar) placed on a Fern screen renders in a different typeface and corner radius from the content around it. New screens work around it by passing `UI.typo` styles by hand.
- **Proposal**: Create `FernTheme` in `shared/ui/core` that provides colours, `Typography`, `Shapes` and a `FernSpacing` object, and make `UI.typo` and `UI.shapes` read from the same definitions.
- **Approach**: (1) Move the font families and the type scale from `FernWalletDesign` into `shared/ui/core`. (2) Build a Material `Typography` from them (table in 6.2) and a `Shapes` from the radius scale. (3) Pass both in `FernMaterial3Theme`. (4) Keep `UI.*` as thin aliases so the 1,353 existing call sites keep compiling. (5) Add tracking and line heights (audit item `D2`) in the same change so goldens are re-recorded once.
- **User benefit**: Pickers, sheets, snackbars and fields match the rest of the app.
- **Security and privacy**: none. **Performance**: none expected. **Dependencies**: none. **Complexity**: M.
- **Regression risks**: Every screenshot golden changes. Text may wrap differently at large font scales.
- **Acceptance criteria**: No Roboto text in any golden. `MaterialTheme.typography` and `UI.typo` return the same styles for the mapped roles. Goldens reviewed and re-recorded in one commit.
- **Tests and verification**: Paparazzi at font scale 1.0 and 1.5 for Home, Edit transaction, Settings and one Material 3 screen; a unit test that asserts the mapping.
- **Related / prerequisites**: `PLAT-01` first, so goldens are recorded once on the new Compose version. Blocks `DSN-02` to `DSN-05`.

#### DSN-02 One navigation chrome and one action colour
- **Priority / Category / Evidence**: P2 / Consistency / Verified (code and goldens)
- **Status**: **Partly implemented in PR-10 Part A.** `FernTopBar` (back arrow at the start, title, actions) replaces three separate hand-built bars (Attributions, Features, Releases; Features lost its centred title) and `FernBottomAction` (full width, 48 dp minimum) is the Disclaimer button. **Not done:** the other pushed screens (Categories, Loans, Exchange rates, Reports, Balance, credit cards) keep their old chrome until their Part B or C commit, the replacement of fixed accent colours (35 files outside `temp/` still import `Purple`, `Green` and friends; a detekt rule now would only get baselined and hide them, so it comes with the migration), and the per-screen back-behaviour tests.
- **Where**: goldens for Categories (back button bottom-left, action bottom-right), Loans (close "X" top-right, magenta "+"), Exchange rates (back bottom-left), Reports (close "X" top-left), Balance (floating "X" bottom-centre, from an orphaned golden), credit-card screens and Help (arrow top-left). `feature/loans/.../LoanBottomBar.kt:38-40,68,105` imports `GradientPurple` and `Purple`. 204 imports of fixed colours from `com.fernwallet.wallet.ui.theme`, 191 `Color(0x...)` literals.
- **Current**: At least five ways to leave a screen, and primary actions in green, purple or magenta depending on the screen's age.
- **Problem**: The user has to find the exit again on each screen. Hard-coded colours ignore the palette the user chose in Appearance.
- **Proposal**: A shared `FernTopBar` (title, back arrow, optional actions) and `FernBottomAction` (one primary button or FAB), used by every pushed screen. Replace fixed accent colours with palette tokens.
- **Approach**: Build the two components in `shared/ui/core`. Migrate screen by screen in the order of section 7. A lint or detekt rule then forbids new imports of `com.fernwallet.wallet.ui.theme.(Purple|Fern|Green|Red|Orange|Gradient*)` outside `temp/`.
- **User benefit**: Back is always in the same place; the chosen accent applies everywhere.
- **Security and privacy**: none. **Performance**: none. **Dependencies**: none. **Complexity**: M (spread over the screen PRs).
- **Regression risks**: One-handed reach: several legacy screens put back at the bottom on purpose. Keep system back and predictive back as the primary exit, and keep primary actions at the bottom.
- **Acceptance criteria**: Every pushed screen has the back arrow at the top start; no screen has a second, different close control; no fixed purple or magenta remains outside `temp/`.
- **Tests and verification**: Goldens per migrated screen; a Robolectric test like the existing `SystemBackTest` for each migrated screen's back behaviour.
- **Related / prerequisites**: `DSN-01`.

#### DSN-03 Transaction rows: from tall cards to a grouped list
- **Priority / Category / Evidence**: P2 / Information density / Verified (golden)
- **Status**: **Partly implemented in PR-10 Part B, as an option.** The brief keeps the existing cards by default, so the one-line row is "Compact transaction rows" in Appearance (a feature flag, off by default, collected at the app root like the account-colour switch). `FernTransactionRow` (`shared/ui/core`) draws it: type icon, title, a muted "Account · Category" line (a transfer shows "From → To" and the converted amount), and the amount right-aligned in tabular figures with the same colour rules as the card; `CompactTransactionRow` adapts the existing models and keeps the shared container key, click, return pulse, swipe (the reveal follows the row's gap) and the account-colour setting. Home sample golden with compact rows: five full rows and a sixth partly visible under the header in the 461 x 1000 px golden (the tall cards show two); the default golden is unchanged. **What the compact row leaves out** (also in the Appearance switch text and the KDoc): the description and the tags; the category badge and the account chip with their icons, logos and colours (only a dot of the account colour stays) and the two shortcuts they are (tap the category to open its transactions, tap the account to open it; open the transaction to reach them); the From and To gradient of a transfer; and search highlighting inside a description (a match found only there is not visible in the list). **Not done:** a per-day container, a category-colour chip, compact upcoming and overdue items (they keep the card and its Pay and Skip), goldens at font scale 1.5, the macrobenchmark scroll before and after (no device), a TalkBack check of the row (the row is one clickable node with merged text; the custom actions of `SwipeableTransaction` are untouched).
- **Where**: `temp/legacy-code/.../ui/component/transaction/TransactionCard.kt` (1,005 lines), `Transactions.kt`, `HistoryDateDivider.kt`; Home golden (461 x 1000 px).
- **Current**: Each transaction is a card with three stacked rows: account chip, title, then icon and amount. In the Home golden two transactions fit under the header.
- **Problem**: A history screen's job is scanning. Two rows per viewport makes a month of spending a long scroll, and the amount, which is what the eye looks for, sits at the bottom right of each card.
- **Proposal**: One row per transaction inside a per-day container: leading category icon chip (category colour), title and a secondary line ("Cash · Groceries" or the time), trailing amount with sign and a small currency. Day header keeps the signed total. Transfers show "From → To". Planned items keep their Pay / Skip actions in an expanded state.
- **Approach**: New `FernTransactionRow` in `shared/ui/core`, fed by the existing `TransactionHistoryItem` models. Keep swipe actions, the shared-container key (`SharedKeys.transaction`) and TalkBack custom actions. Offer the old card as "Comfortable" density in Appearance for one release if the owner wants a fallback; otherwise remove it.
- **User benefit**: Roughly twice as many transactions per screen (to be confirmed in the golden), amounts aligned in one column.
- **Security and privacy**: none. **Performance**: fewer nodes per item should help scroll cost; needs measurement with the benchmark from `PERF-07`. **Dependencies**: none. **Complexity**: M.
- **Regression risks**: Container transform start bounds change; long titles; large font scale; account colours setting ("Use account colours on transactions").
- **Acceptance criteria**: At 411 dp width and font scale 1.0, at least five transaction rows are visible on Home below the header. All current row actions still work, including with TalkBack. Amount column is right-aligned with tabular figures.
- **Tests and verification**: Goldens (light, dark, font scale 1.5, long title, transfer, planned); existing Home UI tests; macrobenchmark scroll before and after.
- **Related / prerequisites**: `DSN-01`, `DSN-04`.

#### DSN-04 One rule for amounts and currency
- **Priority / Category / Evidence**: P2 / Typography / Verified (golden)
- **Status**: **Partly implemented in PR-10 Part A.** One formatter, `AmountFormat` in `shared/ui/core` (`BigDecimal`, locale symbols, fiat, `fixed(n)` decimals and crypto, tested for en-US, de-DE, hi-IN and ar), and one composable, `FernAmount` (amount first, currency lighter). The six `AmountCurrency*` functions are now thin wrappers of it, and `Double.format(currency)` delegates to the formatter: `AmountFormatDelegationTest` compares it with the code it replaced over 3,000 random amounts in two locales, so no displayed number changed (one deliberate difference: `-0.0` shows `0.00`). Doubles from the database are converted by `decimalOf`, which rounds ties by the double's exact value like `DecimalFormat` did. The import review lines are now amount first. No golden changed. **Not done, and why:** the Home header still shows the currency before the amount (animated amounts, and `BalanceRow` has the user's own `currencyUpfront` setting that this PR must not override); a true minus sign (the same text is read back by the amount fields and would change every negative amount in every golden, needs the owner's decision); the optional currency-symbols setting; moving widget and notifications onto the formatter. **Audit follow-up (Part A):** the widget and the notifications are on the formatter. `AmountFormat.compact` (the old `shortenAmount`, same algorithm, tested against it) and `AmountFormat.upTo` serve the balance widget (small balances, compact income and expense; `WidgetAmountFormatTest` pins it to the ICU output it had over 2,000 amounts in two locales, so the widget text is unchanged) and the planned-payment reminder (already through `Double.format`). The credit-card reminder now formats its `BigDecimal` directly instead of through a `Double`. Privacy is untouched: the widget still hides amounts through its own flow and the redacted notification text is unchanged. Not moved: the Home header (see above) and the CSV export, whose English-locale format is a file format, not a display.
- **Where**: Home golden: balance reads "USD 11,918.65", the cards under it read "4,750.00 USD", rows read "86.40 USD" with a small currency. `temp/legacy-code/.../ui/theme/wallet/AmountCurrency.kt`, `BalanceRow.kt`, `shared/ui/core/.../FormatMoneyUseCase.kt`, `AmountFormatting.kt`.
- **Current**: Currency code before the amount in one place and after it in others; several formatting helpers.
- **Problem**: Inconsistent, and codes instead of symbols take width in every row.
- **Proposal**: One `FernAmount` composable and one formatter. Rule: amount first, then a smaller, lighter currency code; sign always shown for income (+) and transfers in context; negative balances use a true minus sign. Optional setting "Show currency symbols" (₹, $, €) using `java.util.Currency`, off by default to keep codes for multi-currency clarity.
- **Approach**: Consolidate `AmountCurrency*`, `BalanceRow*` and the formatters behind `FernAmount(value: BigDecimal, currency, style, sign)`. Take `BigDecimal`, never `Double`, so display rounding happens once (`FIN-07`).
- **User benefit**: Amounts read the same everywhere.
- **Security and privacy**: none. **Performance**: none. **Dependencies**: none. **Complexity**: M.
- **Regression risks**: Locale grouping and decimal separators; crypto currencies with many decimals; the "show decimals" feature flag.
- **Acceptance criteria**: No screen shows a currency code before an amount. One formatter is used by UI, widget and notifications.
- **Tests and verification**: Unit tests per locale (en-US, de-DE, hi-IN, ar) and for 0, 2, 3 and 8 decimals; goldens.
- **Related / prerequisites**: `DSN-01`, `FIN-07`.

#### DSN-05 Account and category cards without full-bleed colour
- **Priority / Category / Evidence**: P2 / Visual hierarchy / Verified (goldens)
- **Status**: **Decision recorded, readability fixed, redesign not done.** `FernAccountTile` and `FernCategoryRow` would replace the saturated account and category cards with the quiet credit-card language; the Part B brief says to keep card appearances by default, so they are not built and the choice stays with the owner. What was fixed: a solid account card used its original ink even where it could not be read (white on orange is 2.1:1). The name (20 sp, extra bold), the balance (30 sp) and the icon are large text, so `ink` keeps the original colour wherever it reaches the large-text 3:1 and otherwise uses the better of black and white. Small text (the "excluded" label, the converted balance) uses `secondaryInk`, which must reach 4.5:1 for every colour: the original secondary colour if it does, else the main ink if it does, else black or white (so a teal card keeps its white name and balance and gets black small text); the preview in the background sheet draws the name at 20 sp like the card; a test sweeps 360 hues in three saturations and four brightnesses plus greys (`AccountPaintContrastTest`), and the Accounts goldens were reviewed: only the orange card changed. Gradient, image and plain-surface cards already had a 4.5:1 guarantee (`BackgroundContrastTest`). The credit-card tile's tinted wash is still not measured.
- **Where**: `feature/accounts/.../AccountsTab.kt`, `feature/categories/.../CategoriesScreen.kt`, `feature/transactions/.../TransactionsScreen.kt` header; goldens for Accounts, Categories and the account screen.
- **Current**: Each account and category is a large block in its own saturated colour with white text, then a white panel with "INCOME THIS MONTH / EXPENSES THIS MONTH" in small capitals. The credit-card tiles on the same Accounts tab use the quiet style (neutral card, thin utilisation bar, status chip).
- **Problem**: Two visual languages on one screen. With five or six accounts the screen is a wall of colour and the balances compete with each other. Contrast depends on the colour the user picked.
- **Proposal**: Accounts use the credit-card tile language: neutral card, logo or icon chip in the account colour, name, balance as the title amount, one muted secondary line (income and expense this period, or the converted amount). The user's chosen background (solid, gradient, image) remains available and applies to a compact header band, with the existing contrast guarantee. The compact variants that already exist behind feature flags become the default density.
- **Approach**: New `FernAccountTile` and `FernCategoryRow`; reuse `AccountLogo` and `AccountBackground`. The account screen header keeps the account colour as a tinted band rather than a full-height block, so the container transform still has a coloured target.
- **User benefit**: Balances are comparable at a glance; cards and ordinary accounts look like one family.
- **Security and privacy**: none. **Performance**: fewer gradient and image draws in the list. **Dependencies**: none. **Complexity**: M.
- **Regression risks**: Users who like the colourful cards. Mitigation: account colour stays visible on the chip and band, and Appearance keeps custom backgrounds.
- **Acceptance criteria**: Accounts tab shows ordinary accounts and cards in the same tile style; text contrast is at least 4.5:1 for every preset and for a custom image background.
- **Tests and verification**: Goldens; `BackgroundContrastTest` extended to the new tile.
- **Related / prerequisites**: `DSN-01`, `DSN-02`.

#### DSN-06 Dynamic colour as a preset
- **Priority / Category / Evidence**: P2 / Theming / Verified (code): no `dynamicLightColorScheme` or `dynamicDarkColorScheme` call exists.
- **Where**: `appearance/Presets.kt`, `AppearancePreset`.
- **Proposal**: Add `AppearancePreset.System` on API 31+. Map `primary` to `Accent` and `Fab`, surface roles to `Background`, `Card`, `Elevated`, and keep the five money tokens from the Fern preset. Run the existing `Readability` checks on the result and fall back per token when contrast fails.
- **Complexity**: S. **Dependencies**: none (`material3` already has the API).
- **Regression risks**: The persisted preset name is an enum name; adding a value is backward compatible, removing one is not.
- **Status**: **Implemented in PR-10 (first step).** `AppearancePreset.System` (appended, so saved names stay valid), `SystemColors.kt`, `resolve(..., systemScheme)`. The mapping is token by token with the `Readability` rules as the fallback test (tests with hostile schemes in light, dark and AMOLED). Stored overrides are applied only while they pass the same rules (`withReadableOverrides`); an unreadable one is skipped, not deleted. A synthetic-scheme golden (`AppearanceSystemColorsPaparazziTest`, light and dark) covers it. Not verified on a device; a wallpaper change is picked up on the next composition of the theme, not live. No golden changed (no new screen state is rendered). **Audit follow-up (Part A):** verified in `ContrastAaTest`: a wallpaper whose secondary text or selected tab is too faint falls back to Fern's colour for that token only, one that reads is used, without a scheme (before Android 12) System is exactly Fern in light, dark and AMOLED, true black stays black, and on AMOLED a stored override applies only while it reads on black (the setting keeps it). Cards and sheets of every preset stay at least 1.1:1 from pure black.
- **Acceptance criteria**: Choosing "System colours" follows the wallpaper on Android 12+ and is hidden below it; money colours do not change.
- **Tests**: Unit test for the mapping with a fixed `ColorScheme`; golden with a synthetic scheme.

#### DSN-07 One set of empty, loading and error states
- **Priority / Category / Evidence**: P2 / States / Verified (goldens and code)
- **Status**: **Partly implemented in PR-10 Part A.** `FernEmptyState`, `FernErrorState` and `FernLoading` (delayed fade-in, still placeholder rows, no shimmer) in `shared/ui/core`, with goldens in light and dark. The six near-identical private empty states (Budgets, Loans, loan records, Planned payments, Transactions list, Reports "no filter") now use `FernEmptyState`; the title is a step darker than the sentence and the colours follow the palette instead of a fixed grey. **Not done:** `FernErrorState` and the placeholder rows have no screen using them yet (Part B adds them where a screen can fail or load), and `CardLoading` in the credit-card screens keeps its own spinner.
- **Where**: Empty states in Reports, Search and transaction lists are a grey icon with grey text and no action (audit item `D7`). Loading placeholders exist only for the account screen (`screenEnterSettled`, 2 call sites). Save failures show nothing (`FIN-06`).
- **Proposal**: `FernEmptyState(icon, title, body, action)`, `FernLoading` (skeleton rows for lists, the Material 3 loading indicator for short waits), `FernErrorState` and a shared inline-error pattern for forms, modelled on the credit-card form. Each empty state names the next step ("Add transaction", "Clear filters", "Set filter" already exists on Reports).
- **Complexity**: S for the components, spread over the screen PRs for adoption.
- **Acceptance criteria**: Every list screen has an empty state with a title that is darker than the body and, where one exists, an action. No screen shows a blank area while loading for more than one frame after the enter transition.
- **Tests**: Goldens for each state.
- **Related**: `FIN-06`, `INT-03`.

#### DSN-08 Layouts that survive large screens and landscape
- **Priority / Category / Evidence**: P1 once `targetSdk` is 36, P2 before / Adaptive layout / Verified (code) and documented platform behaviour
- **Where**: `AndroidManifest.xml` (`android:screenOrientation="portrait"`), `FernUI.kt` (writes `screenWidth` and `screenHeight` into `FernContext` from `BoxWithConstraints`), no use of window size classes although `material3-window-size-class` is a dependency.
- **Current**: Phone portrait only.
- **Problem**: For apps targeting API 36, Android ignores orientation, aspect-ratio and resizability restrictions on displays with a smallest width of 600 dp or more. After `PLAT-02` the app will be shown in landscape and in windows on tablets and foldables whether or not it was designed for them.
- **Proposal**: Make the app correct, not elaborate, on large screens: content column capped at about 600 dp and centred, sheets capped at 640 dp wide, the bottom bar replaced by a navigation rail at medium width and above, two-pane list and detail for Accounts and Home on expanded width as a later step.
- **Approach**: Read `WindowSizeClass` once at the root and provide it through a composition local. Replace reads of `fernContext.screenWidth` with constraints. Step 1 (with `PLAT-02`): max-width containers and rotation-safe state. Step 2 (optional, P3): rail and two panes.
- **User benefit**: Usable on tablets, foldables and in split screen.
- **Security and privacy**: none. **Performance**: none. **Dependencies**: none for step 1; `material3-adaptive` for step 2 only if two panes are built. **Complexity**: M for step 1, L for step 2.
- **Regression risks**: State lost on rotation (see `ARCH-03`); custom modals that assume full width.
- **Acceptance criteria**: On a 1280 x 800 dp emulator in landscape, every screen is readable with no clipped or stretched content, and rotating does not lose form input.
- **Tests and verification**: Goldens at 840 dp and 1280 dp widths for five core screens; emulator smoke test on a tablet profile.
- **Related / prerequisites**: `PLAT-02`, `ARCH-03`.
- **Status**: **Step 1 implemented in PR-09; step 2 (rail, two panes) not built.** `CenteredContentColumn` (`shared/ui/core`) caps the whole app, lock screen included, at 600 dp and centres it on a backdrop of the theme's colour; every screen, legacy modal and sheet measures inside it, so sheets are never wider than 600 dp and `FernUI`'s `BoxWithConstraints` (the only writer of `FernContext.screenWidth` and `screenHeight`) reports the column, not the window. The users of those two values all read them during composition under `FernUI`, so they follow a resize on the same pass. The legacy `statusBarInset`, `navigationBarInsets` and `keyboardOnlyWindowInsets` (in `temp/legacy-code` and `temp/old-design`) now read Compose's observable `WindowInsets` instead of `rootWindowInsets` at composition time, so rotation, split screen and the keyboard update them (no golden changed). The portrait lock stays on phones (it is ignored from 600 dp up on API 36). Tests: `WideWindowTest` (Robolectric: 1280 x 800 landscape and 840 x 1280 give a 600 dp column at the right offset, a phone uses the whole window). **Not done**: goldens at 840 and 1280 dp of the five core screens (the cap lives above the screens, so a Paparazzi golden of one screen would not show it), a look at every screen on a tablet or foldable, and the emulator smoke test, all of which need a device or the Paparazzi device configs per screen.

#### DSN-09 Translations and right-to-left
- **Status (PR-13)**: **Deferred by the owner** (2026-12-16): no new translations, no right-to-left pass or removal of Arabic, no coverage threshold for the 23.3 checklist; existing translations are untouched. `supportsRtl="false"` still lays Arabic out left to right.
- **Priority / Category / Evidence**: P2 / Localization / Verified (code)
- **Where**: `shared/ui/core/src/main/res/values*/strings.xml`: 901 strings in the default locale; between 436 and 484 in each of the 17 translated locales. `values-ar` exists while the manifest sets `android:supportsRtl="false"`. Lint check `MissingTranslation` is disabled in `fern.compose.gradle.kts`. 36 hard-coded English `contentDescription` strings against 14 localized ones.
- **Problem**: Every non-English user sees a half-translated app, and Arabic is laid out left to right.
- **Proposal**: (1) Decide the supported locale list; drop locales nobody maintains rather than ship them half done. (2) Set up a translation workflow (Weblate's hosted service is free for libre projects; no app dependency). (3) Enable RTL after an RTL screenshot pass, or remove Arabic until then. (4) Move hard-coded descriptions to resources.
- **Complexity**: M (mostly process). **Dependencies**: none in the app.
- **Acceptance criteria**: Each shipped locale is at least 95 percent translated or is removed; an RTL golden exists for Home, Edit transaction and Settings before `supportsRtl` is turned on.
- **Tests**: A CI check that reports translation coverage per locale; RTL goldens.

#### DSN-10 Selective glass on navigation and controls
- **Priority / Category / Evidence**: P2 / Visual polish / Approved direction, conditional. See 6.4. Build with a recorded baseline first, tiers and a "Reduce transparency" switch, and only keep a tier if its frame-time and memory cost on a low-end device is within the budget in section 23.
- **Status**: **Built in redesign Part 2 (floating bar, FAB, four lens controls), device measurements outstanding.** Tiers, fallbacks, contrast and behaviour are covered by JVM tests; frame time, jank and graphics memory per tier were **not measured** (no device in the build environment). Protocol and numbers: `docs/PERFORMANCE.md`, "Redesign Part 2". Until a low-end device run is recorded, the blur and refraction tiers are shipped as designed, not as proven within the section 23 budget; the opaque tier has the same layout and motion and is the safe fallback.

---

## 7. Screen-by-screen UI/UX improvement plan

Verdicts: **Preserve** (leave alone), **Polish** (tokens and small fixes), **Partial redesign** (same structure, new components), **Substantial redesign** (new structure).
Basis: **G** = Paparazzi golden viewed for this plan; **C** = code read only, no image available.

| Screen | Basis | Verdict | Why and what | Findings |
|---|---|---|---|---|
| App lock | C | Partial redesign | Works as a gate but shows only a fingerprint and "Unlock". Add the app mark, a clear reason line and an error state; behaviour fixes are in `SEC-01`. | `SEC-01` |
| Onboarding (splash, path, currency, accounts, categories) | C | Polish | Flow is short and already animated. One state is still named `LOGIN` although there is no login. The "Import backup file" choice already exists on the path step (`OnboardingType.kt:110`); keep it and make sure it runs the reviewed import with undo. Add a notifications explanation step (`REL-01`). | `REL-01`, `DSN-01` |
| Disclaimer | G | Polish | Four long checkboxes in a heavy typeface. Keep the content (it is a legal decision), tighten type and spacing, make the whole row the touch target. | `DSN-01` |
| Home header and summary | G | Polish | Clear hierarchy already. Apply the amount rule; keep the cashflow chip, the eye toggle and the month pill. | `DSN-04` |
| Home transaction list | G | Partial redesign | Two transactions per viewport. Move to grouped rows. | `DSN-03` |
| Quick access hub (More menu) | G | Polish | Good. Label "Auto mode" is unclear out of context: show the current theme name. The savings goal block deserves a short explanation on first use. | `DSN-01` |
| Add menu (FAB fan-out) | G | Preserve | Distinctive, has gesture shortcuts and a backdrop. Consider the Material 3 FAB menu only if it can keep the swipe shortcuts; otherwise leave it. | `MOT-05` |
| Edit transaction | C | Partial redesign | 1,030-line custom sheet plus chained modals (amount, category, account, description, date). Make the amount the hero at the top, the type a segmented control, and validation inline. Keep the fast keypad-first entry. This is the most used screen, so change it only with before and after task timing. | `INT-03`, `MOT-03` |
| Accounts tab | G | Partial redesign | Wall of colour; two styles on one screen. | `DSN-05` |
| Account / category transactions | G | Partial redesign | Full-height coloured header with two dark stat cards and two buttons. Reduce to a tinted band, one amount, a stat line, and the shared list rows. The account delete dialog gains the transfer question and counts. | `DSN-05`, `DSN-03`, `FIN-02` |
| Credit cards: tiles, details, statement, pay, add / edit | G | Preserve | The reference for the rest of the app. Small items only: in the goldens the bottom primary button sits under the system navigation bar, which may be a Paparazzi artefact; check insets on a device with three-button navigation. | `DSN-02` |
| Categories | G | Partial redesign | Saturated blocks, purple "Add category" in older goldens, back at the bottom. The compact variant behind a flag is already close to the target. | `DSN-05`, `DSN-02` |
| Budgets | C | Partial redesign | Uses the legacy battery-style bars. Move to rows with a progress bar in the `BudgetProgress` token and a clear "left / over" line. | Section 13, `NEW-08` |
| Planned payments (list and edit) | C | Partial redesign | Same card language as legacy transactions. Group by "This month", "Later" and "One-time"; show the next due date and monthly cost. | `FIN-04`, `NEW-02`, `NEW-05` |
| Loans (list and details) | G | Partial redesign | Magenta action, "X" top-right, a large blue block per loan. | `DSN-02`, `DSN-05` |
| Reports and filter | G | Partial redesign | The filter is a full-screen overlay and the default state is "No Filter". Default to the current month with all accounts, show filters as chips, and put a trend chart first. | `NEW-03`, `NEW-04` |
| Pie chart statistics | C | Polish | Custom canvas pie. Keep it; add selection animation and an accessible list equivalent (it largely exists as the category list below). | `MOT-06` |
| Balance | G (orphaned golden) / C | Substantial redesign | Sparse in the last recorded image: two numbers and a floating "X". Fold it into a net-worth view with a 6 to 12 month trend, assets and liabilities, and the "after planned payments" figure. | `NEW-03` |
| Search | G | Partial redesign | Title and description only, no filters. | `NEW-04`, `PERF-04` |
| Exchange rates | G | Partial redesign | 40 sp "Manual" and "Automatic" headings, "Sell / Buy" rows with placeholder look, no "last updated" time. | `FIN-08`, `DSN-01` |
| Settings | C | Partial redesign | One long list mixing data, appearance, privacy and about. Group into Data and backup, Appearance, Privacy and security, Notifications, Preferences, About. Several switches reuse a parameter named `lockApp` for unrelated settings (`SettingsScreen.kt:354-393`), a sign the screen grew by copying. | `SEC-01`, `NEW-01` |
| Appearance | G | Preserve | Live preview, presets, per-token colours, reset. | `DSN-06` |
| Import (backup and CSV) | C | Polish | Flow is sound. Align visuals with the credit-card screens. | `DSN-01` |
| Help and Support, Support My Work | G | Preserve | Clear and restrained. | |
| Attributions, Contributors, Releases, Advanced features | G / C | Polish | Already Material 3; they will pick up type and shape from `DSN-01`. | `DSN-01` |
| Date and time pickers | C | Polish | View-based `MaterialDatePicker` and `MaterialTimePicker` fragments shown from the Activity (`RootActivity.kt:224-284`). Replace with the Compose Material 3 pickers so they follow the palette and typography, and so the cancel listeners (three are attached when min, max and initial dates are all set) become one result. | `DSN-01` |
| Widgets | C | Partial redesign | See section 13. | `PERF-09`, `SEC-09` |
| Notifications | C | Polish | See `SEC-04`, `REL-01`. | |

Screens with no screenshot test today: Edit transaction, Settings, Budgets, Planned payments, Onboarding, Balance, Pie chart, Import, App lock. Each one that is redesigned gets a golden in the same PR (`TST-03`).

---

## 8. Motion, animation and transition strategy

### 8.1 What exists (verified in code)

| Piece | Where | State |
|---|---|---|
| Tokens: durations 150 / 250 / 300 / 200 ms, three Material easings, four springs, stagger | `motion/FernMotion.kt` | Good; 92 uses in 23 files |
| Screen transition: front screen slides 8 % and fades, back screen scales to 0.94 and dims 32 % | `FernMotion.screenTransform`, `NavigationRoot.applyPreviousScreenRecedeEffect` | Good |
| Predictive back that seeks the real transition | `NavigationRoot.PredictiveBack` (`:211-239`) | Good for plain pops; modals and screen overrides act only when the gesture commits (`:220-226`) |
| Container transform with morphing corners | `SharedTransitions.sharedContainer` | Good; two routes only (transaction row to editor, account card to account screen), 5 call sites |
| Deferred heavy content until the screen has landed | `screenEnterSettled()` | 2 call sites |
| Press feedback, haptics, reduced motion | `PressFeedback.kt`, `FernHaptics.kt`, `MotionPreferences.kt` | Good |
| Legacy springs | `springBounce*` | 30 call sites in 11 files still use them |
| Raw tweens | `tween(` | 88 call sites in 27 files, many with their own durations |
| Sheets | `FernModal` (29 call sites), `EditBottomSheet`, Material `ModalBottomSheet` (3) | Three implementations with different physics |

The architecture is right: one seekable transition state drives screens, shared bounds and the recede effect together, so everything is interruptible and reversible by construction. The work left is coverage and consolidation, not replacement.

### 8.2 Principles

1. One clock per gesture. Anything the finger drives (back, sheet drag, swipe row) uses a seekable or spring-driven value that other properties derive from; no parallel timers.
2. Springs for touch, tweens for screen changes. Already the rule in `FernMotion`; make it the only source of specs.
3. Exits are shorter than entrances (200 ms against 300 ms). Keep.
4. Nothing longer than 350 ms (`FernMotion.Duration.Max`). Keep.
5. No overshoot on money. The `bouncy` spring stays limited to selection indicators.
6. Every animation has a reduced-motion result that is a state change, not a faster animation.
7. Read animated values in layout or draw, not in composition. Already done for the main surfaces.

### 8.3 Findings

#### MOT-01 Adopt the stable shared-transition and deferred-transition APIs with the Compose upgrade
- **Priority / Category / Evidence**: P2 / Motion infrastructure / Verified (code) plus release notes
- **Where**: `NavigationRoot.kt`, `SharedTransitions.kt` (`@OptIn(ExperimentalSharedTransitionApi::class)`), Compose 1.7.8.
- **Current**: Built on the 1.7 experimental API.
- **Problem**: Shared transition APIs were promoted to stable in Compose 1.10, and 1.11 to 1.13 fixed shared-element stability issues and added deferred transitions. Staying on 1.7 means carrying workarounds (for example the hand-made corner morph registry `ContainerShapes`) and missing fixes.
- **Proposal**: After `PLAT-01`, remove the opt-ins, re-test the container transform, and evaluate whether `ContainerShapes` can be replaced by the library's shape handling for `sharedBounds`. Evaluate `DeferredAnimatedContent` for the "list appears after the screen lands" case in place of the manual `screenEnterSettled` flag.
- **Approach**: Keep `NavigationRoot`'s public surface unchanged. Change internals only where a stable API replaces custom code one for one. Keep `SharedContainerTransitionTest` and `TransitionFrames` as the safety net.
- **User benefit**: Fewer transition glitches; less custom code to maintain.
- **Security and privacy**: none. **Performance**: neutral to positive. **Dependencies**: none new. **Complexity**: M.
- **Regression risks**: Behaviour differences in seek and in overlay clipping between 1.7 and 1.13.
- **Acceptance criteria**: No `ExperimentalSharedTransitionApi` opt-in remains unless a specific experimental API is still needed, with a comment saying which. Frame-by-frame tests pass. Predictive back still scrubs screen, container and corners.
- **Tests and verification**: Existing navigation tests; manual check on a device with predictive back at slow animation scale.
- **Related / prerequisites**: `PLAT-01`.
- **Status**: **Done in PR-08, replacing nothing else.** Removed: both `@OptIn(ExperimentalSharedTransitionApi::class)` blocks. In Compose 1.13.1 the annotation class still exists but no API requires it (checked in the animation sources). The scale-to-bounds resize mode is `scaleToBounds()` now. Kept on purpose: (a) `ContainerShapes` and `MorphingCornerShape`: the library only offers `OverlayClip(shape)` with one fixed shape, so there is nothing equivalent to morph card corners into screen corners, and the clip must follow predictive back. (b) `screenEnterSettled`: `DeferredAnimatedContent` is not a "has the screen landed" signal. It belongs to `rememberDeferredTransition` and `DeferredTransitionState` (`defer()`, then `animateTo()`, with `mutableTransformSpec` for manual transforms while a gesture runs), that is, a possible replacement for the `SeekableTransitionState` predictive-back code, not for the settle flag. (c) `PredictiveBackHandler`: it is not deprecated in `activity-compose` 1.13.0, so no move to `navigationevent` was needed. Swapping the predictive-back driver for the deferred API would be a rewrite of progress, cancel and recede handling that cannot be proven equal without a device, so it is left for a separate change if wanted. Checked on the JVM: `SharedContainerTransitionTest` (renders real frames: the destination grows from its own card, a different card does not connect, no card for a new transaction, no effect outside `NavigationRoot`) and `NavigationTest` pass unchanged. **Not checked**: predictive back at slow animation scale, cancelling mid-gesture, the corner morph, and reduced motion on a device. The code for those is unchanged. One test changed: with Compose 1.13 the Robolectric test window is 470 px tall instead of 414 px, so the hub's travel is 362 px instead of 306 px, and `HubChevronTest.dragOpensAndClosesTheHub` swiped only inside the 48 px chevron, which was just over half the travel before (progress 0.127 plus projection) and just under it now (0.108; the release rule, velocity and drag distance are the same). It now drags two thirds of the window height, which is past halfway of the hub's travel whatever the window size, and asserts the same open and close.
- **Open compatibility question**: `PredictiveBackHandler` is being superseded by the Navigation Event library (`NavigationBackHandler`); it is already deprecated in Compose Multiplatform. Check its status in the `activity-compose` version chosen in `PLAT-01` and migrate in the same PR if it is deprecated there.

#### MOT-02 One source of animation specs
- **Priority / Category / Evidence**: P2 / Consistency / Verified (code)
- **Status**: **Implemented in PR-10 Part A for everything outside `temp/`.** `FernMotion.Springs.landing(stiffness)` is the one overshoot-free "settling" spring (the old `springBounce*` names delegate to it; without animations it is critically damped), `FernMotion.linear` covers the confetti, and every other `tween`, `spring`, `keyframes`, `snap` and repeat call site outside the motion package now goes through `FernMotion`. A detekt `ForbiddenImport` rule keeps it that way (excluding the motion package, `temp/` and tests). `MaterialTheme.motionScheme` is `FernMotionScheme`, built from the same values on the standard (no overshoot) base. Tests: `MotionSpecsTest`. **Done in the rebrand PR:** `IvyMotion` is now `FernMotion`, and the 22 `tween(` calls in `temp/legacy-code`, which go when their screens do.
- **Where**: `springBounce` (30 sites, 11 files), `tween(` (88 sites, 27 files), `FernMotion`.
- **Problem**: Similar elements move differently, and legacy springs do not check `MotionPreferences`.
- **Proposal**: Migrate remaining call sites to `FernMotion`. Rename `IvyMotion` to `FernMotion` (done in the rebrand PR). Align token names with Material's motion scheme (spatial and effects specs in fast, default and slow) so Material 3 components and custom components can share one scheme; set `MaterialTheme.motionScheme` to a scheme built from the same values. Use the **standard** scheme as the base, not the expressive one: the expressive scheme overshoots, which breaks principle 5.
- **Approach**: Mechanical replacement file by file; a detekt rule forbids `tween(` and `spring(` outside `shared/ui/core/.../motion` afterwards.
- **Complexity**: M. **Dependencies**: Material 3 1.4 or later for `MotionScheme` (arrives with `PLAT-01`).
- **Regression risks**: Subtle timing changes; goldens unaffected, behaviour tests may be.
- **Acceptance criteria**: Zero `springBounce` and zero raw `tween(` outside the motion package and `temp/` code scheduled for deletion.
- **Tests**: Existing UI tests; a unit test that every `FernMotion` spec returns a snap spec when reduced motion is on, where applicable.

#### MOT-03 One sheet
- **Priority / Category / Evidence**: P2 / Sheets and dialogs / Verified (code)
- **Status**: **Evaluated and tested; engine not decided.** No device, so no comparison of drag feel between `FernModal` and Material sheets, and no `FernSheet`. Findings from the code: the three Material `ModalBottomSheet`s (logo picker, background sheet, reset confirmation) do not register with `Navigation`, so `hasOpenModal()` is false while they are open (they rely on their own window's back handling; not verified on a device). Added: `SheetBackTest` runs the real `FernModal` (not the registration helper): a sheet closes on back, the last opened closes first, each back closes one, and a sheet closed out of order leaves nothing behind; Escape on a hardware keyboard closes the sheet the focus is in (`INT-07`). `Navigation.modalBackHandling` stays until the last legacy modal is gone.
- **Where**: `temp/legacy-code/.../modal/FernModal.kt` (455 lines, 29 call sites), `.../edit/core/EditBottomSheet.kt` (1,030 lines), Material `ModalBottomSheet` in `LogoPickerSheet.kt:94`, `AppearanceScreen.kt:255`, `AccountBackgroundSheet.kt:71`.
- **Current**: `FernModal` is a custom overlay with its own drag, scrim and back registration (`Navigation.registerModalBack`). Newer code uses Material sheets. Drag thresholds, scrim alpha, corner radius and keyboard handling differ.
- **Problem**: Three behaviours for one concept; legacy modals cannot preview predictive back; the legacy back-handler registry has already caused one "back is dead" bug (`PLAN.md`, A3).
- **Proposal**: A single `FernSheet` API. Decide the engine by test, not by taste: Material 3 1.5 sheets now have deterministic anchors, follow `MaterialTheme.motionScheme` and support predictive back; if they meet the drag feel of the tuned `FernModal` (1:1 tracking, flick projection, velocity hand-off), use them and delete the custom overlay. If not, keep the `FernModal` engine behind the `FernSheet` API and give it predictive-back progress.
- **Approach**: (1) Write the `FernSheet` wrapper with the `FernModal` call signature. (2) Port three representative modals (amount keypad, choose category, delete confirmation). (3) Compare on a device. (4) Port the rest; remove `Navigation.modalBackHandling` when the last legacy modal is gone.
- **User benefit**: Every sheet drags, dismisses and handles the keyboard the same way; back gesture previews sheet dismissal.
- **Security and privacy**: none. **Performance**: Material sheets use a separate window; measure open latency against the in-tree overlay. **Dependencies**: none new. **Complexity**: L.
- **Regression risks**: Keyboard and inset handling in the amount and description modals; nested modals (category picker opening over the keypad); the layering fix "sheets above the bottom bar" from PR #42.
- **Acceptance criteria**: One sheet implementation in use. `Navigation.modalBackHandling` deleted. Back gesture on an open sheet shows the dismissal preview. No modal closes out of order without releasing back.
- **Tests and verification**: `SystemBackTest` extended to sheets; Robolectric tests for nested sheets; goldens for the three ported modals.
- **Related / prerequisites**: `PLAT-01`, `MOT-02`.

#### MOT-04 Remove the last two screen-level back overrides
- **Priority / Category / Evidence**: P2 / Predictive back / Verified (code)
- **Where**: `feature/onboarding/.../OnboardingRouter.kt:57`, `feature/import-data/.../ImportViewModel.kt:54` write to `nav.onBackPressed[screen]`.
- **Problem**: A screen with an override loses the back preview (`Navigation.predictiveBackTarget` returns null).
- **Proposal**: Replace with a composable back handler scoped to the step state, and animate step changes with the existing `FernMotion.sharedAxisX`, seeked by back progress.
- **Complexity**: S. **Acceptance criteria**: `Navigation.onBackPressed` map removed. **Tests**: Robolectric back tests for onboarding and import steps.
- **Status**: **Implemented in PR-09.** `Navigation.onBackPressed` (the map) is removed, with its parts in `handlesBack` and `predictiveBackTarget`. Onboarding and the import flow use a composable `BackHandler` enabled for the steps that go back inside the screen (every onboarding step but the first, the import's instructions and result steps; loading ignores back as before), through `StepBackHandler`, which stands aside while a legacy modal is open, so back closes the modal first (it used to be taken by the step), and their toolbar arrows use `LocalBackAction`, a composition local `NavigationRoot` provides (the dispatcher), so the arrow and the gesture follow one order; the composable `backAction()` was replaced because it could not be skippable (the compose stability gate). The first step of each now has no screen override, so the screen gets the back preview and, with nothing to go back to, the system's back-to-home. **Not done**: animating the step changes with `FernMotion.sharedAxisX` seeked by back progress (the steps still change on commit); tests are `NavigationTest`, the existing `SystemBackTest` and `StepBackPriorityTest` (3: modal before step, step before leaving, arrow equals gesture); a Robolectric test per step transition is open.

#### MOT-05 More connected transitions, chosen by frequency of use
- **Priority / Category / Evidence**: P2 / Continuity / Verified (code): `containerKey()` handles only `EditTransactionScreen` and `TransactionsScreen` (`SharedTransitions.kt:518-522`).
- **Status**: **One route added.** A credit card's tile in the Accounts list grows into its details screen (`SharedKeys.creditCard`, `containerKey`, an opaque layer under the tile's translucent wash, an opaque details root). `SharedContainerTransitionTest` has three new cases (it grows; an account card or another card does not connect) and now uses the production `containerKey()` instead of a copy. **Not added, and why:** category rows and loan rows (the destination header is grey until the ViewModel loads, then pops to the colour: needs an in-memory seed first), planned payments (the editor has no background of its own and an empty first frame), budgets (a modal, no route). The Material 3 Expressive FAB menu was not evaluated. Reversal and scrubbing by predictive back were not tried on a device.
- **Proposal**: Add container transforms for, in order: credit-card tile to card details; category row to its transactions; planned payment row to its editor; budget and loan rows to their details. For the FAB: evaluate the Material 3 Expressive FAB menu as a replacement for the custom fan-out only if the three swipe shortcuts and the backdrop tap survive; otherwise keep the current one (it was a deliberate decision in the changelog).
- **Approach**: Each route is a `SharedKeys` entry, a `containerKey()` branch and two `sharedContainer` modifiers. The destination must have an opaque root and a first frame that already has its colour and title (the lesson from the account screen in `PLAN.md` B3): seed from the in-memory cache.
- **Complexity**: S per route. **Performance**: each route must hold the frame budget in section 23 during the transition.
- **Regression risks**: A destination whose first frame is empty makes the transform look broken; do not add a route until its first frame is seeded.
- **Acceptance criteria**: Each added route scrubs with predictive back and reverses mid-flight without a jump.
- **Tests**: One `SharedContainerTransitionTest` case per route.

#### MOT-06 Charts and numbers
- **Priority / Category / Evidence**: P3 / Data visualisation / Verified (code): `AnimatedAmountText` exists; `FernLineChart.kt` (695 lines) and `PieChart.kt` are custom canvas drawings.
- **Proposal**: Animate chart data changes by interpolating values (bars grow from the baseline, lines morph between series, pie slices sweep), 250 ms standard easing, no stagger longer than `FernMotion.Stagger`. Selection in the pie chart springs the slice outward a few dp and cross-fades the centre label. Under reduced motion, charts appear in their final state.
- **Approach**: Keep the canvas charts and add an `Animatable` progress per data set. If `NEW-03` needs axes, markers and scrolling that the custom charts lack, evaluate Vico (Apache-2.0, 3.4.0, `minSdk` 24, Compose-native) at that point; do not add it for animation alone.
- **Acceptance criteria**: Changing the period animates the chart from the old to the new data without a blank frame.
- **Status**: **Implemented in PR-12 (Part B) for the new trend charts; the pie chart is unchanged.** `TrendLineChart` and `TrendBarChart` (`shared/ui/core/.../chart`) keep an `Animatable` progress per data change (250 ms, `FernMotion.standard`): lines morph from the previous values, bars grow from the baseline, aligned on the latest month so 6 to 12 months keeps the recent ones in place, and a change in the middle of a change continues from where the picture is; with reduced motion the new data is shown at once (`MotionPreferences`). Selection by tap or drag, a selected-month marker, a bar chart that scrolls beyond 12 months. Accessible: a summary, "previous month" and "next month" actions, a live-region readout, and every month listed as text under the charts. The selection spring of the pie chart and the count-up of amounts are not done. Vico was evaluated and not added (see `NEW-03`). Tests: `InsightsScreenTest` (frames in between, none with reduced motion), `TrendChartMathTest`.

#### MOT-07 Launch and first content
- **Status**: **Implemented in PR-04; not yet seen on a device.** `RootActivity` uses `Theme.Fern.Starting` and `installSplashScreen()` (`core-splashscreen` 1.2.0). The splash is held until a composition has something to show: the lock screen, or (unlocked) the wipe screen or a first navigation entry. The lock state itself is published by `RootViewModel.start` only after an interrupted wipe is finished and the theme is loaded, and the splash is released from a `SideEffect`, so it goes in the frame that already shows that content. A 3-second cap prevents a permanent splash. Deviations: no custom exit cross-fade (the platform removal is used), and no extra synchronous theme cache, because the splash now waits for exactly the state the old code waited for. Limit: the splash background follows the system dark mode, so an app theme that differs from it can still show the other shade on the splash; content is never composed before the theme is known. Acceptance ("no blank frame in a 0.5x recording") is open until someone records it.
- **Priority / Category / Evidence**: P2 / Startup / Verified (code)
- **Where**: `RootActivity.onCreate`: while `appLocked == null` nothing is drawn (`when (appLocked) { null -> Unit ... }`, `:143-144`); the theme is loaded from the database before first navigation (`RootViewModel.start`, `:78-87`).
- **Problem**: Between the system splash and the first screen there is at least one empty frame whose length depends on a database read. No `core-splashscreen` use was found.
- **Proposal**: Use the platform splash screen API (via `androidx.core:core-splashscreen`) with a keep-on-screen condition until the lock state and theme are known, then cross-fade to content. Cache the theme and lock flag in a small synchronous store read (they are already in SharedPreferences and DataStore) so the wait is short.
- **Complexity**: S. **Dependencies**: `androidx.core:core-splashscreen` (AndroidX, Apache-2.0, small).
- **Acceptance criteria**: No blank frame between splash and first content in a screen recording at 0.5x; no flash of the wrong theme.
- **Tests**: Macrobenchmark startup trace (`PERF-07`); manual recording.

### 8.4 Motion map

| Moment | Motion | Status |
|---|---|---|
| App launch | System splash, then fade to content | `MOT-07` |
| Push / pop screen | Slide 8 % and fade in front, recede behind; back seeks it | Exists |
| Card to detail | Container transform with corner morph | Exists for 2 routes; `MOT-05` |
| Tab switch | Fade-through 250 ms | Exists |
| Sheet open / drag / close | One spring-driven value for sheet, scrim and actions | Exists in `FernModal`; `MOT-03` unifies |
| Dialog | Scale 0.96 to 1 and fade, 150 ms; exit fade 100 ms | To define in `FernDialog` with `MOT-03` |
| FAB menu | Backdrop fades in place, actions fan out from the FAB | Exists |
| List insert / remove / reorder | `animateItem()` | 2 call sites in 1 file; extend to every lazy list with stable keys |
| Row swipe | 1:1 tracking, haptic at threshold, spring back | Exists on Home; extend with `DSN-03` |
| Amount change | Count to new value, tabular figures | Exists |
| Search field | Expands from the pill in the hub to the search screen (shared bounds) | New, with `NEW-04` |
| Theme change | Cross-fade root 250 ms | Open (`D6`); do it at the root with one `Crossfade` keyed on the palette |
| Loading to content | Skeleton cross-fades to content, no layout jump (fixed heights) | `DSN-07` |
| Reduced motion | State changes without movement | Exists; keep checking in new code |

---

## 9. Interaction and micro-interaction strategy

Fern already follows the right model: respond on press, track the finger, haptics only at commitment points. The findings below are gaps.

#### INT-01 Feedback for every save, including failure
- **Status**: **Implemented in PR-02, with toasts.** Transaction, planned-payment and loan-delete paths no longer swallow errors: a failure is logged with Timber, the form stays as it was (planned-payment delete included), and the existing `Toaster` says "Couldn't save. Nothing was changed; please try again." (or "Couldn't delete"); the screen closes, and the widget refreshes, only after a commit. Missing amount or schedule is said with a toast. Deviation: no `SaveResult` type or snackbar with Retry; the form staying open is the retry, and the snackbar is a design-system change better done with `INT-03`. CSV export reports a failed write instead of sharing an empty file.
- **Priority / Category / Evidence**: P1 / Feedback and error recovery / Verified (code)
- **Where**: `EditTransactionViewModel.saveInternal` (`:756-813`, `catch (e: Exception) { e.printStackTrace() }` at `:810-812`); `EditPlannedViewModel.save` (`:420-453`, same pattern at `:450-452`); 27 `printStackTrace()` calls in 18 files.
- **Problem**: If saving throws, the screen stays as it was with no message. This is the interaction side of `FIN-06`.
- **Proposal**: A save has three visible outcomes: success (haptic, close, row glow, which exist), validation error (inline message on the field, error haptic, form stays), and failure (snackbar "Couldn't save. Nothing was changed." with Retry).
- **Approach**: ViewModels return a `SaveResult`; screens render it. Reuse `UndoSnackbarHost` styling for the failure snackbar.
- **Complexity**: M. **Acceptance criteria**: No `printStackTrace()` in a save path; a forced repository failure in a test produces the failure UI.
- **Tests**: ViewModel tests with a throwing fake repository; Robolectric test for the snackbar.
- **Related**: `FIN-06`.

#### INT-02 Undo instead of confirmation, consistently
- **Priority / Category / Evidence**: P2 / Deletion / Verified (code): undo exists for transaction delete only.
- **Proposal**: Immediate action with Undo for: skip a planned payment, delete a loan record, delete a tag, delete a budget, remove a statement override. Keep a confirmation, with the consequences spelled out and counted ("Deletes 214 transactions and 3 planned payments"), for: delete account, delete category, delete loan, close or delete a card, delete all data, undo import. Delete account is more than a confirmation: when the account has transfers with other accounts, it asks what to do with them (`FIN-02`).
- **Approach**: Each undoable delete uses the `deleteByIdRestorable` pattern inside a DB transaction (`FIN-05`).
- **Complexity**: M. **Acceptance criteria**: Each listed action has a working Undo that restores the exact rows, verified by a repository test.
- **Status**: **Skipping a planned payment done in PR-07**; delete a loan record, delete a tag, delete a budget and remove a statement override are still open. `PlannedPaymentsLogic` (every skip: Home, Reports, account and category lists, the notification button) soft-deletes a recurring occurrence, or deletes a one-time payment and its rule, in the pay-or-skip transaction, then shows "Planned payment skipped" with Undo through the app-wide `UndoController`. Undo restores the exact stored row (and the one-time rule) in one transaction, does nothing for a row that is back already or whose rule was deleted meanwhile, makes no duplicate when a top-up ran in between (the skipped row covers its occurrence), and a wipe invalidates it. Tests: `SkipWithUndoRoomTest`.

#### INT-03 Inline validation in the legacy editors
- **Priority / Category / Evidence**: P2 / Forms / Verified (code and golden): the credit-card form shows field errors; the transaction, planned payment, loan and budget editors disable or ignore save without saying why.
- **Status**: **Partly implemented in PR-10 Part B.** The budget, loan and loan-record editors keep Save enabled; tapping it with something missing shows a message under each such field ("Enter a name", "Choose an account", "Enter an amount"), focuses the name or opens the amount keypad for the first one, plays the error haptic and saves nothing; the messages disappear as the fields are fixed. The rules are the pure `FormValidators` (`shared/domain`, `FormValidatorsTest`; an amount must be finite and greater than zero, so NaN and both infinities are rejected), the message is `FernFieldError`, and `InlineValidationTest` drives the real budget editor. **Not done:** the transaction and planned-payment editors still use toasts (their validation is inside the ViewModels and depends on exchange-rate state), and scroll-into-view (these modals are short).
- **Proposal**: Field-level messages ("Enter an amount", "Choose a destination account", "From and To must differ"), the first invalid field scrolls into view and takes focus, Save stays enabled so tapping it explains what is missing.
- **Complexity**: M. **Tests**: validator unit tests modelled on `CardFormValidatorTest`.

#### INT-04 No double submits, no stale results
- **Status**: **Save guards implemented in PR-02** (search is not in PR-02). The transaction editor serialises saves with a `Mutex` and ignores taps while a closing save or a duplicate runs; the planned-payment editor does the same; loan delete ignores a second tap. Pay and skip are idempotent at the database: a row already paid, skipped or deleted is left alone (a double tap or a stale list), tested on real Room.
- **Priority / Category / Evidence**: P2 / Robustness / Verified (code) for search; Inferred for saves
- **Where**: `SearchViewModel.search` launches a new coroutine per keystroke without cancelling the previous one (`:65-89`). Save paths launch on `viewModelScope` per tap.
- **Problem**: An older, slower search can overwrite a newer result. Two quick taps on Save can start two saves (same id, so an upsert, but loan and tag side effects run twice).
- **Proposal**: Keep one `Job` per action: cancel-and-replace for search (with a 150 ms debounce), ignore-while-running for save, pay, skip and import.
- **Complexity**: S. **Tests**: coroutine tests with a controlled dispatcher.

#### INT-05 Gesture discoverability and conflicts
- **Priority / Category / Evidence**: P2 / Gestures / Verified (code) for the gestures; conflicts Inferred
- **Status**: **Partly implemented in PR-10 Part B.** `ignoreSwipesFromEdges` consumes sideways movement of a touch that starts in the system-gesture strip (`WindowInsets.systemGestures`), so row swipe-to-edit and delete do not compete with the system back gesture. The direction is decided once, when the touch first moves past the touch slop, by which axis moved more: a mostly sideways drag from the strip is consumed, a vertical or diagonal one is a scroll and is never touched, and taps are untouched. `EdgeSwipeGuardTest` covers the left strip (edit) and the right strip (delete callbacks), mostly sideways diagonals, vertical and mostly vertical drags that must still scroll the list and consume nothing, swipes inside the row, and taps in both strips; the first version consumed any drag that drifted sideways and the new diagonal test fails against it. **Not done:** the one-time hint for row swipes (needs a stored flag and a decision on the wording), and a check on a real gesture-navigation device.
- **Current**: Home has swipe-to-edit and swipe-to-delete on rows, month swipe on the period pill, pull down to open the hub, swipe shortcuts on the FAB, and the system back gesture from both edges.
- **Risk**: Row swipe from the left edge competes with predictive back; pull-down competes with list overscroll.
- **Proposal**: Row swipes start only outside the system gesture inset (`WindowInsets.systemGestures`). Each hidden gesture has a visible equivalent (they do today; keep it a rule). Show a one-time hint for row swipes the first time a list has five or more rows.
- **Complexity**: S. **Verification**: device test on gesture navigation; cannot be verified statically.

#### INT-06 Haptics budget
- **Priority / Category / Evidence**: P3 / Haptics / Verified (code): `FernHaptics` is used in 9 files.
- **Rule**: Haptics on: toggle, threshold crossed in a drag, save succeeded, action refused, value stepped. Never on: scroll, navigation, plain button taps, list item appearance. Add the success haptic to "payment recorded" and "import finished"; add the error haptic to refused forms. Nothing else.

#### INT-07 Keyboard and insets
- **Priority / Category / Evidence**: P2 / Keyboard / Verified (audit note A14, code)
- **Status**: **Partly implemented in PR-10 Part B.** `ImeSpacer` (frame-by-frame `WindowInsets.ime`) replaces the 200 ms tween chasing the keyboard in Search and the currency picker; `FernModal` already followed it per frame. `dismissOnEscape` closes a sheet from a hardware keyboard (`KeyboardInputTest`). **Not done:** a single `fernImePadding` for every screen (the credit-card screens use `imePadding`, the editors the legacy readers), the IME-action audit of every field, and Enter as Save (it would break new lines in note fields; it needs per-field handling).
- **Where**: `FernModal` and `EditBottomSheet` read IME insets in layout; Search and the currency picker still animate insets with a 200 ms tween. Manifest sets `adjustResize|stateAlwaysHidden`.
- **Proposal**: One `Modifier.fernImePadding()` used by every screen and sheet; IME actions wired on every field (Next moves focus, Done saves or closes); numeric fields open the numeric keyboard; hardware keyboard Enter and Escape behave like Save and Back.
- **Complexity**: S. **Tests**: Robolectric IME inset tests where practical; device check.

#### INT-08 Selection and long-press
- **Priority / Category / Evidence**: P2 / Contextual actions / Proposal
- **Current**: No multi-select anywhere. Long-press is used on the Home balance.
- **Proposal**: Long-press on a transaction row enters selection mode (checkmarks, a contextual top bar with count and total, actions: change category, change account, delete, with Undo). This is the interaction for `NEW-06`.
- **Complexity**: M. **Related**: `NEW-06`, `DSN-03`.
- **Status**: **Implemented in PR-12 (Part C)**, see `NEW-06`: long-press on a row starts a selection in Search, Reports and the account and category screens; checkmarks, a contextual bar with the count and total, change category, account and tags, delete, one Undo. Home's list is not wired yet.

---

## 10. Iconography and visual asset strategy

### 10.1 Inventory (verified by listing `shared/ui/core/src/main/res/drawable`)

| Family | Count | Used for | Source and licence |
|---|---|---|---|
| `ic_vue_*` | 416 | Category and account icons the user can pick: the 305 stored IDs plus 111 new `ic_vue_tabler_*`, in 19 categories together with the 74 first-section `ic_custom_*` icons (490 icons) | 414 Tabler Icons outlines (MIT), the CSS-Next logo (a Simple Icons glyph, CC0) and one coin logo (Ethereum Classic, CC BY 4.0); Iconsax before PR-16. Verdict and evidence per icon: `ICON_LICENSES.md`, `scripts/icons/picker_icons.tsv` |
| `ic_custom_*_s / _m / _l` | 238 (about 79 icons in 3 sizes) | Older Ivy category icons | Inherited from Ivy Wallet with the code |
| Other `ic_*` | about 146 | App chrome: back, add, delete, calendar, filter, settings | Ivy Wallet, mixed styles |
| `home_more_menu_*` | 11 | Hub tiles | Ivy Wallet |
| `logo_*` | 16 (plus 8 `ic_logo_*`) | Glyphs of the account logo registry (48 logos, shown in the one icon and logo picker) | Simple Icons, CC0 data; trademarks of their owners (`LOGO_LICENSES.md`); the 8 generic ones are Material Symbols and are not offered again where the picker has the icon |
| `fern_icon_*`, launcher | 8 plus mipmaps | App icons (Fern, Mono, Graphite, Midnight) and themed icon | Fern |
| PNG illustrations | 12 files, about 1.6 MB | Onboarding, import guides, donate | Ivy Wallet |
| `material-icons-extended` | 18 references in code | Newer screens | Google, Apache-2.0 |

Three icon families with different stroke weights and corner styles are visible side by side, for example hub tiles next to Material arrows on the credit-card screens.

### 10.2 Strategy

Split icons by role, because the roles have different constraints:

1. **User-chosen icons (categories, accounts, loans)** are data. Their resource names are stored in the database (`icon` columns in `accounts`, `categories`, `loans`, `tags`). They cannot be renamed or removed without a data migration. Keep the set and its names (`docs/compat/icon-ids.txt`); PR-16 replaced the artwork behind the 305 IDs and added icons under new IDs, see 10.3.
2. **App chrome icons** (about 150) are not data. Standardize them on one family.
3. **Brand marks** (account logos) stay on the documented Simple Icons rule; the picker's brand and coin icons ship only where the owner licenses them (10.3).
4. **App icons** stay.

### 10.3 The icon and logo picker (PR-16)

- **One picker.** The category, loan and account editors open the same picker (`ChooseIconModal.kt`). It lists 490 icons in 19 categories (Banking & Payments, Income & Expenses, Savings & Investments, Loans & Insurance, Food & Groceries, Shopping, Transport & Vehicles, Travel, Home & Utilities, Health & Fitness, Education, Entertainment & Gaming, Subscriptions & Services, Business & Technology, Family & Pets, Gifts & Donations, Brands & Apps, Cryptocurrency, Others). The account editor adds the registry's logos to the same categories, the account's initials and a custom image, first in the list; it has one entry point (the icon bubble next to the name) where it had an icon row and a logo sheet. The generic logos (a wallet, a bank, a card ...) are not offered again: the picker has those icons, and their keys still resolve.
- **Search.** A round button at the bottom end grows into a bar above the keyboard. It is offline, matches names, categories, brands, coins and synonyms in any script (Latin accents are ignored, other scripts are kept) and the words the app already has in the user's language, ranks exact before prefix before partial, and puts the best match next to the bar. Picking a result closes the search, hides the keyboard and shows Save. The categories keep their scroll position. The picker draws above the editor that opened it (`FernModal` layer), which is what made the button unusable from the editors before.
- **Custom image.** Chosen with the system Photo Picker (no storage permission), imported by `AccountMediaStore` (decoded, scaled to at most 256 px, written as a PNG: shape, colours and transparency kept), previewed, replaced or removed; the editor deletes imports it does not keep and backups carry the file as before.
- **Licences.** An icon, logo or coin ships as artwork only where its owner licenses or expressly permits it; a missing licence or guideline is not permission, and every fallback row names the page that was checked (`picker_icons.tsv`, `ICON_LICENSES.md`). The generator and `test_picker_icon_sources.py` enforce it.
- **Before and after** of every icon, by category: `docs/icon-picker/`.

### 10.4 Account and credit card appearance (PR-16)

- **Three choices on the account editor.** `[ Icon ] [ Icon background ] [ Card background ]`, equal-width boxes with a preview and a label (`AppearanceBoxes.kt`). *Icon* opens the one picker of 10.3. *Icon background* opens the account colours the editor always offered (the 51 presets of `FernColorPicker`; **the editor never had a custom-colour picker, and none was added**). *Card background* opens the gallery of 10.5 and, under it, the custom gradient and image the editor already had. The "Select a color" strip and the Background row are gone; the icon beside the name stays and updates live. A card that followed the account colour (the old default) keeps its colour when the icon background changes, so each box changes only itself.
- **Credit card editor.** Card name, one compact issuing-bank field (opens a searchable sheet), currency, credit limit, last four and network, billing, opening balance, the two design boxes `[ Icon ] [ Card background ]`, preferences; Save and Cancel at the bottom. "Credit limit" has no "(optional)" label; it is still optional, an empty limit stays empty and is never saved as zero (`CardFormValidator`, unchanged). The currency is chosen from the same searchable list as the account editor and shows the code and the currency's name in the device's language; it stays locked while the card has transactions. Every other field, validation and calculation is unchanged. The card's icon and background are saved in its account's appearance (no change to the `credit_cards` table); the legacy `CardAppearance` is kept, and the six classic looks are the first category of the gallery.
- **The + of Accounts.** Opens a sheet with "Add account" and "Add credit card" (`AddAccountSheet.kt`); each goes to the flow it always had (the account modal, `EditCreditCardScreen`). The sheet closes on a tap outside, on back and by dragging.
- **Bank selector.** `BankSelectorSheet` opens on 12 banks for the device's country (its region's, or a few large markets, where the catalogue has none), searches name, abbreviation, alias and country (accents and case ignored, best match first), and "Browse all by country" lists everything under its country, the device's first and then its region's, in a lazy list that scrolls on its own. Choosing a bank sets its logo as the card's icon unless the user chose the icon themselves; it never locks it.

### 10.5 Worldwide bank catalogue and card designs (PR-16)

- **Banks.** 459 entries beyond the 48 of the first registry (507 in all), in 61 countries over all seven regions of the brief (`BankTable.kt`). The Indian list of the brief is complete. 14 were added to the first 445 to keep the card catalogue whole: ten Indian banks of `card_catalogue.json` that the new selector did not reach, and the Indian arms of HSBC, Citibank, Standard Chartered and DBS. **Real artwork: 16 single-colour glyphs (bundled earlier) and no original-colour logo**; the other 491 show the pictogram of their kind on a badge colour (approximate, not checked against brand guidelines). What was read for each owner, and what it said, is `scripts/logos/bank_logo_audit.tsv` and `LOGO_LICENSES.md`; `LogoArt.Original` (own colours, untinted, on white) is ready for the first logo whose owner grants it. Everything is bundled and offline.
- **Which bank is which.** The selector's entries are tied to the card catalogue by `BankLinks`, one explicit row per catalogue bank, never by name or abbreviation: "SCB" is Standard Chartered and Siam Commercial Bank, "BCP" a bank in Peru and one in Portugal, "TD Bank", "CS", "KB", "MoMo" and "Airtel Money" are shared the same way. A bank without a link is saved as a custom bank under its name, with its logo; reopening a card shows the same bank and products. `BankLinksTest`, `BankCatalogTest` (the shared names are listed and must stay exactly those) and `CreditCardEditorFlowTest` (real touches, real database) check it.
- **Searchable in the picker, not listed.** The picker lists the first 48 as before; the other 459 are found by search only (name, abbreviation, alias, country), so the categories do not grow by hundreds of entries.
- **Card designs.** 59 designs in 15 categories (the six classic looks, minimal solids, matte and graphite, ivory and cream, emerald and forest, midnight and navy, burgundy, violet and lavender, gold/silver/platinum-inspired, geometric, waves and curves, fine lines, topographic, frosted and textured, AMOLED), drawn with paths and gradients (`CardDesignPainter.kt`; no bitmaps, nothing animates, one cached draw per size). Ink contrast is at least 4.5:1 on every colour (a test checks all of them; the six classic looks keep the colours and the 4.47:1 they always had). A design is stored as its id in a new nullable column `accounts.backgroundDesign` (migration 134 to 135, additive, null for every existing row), beside the gradient colours it was made from, so an older reader still shows a gradient. Backups carry the field and old backups lack it.

#### ICO-01 One family for app chrome: Material Symbols Rounded
- **Priority / Category / Evidence**: P2 / Iconography / Verified (inventory)
- **Status**: **Partly implemented in PR-10 Part A.** All uses of `material-icons-extended` are replaced by Material Symbols Rounded (weight 500) vector drawables checked into `shared/ui/core` (`ic_chrome_*` for back, forward, open-in-new, search, check, copy, error; filled `ic_logo_*` for the eight generic account logos), and the dependency is removed (`LOGO_LICENSES.md` and `ICON_LICENSES.md` updated). The old "card" generic logo icon has no Symbols twin and is now "contactless". **Corrected in Part B:** only 12 of the 305 `ic_vue_*` drawables were chrome (Settings rows, Home menu cards, theme switcher, Help and Support, category sort); they are now `ic_chrome_*` Material Symbols. The other 293 are the category and account icon picker's artwork (`ChooseIconModal`), stored by name in users' data, so they stay. Chrome no longer mixes families on the screens that were checked; the plan's "chrome from `ic_vue_*`" premise was wrong.
- **Proposal**: Replace chrome icons with Material Symbols, Rounded style, weight 500, optical size 24, as vector drawables checked into `shared/ui/core`. Use the filled variant for the selected state of navigation items and the outlined variant otherwise.
- **Why Material Symbols and not Lucide, Phosphor or Tabler**: all four are legally usable (Apache-2.0, ISC, MIT, MIT). Material Symbols wins on fit: the Rounded style matches Fern's rounded shapes, it has fill and weight axes for selected states, Material 3 components already use it, and the newer Fern screens already use Material icons. A second outside family would recreate the mixing problem.
- **Approach**: List chrome icons from usages (not from the drawable folder), map each to a symbol, export SVG to vector drawable, replace references, delete the old files. Then remove the `material-icons-extended` dependency by copying the handful of icons in use as drawables or `ImageVector`s.
- **User benefit**: Consistent stroke and size. **Performance**: fewer resources; build time drops without `material-icons-extended` (R8 already removes unused icons from the APK, so the APK gain is small).
- **Dependencies**: none (assets only). **Complexity**: M.
- **Regression risks**: A chrome icon that is also offered in the category picker must not be deleted; the usage list decides.
- **Acceptance criteria**: No screen mixes families for chrome. `material-icons-extended` removed. Attributions updated.
- **Tests**: Goldens; lint unused-resources check passes.

#### ICO-02 One vector per category icon instead of three sizes
- **Priority / Category / Evidence**: P3 / Asset size / Verified (inventory): `ic_custom_*` exists in `_s`, `_m`, `_l`.
- **Proposal**: Vectors scale; keep one size and draw it at the size needed, if the three files are the same drawing. Check a sample first: if the small versions were redrawn with simpler shapes, keep them.
- **Constraint**: The stored names include the size suffix in some call sites; keep name resolution backward compatible.
- **Complexity**: S after the check. **Gain**: up to about 160 fewer files.

#### ICO-03 Confirm the Iconsax licence
- **Priority / Category / Evidence**: P2 / Licensing / Resolved
- **Status**: **Resolved in PR-16 by replacement.** The 305 `ic_vue_*` files keep their IDs and now hold Tabler Icons outlines (MIT); five brand or coin logos ship where their owner licenses them (Android, CSS, HTML5, JavaScript, Ethereum Classic) and every other brand or coin is a pictogram. Sources, licences and the evidence per file are in `ICON_LICENSES.md` (generator `scripts/icons/replace_picker_icons.py`). No Iconsax artwork is left.
- **Where**: `feature/attributions/.../AttributionsProvider.kt:16` credits Iconsax with a link; no licence text is in the repository.
- **Action**: Record the licence under which the 305 `ic_vue_*` icons are distributed in a new `ICON_LICENSES.md`, next to `LOGO_LICENSES.md`. If the terms are not compatible with redistribution in a GPL-3.0 app, plan a like-for-like replacement that keeps the resource names. This plan does not assert a problem; it asserts that the answer is not written down.

#### ICO-04 Descriptions
- **Priority / Category / Evidence**: P2 / Accessibility / Verified (code): 36 hard-coded English `contentDescription` values (for example `"unlock icon"` in `AppLockedScreen.kt`), 14 from resources, 23 explicit `null`.
- **Status**: **Implemented in PR-10 Part A for hard-coded text.** Typed-in English descriptions are now string resources or `null` (decorative): back, close, dismiss, duplicate, reorder, previous/next, the app logo, the statement-day chips and the credit-card loading state; the lock-screen fingerprint and the illustrations are decorative. A CI test (`test_content_descriptions.py`) fails on any new literal. "GitHub" stays (a brand name). **Not done:** the audit of the 23 explicit `null`s and merged row semantics, and the Robolectric accessibility check (`TST-05`).
- **Proposal**: Decorative icons get `null`. Icons that are the only label of a control get a localized description of the action ("Delete", not "trash icon"). Icons next to a text label get `null` and the row gets merged semantics.
- **Complexity**: S. **Tests**: an accessibility check in Robolectric tests (`TST-05`).

#### ICO-05 A few animated icons
- **Priority / Category / Evidence**: P3 / Motion / Proposal
- **Proposal**: Animated vector drawables for four state changes where the icon is the state: eye open / closed (hide balance), expand / collapse chevron, play / pause of a recurring rule, checkmark on save. Each 150 ms. No Lottie: it adds a dependency and a JSON runtime for what four small AVDs do.

#### ICO-06 Illustrations and empty states
- **Priority / Category / Evidence**: P3 / Assets / Verified (inventory)
- **Proposal**: Convert the three onboarding PNGs (about 1 MB together) to WebP or redraw as vectors in the Fern palette. Remove unused third-party app logos from import guides if those import paths are gone (`fortune_city_app_logo.png`, `one_money_logo.png` and similar; confirm by usage). Empty states use a single-colour Material Symbol at 48 dp in `TextSecondary`, not bespoke art.

#### ICO-07 Notification, tile and widget icons
- **Priority / Category / Evidence**: P3 / Platform assets / Verified (code): `ic_tile_fern`, `ic_notification`.
- **Proposal**: Keep. Check the notification small icon is a single-colour silhouette on Android 9 to 16, and give the Quick Settings tile a subtitle and an active state where the platform supports it.

---

## 11. Performance optimization strategy

Nothing in this section was measured. No device, emulator or build was available, and the repository has no benchmark module. Each item states the mechanism and how to measure it. Build the measurement first (`PERF-07`), then change code.

### 11.1 Budgets to hold (proposed acceptance targets)

Reference devices: one low-end (for example a 2019 to 2020 phone with 3 to 4 GB RAM on Android 10 or 11) and one current mid-range phone at 120 Hz. Reference data set: 10 accounts, 30 categories, 20,000 transactions over five years, three currencies, 20 planned payment rules. A seed script for this data set is part of `PERF-07`.

| Metric | Target on the low-end device | How measured |
|---|---|---|
| Cold start to first frame | under 800 ms median | Macrobenchmark `StartupTimingMetric`, compilation mode `Partial` (baseline profile) |
| Cold start to Home list fully drawn | under 1,500 ms median | `reportFullyDrawn()` after the first history load, `timeToFullDisplayMs` |
| Home scroll | 99th percentile frame time under 2x the frame interval; under 1 % janky frames | Macrobenchmark `FrameTimingMetric` |
| Open account screen (container transform) | no frame over 2x the interval during the transition | `FrameTimingMetric` around the click |
| Save a transaction and return to Home | under 300 ms from tap to updated balance | `TraceSectionMetric` on a custom trace section |
| Home reload (data layer only) | under 150 ms for the reference data set | Microbenchmark or instrumented timing of the load pipeline |
| Search | results under 200 ms after the last keystroke | Custom trace section |
| Release APK size | no growth from the current release without a stated reason | CI step that records the size |

The numbers are starting points to be revised after the first real measurement, not claims about the current app.

### 11.2 Findings

#### PERF-01 The startup provider is removed, so baseline profiles are not installed on sideloaded builds
- **Status**: **Implemented in PR-04.** The manifest now merges into `androidx.startup.InitializationProvider` and removes only `androidx.work.WorkManagerInitializer` (`FernAndroidApp` stays the `Configuration.Provider` with `HiltWorkerFactory`); `androidx.profileinstaller:profileinstaller` 1.4.1 is an explicit dependency. Verified on the built release APK: the merged manifest has the provider with `ProfileInstallerInitializer` and no `WorkManagerInitializer`; the APK built from `main` has no provider at all, which confirms the finding. `check_apk_policy.py` has a `startup` rule (`apk-policy.json`: required `ProfileInstallerInitializer`, forbidden `WorkManagerInitializer` and the debug-only `JankLogging`) with four tests, and it fails the pre-PR APK. The provider now also starts `EmojiCompatInitializer`, `ProcessLifecycleInitializer` and OkHttp's `PlatformInitializer` (see `docs/PERFORMANCE.md`). **Not verified**: `dumpsys package dexopt` on a sideloaded build and a running `HiltWorker` (no device); the startup gain is unmeasured.
- **Priority / Category / Evidence**: P1 / Startup / Verified (code); effect needs measurement
- **Where**: `app/src/main/AndroidManifest.xml:118-122`: `<provider android:name="androidx.startup.InitializationProvider" ... tools:node="remove" />` with the comment "It fixes HiltWorker injection for newer WorkManager versions". `app/src/main/baseline-prof.txt:1-8` says "profileinstaller (already pulled in by Compose) installs it".
- **Current**: The whole App Startup provider is removed from the merged manifest to stop WorkManager's default initializer (the app supplies its own `Configuration.Provider` in `FernAndroidApp`).
- **Problem**: `ProfileInstallerInitializer` runs through that same provider. With the provider gone, nothing installs the baseline profile after an install that does not come with a cloud profile, which is every GitHub release and every F-Droid style install. That covers the app's own 38-line profile and the profiles shipped inside Compose and other AndroidX libraries. Any other library initializer that relies on App Startup (for example `ProcessLifecycleInitializer`, `EmojiCompatInitializer`) is disabled too. The profile comment in the repository assumes the opposite.
- **Proposal**: Remove only WorkManager's initializer.
- **Approach**: Replace the block with the documented form:

  ```xml
  <provider
      android:name="androidx.startup.InitializationProvider"
      android:authorities="${applicationId}.androidx-startup"
      android:exported="false"
      tools:node="merge">
      <meta-data
          android:name="androidx.work.WorkManagerInitializer"
          android:value="androidx.startup"
          tools:node="remove" />
  </provider>
  ```

  Then confirm in the merged release manifest that `ProfileInstallerInitializer` is present, and add `androidx.profileinstaller` as an explicit dependency so it does not depend on a transitive one.
- **User benefit**: Faster cold start and less jank in the first sessions after install or update, on the distribution channel the project actually uses.
- **Security and privacy**: none (the provider is not exported). Update `.github/apk-policy.json` if the provider appears in its component list.
- **Performance**: this is the point; Android's documentation reports roughly 30 % faster code execution from first launch with baseline profiles. Fern's own gain must be measured.
- **Dependencies**: `androidx.profileinstaller:profileinstaller` (AndroidX, Apache-2.0, already transitive). **Complexity**: S.
- **Regression risks**: `HiltWorker` injection must still work; the existing emulator job that exercises WorkManager covers it. Other initializers start running again; check startup time does not regress.
- **Acceptance criteria**: Merged manifest contains `InitializationProvider` with `ProfileInstallerInitializer` and without `WorkManagerInitializer`. `adb shell dumpsys package dexopt` (or the `ProfileVerifier` API in a debug screen) reports a compiled profile after first launch plus background dexopt on a sideloaded release build. Workers still get injected dependencies.
- **Tests and verification**: Add a check to `scripts/ci/check_apk_policy.py` for the initializer meta-data. Macrobenchmark startup with `CompilationMode.None` against `Partial`.
- **Related / prerequisites**: `PERF-07`.

#### PERF-02 No table has an index
- **Status**: **Implemented in PR-05.** One additive migration 132 to 133 (`Migration132to133_Indexes`) creates ten indexes, matching `@Entity(indices)`: transactions (accountId, dateTime), (toAccountId, dateTime), (categoryId, dateTime), (dateTime), (dueDate), (recurringRuleId), (loanId), (loanRecordId); tags_association (associatedId); loan_records (loanId). Not added: `planned_payment_rules(accountId)` (one UPDATE on account deletion, over tens of rows), indexes on `isDeleted` (no selectivity), anything for `title LIKE` (a substring match can't use one), and foreign keys. `QueryPlanRoomTest` (Robolectric, real SQLite) checks that ten hot DAO queries use their index; `Migration132to133SchemaTest` checks the SQL against `133.json`; `FernRoomDatabaseMigrationTest` runs 132 to 133 on an empty and a populated database (a dangling transfer and both kinds of rate kept unchanged) and 125 to 133 with data. JVM timings are in `docs/PERFORMANCE.md` (for example the Home month query 5 to 7 ms to about 2 ms; a backup import of a 20,000-transaction wallet 126 to 224 ms, once). Dropping the three sparse indexes would save about 30 ms of that import and make planned-payment and loan lookups 4 to 6 times slower, so all ten stay; no device measurement yet.
- **Priority / Category / Evidence**: P1 / Database / Verified (code); effect needs measurement
- **Where**: `shared/data/core/schemas/com.fernwallet.data.db.FernRoomDatabase/132.json`: every entity has `indices: []` and no foreign keys. `TransactionDao` has 34 queries, most of them filtering on `accountId`, `toAccountId`, `categoryId`, `dateTime`, `dueDate`, `recurringRuleId`, `loanId`, `loanRecordId`.
- **Problem**: Each of those queries scans the whole `transactions` table and then sorts. Home runs two per account for the period and two per account for all time on every reload. Cost grows linearly with history for every query.
- **Proposal**: Add indexes in one additive migration (132 to 133).
- **Approach**: Indexes, chosen from the `WHERE` and `ORDER BY` clauses in the DAOs:
  - `transactions(accountId, dateTime)`
  - `transactions(toAccountId, dateTime)`
  - `transactions(categoryId, dateTime)`
  - `transactions(dateTime)`
  - `transactions(dueDate)`
  - `transactions(recurringRuleId)`
  - `transactions(loanId)`, `transactions(loanRecordId)`
  - `tags_association(associatedId)`
  - `loan_records(loanId)`, `planned_payment_rules(accountId)`

  Declare them with `@Entity(indices = [...])` and write the migration by hand with `CREATE INDEX IF NOT EXISTS`, so the generated schema and the migrated schema match. Use `EXPLAIN QUERY PLAN` in an instrumented test to confirm each hot query uses an index. Do not add foreign keys in this step or later: existing databases can contain dangling references (`FIN-02`), they stay until the user answers the one-time prompt, and the migration would fail.
- **User benefit**: Home, account screens and reports stay fast as history grows.
- **Security and privacy**: none. **Performance**: faster reads; slightly slower inserts and a larger file (each index stores the key plus row id). Bulk import must still meet its current time; measure it.
- **Dependencies**: none. **Complexity**: S to M.
- **Regression risks**: Migration on very large databases takes time on first launch after update; show progress rather than a frozen splash. The backup format is unaffected (indexes are not data).
- **Acceptance criteria**: Migration test 132 to 133 passes on a seeded database and on an empty one; schema export `133.json` lists the indexes; query-plan test shows `USING INDEX` for the period and account queries; CSV import of 10,000 rows is not more than 20 % slower than before.
- **Tests and verification**: `FernRoomDatabaseMigrationTest` extended; a new query-plan androidTest; microbenchmark of `findAllByAccountAndBetween` on the reference data set before and after.
- **Related / prerequisites**: Group with `FIN-08` if that adds a column, so there is one migration.

#### PERF-03 Balances are recomputed from all history on every reload, with a quadratic fold
- **Status**: **Steps 1 and 2 implemented in PR-06; step 3 rejected.** Step 1: `foldTransactions` and its suspend and legacy variants are one loop (same order of additions, so identical sums; the suspend ones check cancellation before each item). Step 2: the ledger (`ARCH-02`) loads accounts, cards, rates, the all-time history and the period once per calculation and sums every account in one pass (`accountSums`); Home, Accounts, the Balance screen and the widget use it; `sumInBaseCurrency` and `PlannedPaymentsLogic` map the account list once, not per item. Step 3 (SQL `SUM`) is rejected: SQLite sums `REAL` in binary floating point, which `FIN-07` rules out for money, and the one indexed range read plus one linear pass already costs about 2 ms for 20,000 rows on a desktop JVM. The debug-build shadow comparison is replaced by property tests against the legacy fold (`LedgerTest`): running both paths on every reload doubles the work and keeps the deleted code alive for no extra coverage. Measurements and query counts: `docs/PERFORMANCE.md` (JVM; no device run).
- **Priority / Category / Evidence**: P1 / Calculation / Verified (code); cost needs measurement
- **Where**:
  - `HomeViewModel.reload` (`feature/home/.../HomeViewModel.kt:313-339`) runs accounts, income and expense, wallet balance, buffer, history, due items and customer-journey cards in sequence on every start, period change and data event.
  - `CalcWalletBalanceAct` calls `CalcAccBalanceAct` for each account with the all-time range; each call runs two queries (`AccTrnsAct`) and maps every row to a domain object.
  - `foldTransactions` (`temp/legacy-code/.../pure/transaction/FoldTransactions.kt:38`, `:71`, `:120`) recurses with `transactions.drop(1)`, which copies the remaining list on every step: about n²/2 element copies for n transactions.
  - `sumInBaseCurrency` and `PlannedPaymentsLogic` re-map the whole account list inside the per-item lambda (`accounts.map { it.toLegacyDomain() }`) and query the exchange rate once per item (`ExchangeRatesLogic.exchangeRate`).
  - The balance widget repeats the same all-time computation on every update (`WalletBalanceWidget.kt`, `updateData`).
- **Problem**: Work per reload is proportional to the full history, and quadratic in the largest account's history. For 20,000 transactions in one account the fold alone copies about 200 million references per reload. Whether that is 50 ms or one second on a low-end device is not known; it grows with use, which is the wrong direction for a finance app.
- **Proposal**: Three steps, each measurable on its own.
  1. Replace the recursive fold with a single loop (no behaviour change).
  2. Load rates and accounts once per computation and pass them in (remove the per-item queries and re-mapping).
  3. Compute balances in SQL: one grouped query returns, per account, the sums of income, expense, transfers out and transfers in (`SUM(amount)` grouped by `accountId` and `type`, and `SUM(COALESCE(toAmount, amount))` grouped by `toAccountId`). All-time balance then costs one indexed aggregate instead of loading every row.
- **Approach**: Put the new calculation in one place (`ARCH-02`, the ledger). Keep the old path alive behind a debug flag for one release and compare results on every reload in debug builds; any difference is logged with the account id. Summing doubles in SQLite and in Kotlin can differ in the last bits; compare after rounding to the currency's scale (`FIN-07`).
- **User benefit**: Home and widgets stay fast with years of data.
- **Security and privacy**: none. **Performance**: the point. **Dependencies**: none. **Complexity**: M.
- **Regression risks**: This is the balance. Any difference is a financial bug. Hence the shadow comparison and property tests.
- **Acceptance criteria**: Step 1 and 2: identical results in a property test over generated ledgers. Step 3: equal to the old path within the currency's minor unit on generated ledgers and on three real backups supplied by the owner. Home data reload under the budget in 11.1.
- **Tests and verification**: Property tests (Kotest is already a dependency) comparing old and new; microbenchmark of the reload pipeline; the existing `CreditCardBalanceConsistencyTest` must keep passing.
- **Related / prerequisites**: `PERF-02`, `FIN-01`, `ARCH-02`, `PERF-07`.

#### PERF-04 Search loads everything on every keystroke
- **Status**: **Implemented in PR-05.** `TransactionDao.findAllByTitleOrDescriptionLike` (parameterized, `ESCAPE '\'`, same order as `findAll`) replaces loading every transaction; the pattern escapes `%`, `_` and `\`, and turns characters SQLite's LIKE can't case-fold (non-ASCII, and `i`/`k`, which Kotlin also gets from `İ` and the Kelvin sign) into `_` (one character), and the U+0307 that lower-casing `İ` adds into `%`, so a length change can't drop a row and non-Latin queries keep one position per character, so SQL never drops a row the unchanged Kotlin rule (`lowercase().contains`) would match; that rule then filters. 150 ms debounce, and each query cancels the previous one, so an older result can't replace a newer one. Empty query: every titled or described transaction, as before, with no limit. Only the first 1,000 characters of the query go into the SQL pattern (SQLite's limit is 50,000 bytes); the whole query still decides the match. Tests: `SearchViewModelTest` (rapid typing, slow older query, Unicode, empty query, no results, patterns) and `QueryPlanRoomTest` (wildcards and backslashes on real SQLite). No FTS.
- **Priority / Category / Evidence**: P2 / Search / Verified (code)
- **Where**: `feature/search/.../SearchViewModel.kt:65-89`: `allTrnsAct(Unit)` then an in-memory filter on title and description, then date-divider building with per-day currency conversion, per keystroke, with no debounce and no cancellation.
- **Proposal**: Query in SQL (`title LIKE` and `description LIKE` with an escaped pattern, limited and ordered by date), debounce 150 ms, cancel the previous job (`INT-04`). If `NEW-04` adds amount and tag filters, build one filter-to-SQL function shared with Reports. A full-text index is not needed at this data size and would complicate the schema; revisit only if measured search time misses the budget.
- **Complexity**: S. **Acceptance criteria**: budget in 11.1; an older query can never replace a newer result.
- **Tests**: ViewModel test with delayed fakes; DAO test for wildcard escaping (`%`, `_`).

#### PERF-05 Lifecycle-aware collection and reactive reads
- **Status**: **Implemented in PR-06, revised.** Compose screens collect flows with `collectAsStateWithLifecycle` (`androidx.lifecycle:lifecycle-runtime-compose`, already on the classpath through `lifecycle-viewmodel-compose`, now declared at the same version). Kept: `observeAsState` for LiveData (already lifecycle-aware: LiveData only delivers to started observers) and the Glance widget's `collectAsState` (a Glance session has no lifecycle owner). Invalidation: Room's invalidation tracker, which reports a write only after its transaction commits, triggers the balance widget for every write to transactions, accounts, cards, rates and settings (`FernAndroidApp`), so loans, card payments, balance adjustments and planned payments now refresh it; the per-screen refresh calls after data writes are removed. Home and Accounts keep reloading on entry and on `DataObserver` events rather than on every write: an automatic reload per write would recompute screens in the background while they are hidden. Tests: `LedgerInvalidationTest` (Robolectric, the real app).
- **Priority / Category / Evidence**: P2 / State management / Verified (code)
- **Where**: zero uses of `collectAsStateWithLifecycle`; `collectAsState` in 4 files; `observeAsState` in `MainScreen.kt:36` and `ImportScreen.kt:26-29`; no DAO returns a `Flow`; reloads are triggered by hand through `DataObserver`, and several write paths have to remember to post `TransactionsChanged`.
- **Problem**: Work continues while the app is in the background, and a screen that is not told about a write shows stale numbers. The second point is a correctness risk more than a speed one.
- **Proposal**: Use `collectAsStateWithLifecycle` for every flow read in composables. Give the ledger (`ARCH-02`) a single invalidation signal that every write path goes through (Room's invalidation tracker or one `SharedFlow` owned by the repositories), so screens do not depend on each caller remembering to post an event.
- **Complexity**: S for collection, M for invalidation. **Dependencies**: `androidx.lifecycle:lifecycle-runtime-compose` (AndroidX; version to match the lifecycle version chosen in `PLAT-01`).
- **Acceptance criteria**: No `collectAsState(` or `observeAsState(` outside previews. A test that writes a transaction through each write path sees Home state update.

#### PERF-06 Compose stability and recomposition
- **Status**: **Stability configuration implemented in PR-04** (the scope was this item only). `compose_compiler_config.conf` marks `java.util.UUID`, `java.time.Instant`, `LocalDate`, `LocalTime` and `LocalDateTime` stable. They are the types the compiler reports as the reason for unstable fields (154 fields before, 0 after); `BigDecimal` was already stable and `java.time.*` as a wildcard was not used, so a mutable or test `Clock` can never be covered. No Fern class was annotated. Compiler reports: unstable classes 175 to 114, stable 519 to 563. The CI stability baseline shrank from 129 to 63 composables (66 removed, none added), so the existing check got stricter. Strong skipping already made these composables skippable, so the gain is equality instead of identity comparison; the frame-time effect is unmeasured. Not done (outside this PR's scope): the `FernUI` screen-size write (`DSN-08`), recomposition counts in Layout Inspector.
- **Priority / Category / Evidence**: P2 / Compose / Verified (code): 124 `@Immutable` / `@Stable` annotations in 102 files; a CI step runs `:ci-actions:compose-stability:run`; keys and content types are set on Home items; strong skipping is on by default with this Kotlin version.
- **Assessment**: This area is in better shape than most of the app. Remaining mechanisms: state holders that expose `BigDecimal`, `LocalDateTime` and `List` in UI state without a stability configuration; `FernUI` writing `fernContext.screenWidth` during composition (`FernUI.kt`), a side effect in composition; `uiState()` composables that keep running while a screen animates out.
- **Proposal**: Add a `compose_compiler_config.conf` that marks `java.math.BigDecimal`, `java.time.*`, `java.util.UUID` and `kotlinx.collections.immutable.*` stable. Move the screen-size write into a `SideEffect` or remove it with `DSN-08`. Keep the stability report in CI and fail on new unstable parameters in `shared/ui/core`.
- **Complexity**: S. **Verification**: Compose compiler reports before and after; recomposition counts in Layout Inspector on Home while scrolling; macrobenchmark frame timing.

#### PERF-07 Measurement infrastructure
- **Status**: **Implemented in PR-04 up to the point where a device is needed.** `:benchmark:seed` (reference wallet, 8 JVM tests), `:benchmark:macro` (startup with and without the profile, Home scroll, open account, search, save a transaction, `BaselineProfileGenerator`), `:benchmark:micro` (month, account and title queries, count, save, `foldTransactions` for one account and for the whole wallet), JankStats logging in debug builds only, trace sections `FernHomeReload`, `FernSearch`, `FernSaveTransaction`, `ReportDrawnWhen` when Home's first reload has finished, and a manual **Baseline profile** workflow (two collections as AndroidX recommends: launch only for the startup profile, the other journeys for the baseline profile; `BenchmarkSeedTest` checks that `Journeys` uses the seed's strings). Compatibility question answered: `androidx.baselineprofile` and `androidx.benchmark` 1.5.0 build with AGP 9.5.0 and Kotlin 2.4.21 (`:app:assembleBenchmarkRelease`, `:app:assembleNonMinifiedRelease`, the macro and micro APKs). Deviations: the benchmark variants are the plugin's `benchmarkRelease` and `nonMinifiedRelease` with the application ID suffix `.benchmark` and the debug key, and the seed is a `ContentProvider` that exists only in them and answers only the shell and the app itself, by UID (instead of a seeded-database build type); JankStats is debug-only, not in benchmark builds (macrobenchmark frame timing covers them). **Open**: nothing was run on a device, so there are no baseline numbers, no generated profile (the handwritten one stays), and the journeys' selectors are unproven. The acceptance criteria that need a device ("`connectedBenchmarkAndroidTest` produces the metrics", "a generated profile is committed", "first baseline numbers recorded") stay open. See `docs/PERFORMANCE.md`.
- **Priority / Category / Evidence**: P1 / Tooling / Verified (code): no macrobenchmark or microbenchmark module, no JankStats, a hand-written baseline profile with wildcard rules.
- **Proposal**:
  1. A `:benchmark` macrobenchmark module with startup, Home scroll, open-account, add-transaction and search journeys, and a `BaselineProfileGenerator` using the Baseline Profile Gradle plugin. Replace `app/src/main/baseline-prof.txt` with the generated profile, as its own header comment says to.
  2. A seeded-database build type or instrumentation argument that loads the reference data set.
  3. A small microbenchmark module for the ledger calculations and hot DAO queries.
  4. JankStats in debug and benchmark builds only, logging janky frames with the current screen name. Not in release: the app has no telemetry and must not gain any.
  5. Custom trace sections around reload, save and search.
- **Approach**: Run benchmarks by hand and before releases at first. Emulator results are too noisy to gate pull requests; a Gradle Managed Device job that only generates the baseline profile is reasonable in CI, as a manual or scheduled workflow.
- **Security and privacy**: benchmark builds must never ship; they are separate variants signed with the debug key and excluded from `release.yml`.
- **Dependencies**: `androidx.benchmark:benchmark-macro-junit4`, `androidx.benchmark:benchmark-junit4`, the `androidx.baselineprofile` Gradle plugin, `androidx.metrics:metrics-performance` (all AndroidX, Apache-2.0, test or debug only). Check plugin compatibility with AGP 9.5 before starting; that is an open compatibility question.
- **Complexity**: M.
- **Acceptance criteria**: `./gradlew :benchmark:connectedBenchmarkAndroidTest` produces the metrics in 11.1 on a device; a generated profile is committed; a short document records the first baseline numbers with device and data set.
- **Related**: prerequisite for accepting `PERF-01` to `PERF-06`, `DSN-03`, `DSN-10`.

#### PERF-08 APK size
- **Status (PR-13)**: **Measured and partly done.** Five bitmaps are lossless WebP (354 KB less in the APK, identical pixels); the 17 unreferenced fonts, the duplicate `old-design` font folder, five unreferenced images and ten unreferenced Kotlin files were deleted (none was in the APK; the shrinker had dropped them); unused declarations (`review-ktx`, `play-services-tasks`, `coroutines-play-services`, `window-size-class`, and `keval`, `recyclerview`, `opencsv` in `:app`) were removed. Variable fonts and font subsetting were left (11 static files, 1.5 MB; subsetting would break scripts the translations use). Release APK 12,850,419 B on `main`, 12,902,348 B now, which includes +420 KB for the saved-icon fix (`docs/RELEASE_READINESS.md`). Earlier status: **Size reporting implemented in PR-04.** CI's release-build job runs `scripts/ci/apk_size_report.py` (total, size by kind of content, ten largest files, optional `--compare`) into the job summary, without failing. Release APK on `main` at `2908614f4`: 11,826,338 B; this branch: 11,892,768 B (+0.56 %, from the splash, startup and profile libraries). No font, dependency or asset was removed; items (2) to (5) of the proposal are still open.
- **Priority / Category / Evidence**: P3 / Size / Verified (inventory); APK not built, so shipped sizes are unknown
- **Where**: 28 static font files, 3.8 MB in `shared/ui/core/src/main/res/font` and the same 28 again in `temp/old-design`; `FernWalletDesign.typography()` references 6 Open Sans and 7 Raleway weights and no italics. 744 drawables. Dependencies with unclear need: `opencsv` plus `commons-lang3`, `keval`, `ktor-client-logging`, `androidx.recyclerview`, `androidx.security:security-crypto` (declared, unused per `docs/SECURITY.md` F16), `com.google.android.play:app-update` (same), `play-services-tasks`, `kotlinx-coroutines-play-services`.
- **Proposal**: (1) Record APK size in CI and print the difference on pull requests. (2) Delete font files that no code references (resource shrinking should already drop them from the APK; confirm in the built APK) and remove the duplicate folder. (3) Evaluate variable fonts: two files could replace 13. (4) Remove unused dependencies. (5) Run the APK Analyzer once and list the ten largest entries before doing anything else here.
- **Complexity**: S. **Acceptance criteria**: A size number per release in the release notes.

#### PERF-09 Widget and background work
- **Status**: **Implemented in PR-05.** No worker had ever run: the `androidx.hilt:hilt-compiler` processor was missing, so `HiltWorkerFactory` had no entries and the daily reminder, card reminders and now the widget couldn't be created. It is added to the Hilt convention plugin and `:app`; `HiltWorkersTest` (Robolectric, the real app) builds and runs all three workers through the app's factory. The receiver no longer calculates in a `MainScope` coroutine; it enqueues `WalletBalanceWidgetWorker`, unique work with `REPLACE`, so a burst of updates is one run with the newest data that survives the receiver and the app process. The worker reads the start day from SharedPreferences and always shows the current month (not Home's in-memory period). Redaction, the "no wallet" reset and the wipe-generation guard (`unlessWiping(since)`) are unchanged. Backup import and its undo now refresh the widget. Errors return `retry` (up to 3 attempts, then `failure`), cancellation is rethrown, nothing is calculated when no balance widget is placed, and when the app lock or "Hide balance" is on the receiver hides the amounts at once (via `goAsync`) instead of waiting for WorkManager. Since PR-06, Room's invalidation tracker triggers it after every committed write (`PERF-05`). Not verified on a device (cold process, interrupted wipe).
- **Priority / Category / Evidence**: P2 / Background / Verified (code); failure mode Inferred
- **Where**: `RootActivity.setupApp` sends three widget update broadcasts on every Activity creation (`:215-217`). `WalletBalanceWidgetReceiver.updateData` launches the full balance computation on a `MainScope()` from `onUpdate` without `goAsync()` or a worker.
- **Problem**: A broadcast receiver may be killed once `onUpdate` returns; the coroutine can be cut off, leaving the widget stale. The widget also reads `fernContext.selectedPeriod` and `startDayOfMonth`, which are in-memory values that are only initialized when the app UI has run, so in a cold process the widget's income and expense can be computed for the default period (start day 1).
- **Proposal**: Update the Glance widget from a `CoroutineWorker` (or `goAsync()` with a timeout) that reads the start day from storage; trigger it from the ledger's write signal (`PERF-05`) instead of from Activity creation.
- **Complexity**: S. **Verification**: instrumented test that kills the app process and triggers a widget update.

#### PERF-10 Network client
- **Status**: **Superseded by owner decision 3 (24.4), PR-05.** The network client is deleted, not tuned. The last networking library in the APK is Coil 2's OkHttp 4 (Coil loads only local account images), which cannot connect without `INTERNET`.
- **Priority / Category / Evidence**: P2 / Network / Verified (code)
- **Where**: `shared/data/core/.../di/KtorClientModule.kt:24-38`: no timeout plugin; `Logging` installed with `LogLevel.BODY` in all build types (messages go to `Timber.d`, which has no tree in release, but the plugin still reads and formats bodies). `RemoteExchangeRatesDataSourceImpl` tries four URLs in sequence.
- **Proposal**: Install `HttpTimeout` (connect 10 s, request 15 s). Install logging only in debug builds. Skip the sync when rates were fetched less than a set interval ago (needs `FIN-08`'s timestamp). See `SEC-06` for the security side.
- **Complexity**: S. **Tests**: `ExchangeRatesRepositoryTest` with a mock engine for timeout and malformed bodies.

---

## 12. Security, privacy and financial integrity strategy

### 12.1 Threat model

Fern Wallet stores a person's complete spending history on one device, with no server and no account. That decides which threats matter.

| Actor | Capability | Relevant? | Main defences |
|---|---|---|---|
| Someone holding the unlocked phone (family member, colleague, thief of an unlocked device) | Opens the app, reads the screen, recents and notifications | **Yes, the main one** | App lock that works, hidden recents, private notifications, widget privacy |
| The user's own mistakes and the app's own bugs | Wrong totals, lost or unrestorable data | **Yes, the most likely source of harm** | Correct arithmetic, atomic writes, verified backups |
| A file the user was sent or downloaded | Malformed backup, CSV or image | Yes | Bounded parsing, validation before write (largely done) |
| Another app on the device | Sends intents to exported components, reads shared storage, takes screenshots through accessibility if granted | Yes, limited | Minimal exported surface, input validation, no world-readable files |
| Network attacker or a compromised CDN | Alters exchange-rate responses | No, since PR-05: Fern makes no network requests and has no `INTERNET` permission | Release APK/AAB policy forbids `INTERNET` |
| Thief of a locked, encrypted phone | Offline attack on storage | Low: Android storage encryption (file-based, or full-disk on some older devices) protects app data at rest on the devices the app supports | Device lock screen |
| Attacker with root or forensic access to an unlocked device | Reads the database file | Out of scope for defaults; optional hardening only | See `SEC-08` |
| Cloud provider | None: there is no cloud | No | Keep it that way |

Consequences for this plan:

- Fix correctness and data-loss issues before adding cryptography.
- Make the app lock honest: it is a screen lock for the app, and should do that job properly.
- Do not add certificate pinning, root detection or default database encryption. Section 19 explains why.

Mapping to OWASP MASVS v2 control groups, for orientation: `SEC-01` (AUTH), `SEC-02`, `SEC-03`, `SEC-04`, `SEC-07`, `SEC-09` (STORAGE, PRIVACY, PLATFORM), `SEC-05` (PLATFORM), `SEC-06` (NETWORK), `SEC-08` (CRYPTO, STORAGE), `FIN-*` and the import work (CODE). MASVS-RESILIENCE (anti-tampering, anti-reversing) is deliberately not pursued: the app is open source and protects no secret of its own.

### 12.2 Financial correctness and data integrity

#### FIN-01 Currency conversion keeps the dividend's scale: precision loss, and zero for large round amounts
- **Status**: **Implemented in PR-01.** Conversions divide with `MathContext.DECIMAL128` (`ExchangeMathContext` in `Exchange.kt`), multiply before dividing for cross rates, use `signum()` for zero and reject zero, negative, NaN and infinite rates; the transfer editor's rate (`EditTransactionViewModel`) uses the same division. Deviations from the approach below, with reasons: DECIMAL128 instead of DECIMAL64 (16 digits cannot keep the minor unit of 10¹² at a rate of 10⁻⁶, which this record's own acceptance criterion requires); no `toMoney()` helper and no `toBigDecimal()` ban (`BigDecimal.valueOf(d)` is the same `Double.toString` conversion, and a negative scale is harmless once division takes a `MathContext`); no detekt rule (detekt runs without type resolution here, so `ForbiddenMethodCall` cannot see BigDecimal operators). Covered by `ExchangeTest` (every table row, the VND income case, invalid rates, property tests), which fails on the old code.
- **Priority / Category / Evidence**: **P0** / Financial correctness / Verified (reproduced). The arithmetic was reproduced on JDK 17 with the same operations the Kotlin code compiles to. It was not reproduced inside the running app.
- **Where**:
  - `temp/legacy-code/src/main/java/com/fernwallet/legacy/domain/pure/exchange/Exchange.kt:71` (`amount / rateToFrom`) and `:90` (`val amountBaseCurrency = amount / rateBaseFrom`).
  - Amounts enter as `Double.toBigDecimal()`: `shared/data/core/.../temp/migration/TempMigrationUtils.kt:12-15` (`getValue()`), `AccountValueFunctions.kt:31,36,56`, and the legacy entity mappers.
  - Callers: `ExchangeAct`, `CalcWalletBalanceAct`, `CalcIncomeExpenseAct`, `WalletValueFunctions`, `TrnDateDividers` (day totals), `exchangeInBaseCurrency`.
- **Current**: Kotlin's `BigDecimal / BigDecimal` is `divide(other, RoundingMode.HALF_EVEN)`, and the Kotlin documentation states that the result has the scale of the dividend. `Double.toBigDecimal()` is `BigDecimal(double.toString())`, so the scale is whatever `Double.toString()` printed.
- **Problem**: The result is rounded to the number of decimals the amount happened to print with, before it is multiplied or summed.

  | Amount (`Double`) | As `BigDecimal` | Scale | Divided by | Result | Correct |
  |---|---|---|---|---|---|
  | `100.0` | `100.0` | 1 | `0.511292` | `195.6` | 195.58 |
  | `5.0` | `5.0` | 1 | `0.511292` | `9.8` | 9.78 |
  | `12.34` | `12.34` | 2 | `0.511292` | `24.13` | 24.13 |
  | `1.0E7` (10,000,000) | `1.0E+7` | -6 | `25000.0` | `0` | 400 |
  | `2.5E7` (25,000,000) | `2.5E+7` | -6 | `25000.0` | `0` | 1,000 |
  | `1.5E7` (15,000,000) | `1.5E+7` | -6 | `0.511292` | `2.9E+7` | 29,337,443 |
  | `12345678.0` | `12345678` | 0 | `25000.0` | `494` | 493.83 |

  `Double.toString()` switches to scientific notation at 10,000,000, and a round value then has a negative scale, so the quotient is rounded to the nearest hundred thousand or million. For a user whose base currency is USD or EUR and who has an account in IDR, VND, KRW, IRR or similar, a salary of 25,000,000 or a purchase of 10,000,000 contributes **zero** to income, expense and day totals in the base currency. For everyday amounts the error is up to 0.05 per whole-number transaction. Sums are affected less (a sum takes the largest scale of its terms), which is why account balances are usually only off by a fraction, while per-transaction conversions (income and expense totals, day headers) can be badly wrong.
- **Proposal**: Do all conversion arithmetic with an explicit `MathContext` and round once, at the end, to the target currency's scale.
- **Approach**:
  1. In `Exchange.kt`, replace `/` with `divide(rate, MathContext.DECIMAL64)` and `*` with `multiply(rate, MathContext.DECIMAL64)`.
  2. Replace every `Double.toBigDecimal()` on a money value with one helper, `Double.toMoney(): BigDecimal = BigDecimal.valueOf(this)` followed by normalizing negative scales to 0 (`if (scale() < 0) setScale(0) else this`).
  3. Compare zero with `signum() == 0`, not `== BigDecimal.ZERO` (`Exchange.kt:28`, which compares scale too and therefore never matches `0.0`).
  4. Add a detekt rule (or a forbidden-method entry) that bans the `BigDecimal.div` operator and `Double.toBigDecimal()` outside the helper.
- **User benefit**: Converted totals are right for every currency and amount size.
- **Security and privacy**: none. **Performance**: negligible. **Dependencies**: none. **Complexity**: S for the fix, M with the sweep and tests.
- **Regression risks**: Displayed totals change for existing multi-currency users (they become correct). Mention it in the changelog. Results gain decimals; make sure display formatting rounds (`DSN-04`).
- **Acceptance criteria**: A unit test reproduces each row of the table and passes with the fix. A property test asserts, for random amounts up to 10¹² and rates between 10⁻⁶ and 10⁶, that the result is within one minor unit of exact rational arithmetic, and that convert-then-convert-back returns the original within one minor unit. No `BigDecimal` `/` operator remains in production code.
- **Tests and verification**: New `ExchangeTest` in `temp/legacy-code/src/test` (there is no test for `exchange()` today); property tests with Kotest; a ViewModel-level test that Home income for a 25,000,000 VND transaction with base USD is non-zero.
- **Related / prerequisites**: none. First item of PR-01. Feeds `FIN-03`, `FIN-07`, `ARCH-02`.

#### FIN-02 Deleting an account orphans transfers into it, and the app then refuses its own backups
- **Status**: **Implemented in PR-01**: `DeleteAccountUseCase` (preview plus one-transaction delete, refuses a stale preview or a missing answer), the shared rule in `shared/data/core/.../transfer/OrphanTransfers.kt`, the transfer question in the account delete flow, the import question (new `ImportFailure.CANCELLED`; files whose transactions lack a source account are still refused), and the prompt at start-up with **Later** (a day or until the next start; the notice refreshes after account and transaction writes), a Settings notice and an operation-specific Undo that restores only the changed transactions and tags and refuses if they were edited since. Deletion previews are bound to one dialog opening and account; imports are serialized and revalidated after the answer; transfers with no account left are removed with either answer after being shown; a transfer with no destination is still refused on import. Rollback and the orphan query are tested on real Room (Robolectric, `shared/ui/ui-tests`). Deferred to FIN-03 and later PRs: the `Double` converter `ExchangeRatesLogic` and its 1:1 fallback for a missing rate (FIN-03), read-path handling of rejected rows (FIN-06), loosening import of a null-destination transfer (a separate decision), and a Compose test for the dialog on a device. Not done in PR-01: Paparazzi goldens for the dialogs (Paparazzi does not capture dialog windows), step 6 (`FIN-06` read paths), and clearing loan references to the deleted account (unchanged behaviour: a loan whose account is gone already falls back to the base currency, and backups do not check loans).
- **Priority / Category / Evidence**: **P0** / Data integrity and data loss / Verified (code), by tracing three code paths. Not executed.
- **Where**:
  1. `feature/transactions/.../TransactionsViewModel.kt:758-773`: for a non-card account, `transactionRepository.deleteAllByAccountId(id)` runs `DELETE FROM transactions WHERE accountId = :accountId` (`WriteTransactionDao`), then planned rules and the account are deleted. Transfers from other accounts **into** the deleted account keep their `toAccountId`. The three writes are not in one transaction.
  2. `shared/data/core/.../backup/BackupDataUseCase.kt:103-123`: export writes `transactionDao.findAll()`, which includes those rows.
  3. `shared/data/core/.../backup/BackupIdentity.kt:132-138` and `BackupDataUseCase.kt:184-191`: import refuses the whole file with `ImportFailure.CORRUPTED` if any non-deleted transfer has a `toAccountId` that is not an account in the backup or the wallet.
  4. `shared/data/core/.../repository/mapper/TransactionMapper.kt:101-103`: when read through the repository, such a transfer fails mapping ("No destination account") and is dropped by `mapNotNull` (`TransactionRepository.kt:92`, `:350`). Code that reads the DAO directly and maps to the legacy model (`TrnsWithRangeAndAccFiltersAct`, `PlannedPaymentsLogic`, `CategoryTrnsBetweenAct`, the CSV duplicate check) still sees it.
- **Current**: Card accounts are handled correctly by `DeleteCreditCardUseCase` ("Keeps bill payments in the paying accounts instead of orphaning them", one DB transaction). Ordinary accounts are not: transfers **out of** the deleted account are deleted with it, because their `accountId` is the deleted account, so the receiving account loses that income; transfers **into** it are left dangling. The user is told only "Deleting this account will permanently remove all related transactions" (`account_confirm_deletion_description`) and then types the account name (`TransactionsScreen.kt:574-610`). Nothing mentions other accounts.
- **Problem**:
  - **Unrestorable backups.** A user who has ever deleted an account that received a transfer will produce backups that this version refuses to import on a new install. They find out when they need the backup. The same applies to backups from Ivy Wallet users with such history who try to move to Fern.
  - **Silent balance change.** After the deletion, the paying account's balance rises by the transfer amount on screens that use the repository (the row vanishes), while reports that read the DAO directly still count it. Two screens can disagree about the same account.
  - **No atomicity.** If the process dies between the three deletes, transactions are gone and the account remains, or the account's planned rules remain.
- **Owner decision (2026-12-05)**: Ask the user when the account is being deleted. The app does not pick a rule on its own.
- **Proposal**: One question, with two answers, asked wherever a transfer is about to lose its other account: when an account is deleted, once for transfers that are already dangling, and when a backup that contains such transfers is imported.
- **Approach**:
  1. **The question at deletion.** When account B has settled transfers with other accounts, the delete dialog adds one required choice before the existing type-the-name step:
     - **Keep them in the other accounts.** Each transfer A to B becomes an expense on A and each transfer B to A becomes an income on A, keeping id, amount, date, title (with a fallback such as "Transfer to deleted account B"), category, tags and notes. The other accounts' balances stay exactly as they are. This is what card deletion already does.
     - **Delete them too.** The transfers are removed from both sides. The other accounts' balances change, and the dialog says by how much for each one ("Savings +1,200.00 USD, Cash -300.00 USD").

     Neither answer is preselected and the destructive button stays disabled until one is chosen. Dismissing the dialog cancels the deletion. The choice is asked every time and is not stored as a setting: it is rare, and it depends on what the account was. If the account has no transfers with other accounts, the question is not shown.
  2. **Counts in the dialog**: "Deletes 214 transactions and 3 planned payments. 6 transfers involve other accounts." Planned (unpaid) transfers that involve the account are removed under both answers, since they can no longer be completed; they are included in the count.
  3. **One transaction.** Extract `DeleteAccountUseCase(accountId, transfers: KEEP_ON_OTHER_ACCOUNTS | DELETE)` next to `DeleteCreditCardUseCase` and reuse `DeleteCreditCardUseCase.preservedSides` for the keep branch. The transfer handling, the transaction delete, the planned-rule delete, loan references and the account delete run inside one `DbTransactionRunner.run`. A read-only `preview(accountId)` returns the counts and the per-account balance changes the dialog shows, so the dialog and the deletion use the same numbers.
  4. **Transfers that are already dangling** (accounts deleted before this fix): the user was never asked, so ask once. On first launch after the update, if such rows exist, show the same two answers with the number of transfers and each affected account's balance under each answer. Nothing is changed until the user answers. Save a snapshot first with the existing `PreRestoreSnapshots` mechanism and offer Undo. The prompt can be postponed; while it is, a "data needs attention" notice stays in Settings and reopens it. No silent repair in a migration.
  5. **Import**: do not refuse the file. If a backup contains transfers whose destination account is neither in the backup nor in the wallet, ask the same question before the import is committed, apply the answer inside the import transaction, and report it on the result screen ("3 transfers pointed at an account that no longer exists and were kept as expenses"). Cancelling imports nothing. Keep refusing files whose transactions have no **source** account, since those cannot be attributed to anything.
  6. **Read paths**: stop dropping rows silently (`FIN-06`); count them, and treat a dangling transfer the same way on every screen until the user has answered.
  7. **Cards**: card deletion keeps its current rule and does not ask, because a bill payment is money that did leave the paying account. The same dialog can be reused there if the owner wants cards to ask too.
- **User benefit**: Backups made by the app can always be restored by the app; balances do not change behind the user's back; the user, not the app, decides what a deleted account's transfers meant.
- **Security and privacy**: none. **Performance**: none. **Dependencies**: none. **Complexity**: M (one dialog state and a second branch on top of the earlier estimate).
- **Regression risks**: Resolving old dangling transfers changes numbers on some screens for affected users whichever answer they give, because screens disagree today. The prompt must show the before and after per account, and Undo must restore the snapshot. Both branches must be idempotent. A user who postpones keeps today's inconsistency, so the Settings notice must stay visible. An extra step in a destructive flow is acceptable; an unclear one is not, so the two answers need plain wording and a screenshot test in every theme and at font scale 1.5.
- **Acceptance criteria**: (a) Under either answer, deleting an account with incoming and outgoing transfers leaves no row with a dangling `accountId` or `toAccountId`, in one transaction (killing the process mid-way in a test leaves the database unchanged). (b) With "keep", every other account's balance is identical before and after. With "delete", each changes by exactly the amount the dialog showed. (c) The question appears only when the account has transfers with other accounts; no deletion runs without an explicit answer, and dismissing changes nothing. (d) A backup that contains dangling transfers imports on an empty install under either answer, and cancelling the question imports nothing. (e) Existing dangling transfers are untouched until the user answers; afterwards none remain, and Undo restores the earlier state exactly. (f) Home, the account screen and Reports show the same balance for every account after any of the above.
- **Tests and verification**: `DeleteAccountUseCaseTest` (JVM, fakes) for both answers, for the preview numbers and for an account with no transfers, plus an androidTest with real Room; a ViewModel test that dismissing the dialog deletes nothing; Paparazzi goldens for the dialog with and without the question; `BackupRestoreIdentityTest` and `BackupDataUseCaseAndroidTest` extended with a dangling-transfer fixture under both answers and under cancel; a test for the one-time prompt on a seeded database, including Undo; a round-trip property test: generate ledger, delete random accounts with random answers, export, import, compare balances.
- **Related / prerequisites**: `FIN-05`, `FIN-06`, `INT-02`, `PERF-02` (no foreign keys on these columns: a user may postpone the answer, so dangling rows can outlive any release).

#### FIN-03 A missing exchange rate becomes 0 in one path and 1:1 in another
- **Status**: **Implemented in PR-06.** One conversion function, `exchange()` (DECIMAL128), with an explicit "no rate" result (`None`/null for a missing, zero, negative or non-finite rate). The ledger returns totals as `LedgerTotal(amount, missingRates)`: accounts without a usable rate are left out and named. `ExchangeRatesLogic` is now a thin adapter over `exchange()` that returns null (kept instead of deleted: eight injection sites would move for no behaviour change); its 1:1 fallback is gone, so the Accounts card total, planned-payment totals, the Balance screen's planned amount, category totals and their day dividers leave such amounts out. The notice shows on Home, Accounts, the widget, Balance, Planned payments, Reports and the account and category screens. Transfer editor: without a rate the rate shows "?" and saving asks for it (it saved 1:1); card payment: the amount stays empty. Reports' amount filter no longer treats an unconvertible amount as 0. Review follow-up in PR-06: accounts without a currency of their own are re-resolved against the committed base currency on every ledger load (the repository memo resolved them once), the Home and widget notices include the expense total, and a failing widget enqueue no longer ends the collector. Review follow-up 2: the ledger reads settings, account rows (mapped directly, not through the repository memo, and the transactions are mapped against those accounts), cards, history, period and rates in one database transaction, and Accounts builds its card tiles from that same snapshot; a card's statement overrides are still read per card afterwards, so a concurrent override edit can show newer overrides with older history. Remaining limitations: the notices on Balance, Planned payments, Reports and the account and category screens come from `MissingExchangeRatesAct`, which names account currencies without a rate, not the individual items left out, so they can name a currency none of the shown items use; the legacy `exchangeInBaseCurrency` value functions (Reports, day dividers, due sections) still count an unconvertible item as 0, so the notice is the only signal there; and loans: a cross-currency loan record without a rate still counts at its own amount, as before. Tests: `LedgerTest`, `ExchangeRatesLogicTest`, `ExchangeTest`.
- **Status**: **Minimum safeguard in PR-05** (offline, rates can no longer arrive on their own). `MissingExchangeRatesAct` lists account currencies without a usable (base, currency) rate, the lookup the conversions use. Home and Accounts show "No exchange rate for EUR, so totals that include it are incomplete. Tap to add a rate." (opens Exchange rates), and the balance widget shows "Excludes EUR: no exchange rate". The conversions themselves are unchanged (0 in the balance path, 1:1 in `ExchangeRatesLogic`), and so are the per-transfer and card-payment prefills, which the user sees and can edit. Still open for PR-06: one exchange function with an explicit "no rate" result, Reports, budgets and planned-payment totals, and removing the 1:1 fallback.
- **Status**: **Open, deferred from PR-01 (tracked here).** PR-01 fixed only the `BigDecimal` balance path (`Exchange.kt`). `ExchangeRatesLogic` still converts in `Double` and falls back to 1.0 for a missing or invalid rate, which feeds category totals, planned-payment amounts, list dividers and the Accounts screen. Do next: route those callers through the ledger's explicit "no rate" result, show the incomplete-total notice, delete `ExchangeRatesLogic`, and extend the changelog's "converted totals" claim to those screens only when done.
- **Priority / Category / Evidence**: P1 / Financial correctness / Verified (code)
- **Where**: `ExchangeTrns.kt:97`, `:116`, `:136` (`.getOrNull() ?: BigDecimal.ZERO`); `CalcWalletBalanceAct` (`it.getOrNull() ?: BigDecimal.ZERO`); `ExchangeRatesLogic.kt:108-116` (`?: return 1.0`, and `if (rate <= 0) return 1.0`).
- **Problem**: With no rate for a currency (first launch offline, a currency the feed lacks, a manual rate deleted), one family of screens counts that money as nothing and another counts 1 unit as 1 base unit. Neither tells the user.
- **Proposal**: One exchange function with an explicit result: converted value or "no rate". Totals that could not include every item say so: a small "excludes 2 accounts: no rate for XYZ" line with a link to Exchange rates. Never substitute 1.0.
- **Approach**: Implement it in the ledger (`ARCH-02`); the unimplemented `ExchangeUseCase` already sketches the right return type (`ExchangeResult(exchanged, exchangeErrors)`). Delete `ExchangeRatesLogic` after its callers move.
- **Complexity**: M. **Regression risks**: totals change for users with missing rates; they become honest.
- **Acceptance criteria**: No code path returns a number for a conversion without a rate. Home, Accounts, Reports and the widget show the incomplete-total notice in a test with a missing rate.
- **Tests**: Unit tests for missing, zero and negative rates; goldens for the notice.
- **Related**: `FIN-01`, `FIN-08`.

#### FIN-04 Recurring planned payments are generated once and then run out
- **Priority / Category / Evidence**: P1 / Feature correctness / Verified (code)
- **Where**: `temp/legacy-code/.../deprecated/logic/PlannedPaymentsGenerator.kt:17` (`GENERATED_INSTANCES_LIMIT = 72`), `:44` (`startDate.plusSeconds(94_608_000)`, three years); the only caller of `generate` is `EditPlannedViewModel.kt:444`. `IntervalTypeExt.kt:21-28` adds months to the previous occurrence in UTC.
- **Problem**:
  - A daily rule produces 72 days of occurrences, a weekly rule about 16 months, a monthly rule 36 months. After that nothing is generated unless the user re-saves the rule. Rules restored from a backup are not regenerated either (only existing due rows come back).
  - Monthly rules drift: starting on the 31st gives 28 Feb, then 28 Mar, 28 Apr. The day is never restored.
  - Dates are advanced in UTC, so local due dates can shift by a day around midnight and across daylight-saving changes.
  - Each occurrence is saved with its own insert, outside a transaction; a failure part-way leaves a partial schedule.
- **Proposal**: Compute occurrences from the rule (anchor date and interval) in the user's time zone, and top them up.
- **Approach**: A pure `RecurrenceCalculator` (occurrence k = anchor plus k intervals, clamped to month length, in `ZoneId.systemDefault()`), tested like `CreditCardCalculator`. A `TopUpPlannedPaymentsUseCase` keeps a rolling horizon (for example 12 months or 12 occurrences, whichever is longer) and runs on app start, after import, and from the existing daily worker. Insert in one DB transaction. Existing generated rows are matched by due date so nothing is duplicated.
- **Complexity**: M. **Regression risks**: duplicate or shifted occurrences for existing rules; mitigate with matching by rule id and due date and a migration test on real exported data.
- **Acceptance criteria**: A daily rule created today still has future occurrences after 73 simulated days. A monthly rule on the 31st yields 31 Jan, 28 or 29 Feb, 31 Mar. Running top-up twice creates nothing new.
- **Tests**: Property tests for the calculator; ViewModel and use-case tests with a test clock.
- **Related**: `NEW-02`, `FIN-05`.
- **Status**: **Implemented in PR-07.** `RecurrenceCalculator` (pure, `shared/data/core`, `planned/`): occurrence `k` is the anchor plus `k` intervals, always from the anchor, in the device's zone at the anchor's local time (a DST gap moves the time forward by the gap, the next day is back on time); month and year steps clamp, so the 31st is due 31 Jan, 28/29 Feb, 31 Mar; intervals outside 1 to 1,000 are invalid and make nothing. `TopUpPlannedPaymentsUseCase.topUpAll()` runs in one database transaction (all rules or none) and is idempotent: a rule gets at least 12 occurrences ahead and everything through the same day next year (366 for a daily rule, hard cap 400 per run). Triggers: app start (2 s after the first frame, `RootViewModel`), after a restore and after an undone restore (`ImportViewModel`), the 12-hour reminder worker, and a rule save (`rebuild`). **Identity**: an existing row stands for the occurrence nearest to its due date (a paid row: its paid-for date, else its payment date), so rows an older version made in UTC with a drifted day (28 Mar for 31 Mar) are matched, not duplicated, and counts play no part. New rows are added only after the last occurrence any row covers, so a gap (a row an older version deleted when skipping) is never refilled; with no rows at all (a new rule, or a restore without rows) at most the last 12 overdue occurrences are added. **Bounded catch-up, honestly**: after the last covered occurrence a run adds at most the 12 overdue occurrences before today plus the horizon, so a rule whose rows stopped long ago (the app unopened for a year) is missing the payments between its last row and those 12, and a gap between existing rows is never refilled. Nothing records that those were not paid, so they are not invented. **Skipped** payments are soft-deleted rows (`isDeleted = 1`, same `recurringRuleId` and `dueDate`), which every list already hides and which cover their occurrence; they are kept by rule edits (only unpaid, not-deleted rows are rebuilt), written to and restored from backups (`BackupDataUseCase` adds them to `transactions`; format unchanged, import counts skip them), removed with the rule or the account, and wiped with everything. `TransactionRepository.deleteByIdRestorable` soft-deletes an unpaid occurrence of a rule the same way, so swiping one away from Home or the edit screen counts as a skip. **Rule edit** (`rebuild`): only rows due today or later are rebuilt, and only they: overdue unpaid rows are never deleted, rewritten or counted against the cap, whatever their number (tested with 550). A row on a calculated date keeps its id and takes the rule's details in place (so a reminder you dismissed stays dismissed); the others are deleted, and unlike a plain top-up it refills the future, because a new schedule has different dates. The 400 cap (`MAX_PER_RULE`) limits the rows a run creates, not the rows that exist. No migration. Deviations: the use case is in `shared/data/core`, not `shared/domain`, because `BackupDataUseCase`'s module cannot depend on `shared/domain`; the horizon is the plan's "12 months or 12 occurrences, whichever is longer" (so a yearly rule has 12 rows); `PlannedPaymentsGenerator` is deleted. Known limits: a zone change leaves existing rows at their old instants (new ones follow the new zone; matching by nearest date prevents doubles); a legacy skip that was the last row of a rule comes back once (nothing records it); deleting a rule keeps its paid rows, as before. Tests: `RecurrenceCalculatorTest` (month ends, leap years, DST gap and overlap days, far-from-UTC zones, 100-year occurrences, invalid intervals, drifted dates), `TopUpPlannedPaymentsRoomTest` (real Room: 73 simulated days, repeated and 8-way concurrent runs, skipped and paid preserved, rule edits and schedule changes, legacy rows with drift and gaps, restore with and without skipped rows, rollback of a failing second rule, invalid and one-time rules, time zone).

#### FIN-05 Multi-step writes are not atomic
- **Status**: **Implemented in PR-02** (account delete was PR-01). One `DbTransactionRunner.run` each for: delete all data (every table, user and exchange-rate rows included), loan delete (its transactions, its loan records, then the loan; `LoanCreator.delete` swallowed errors, so the ViewModel calls the writers directly), planned rule save plus generation and rule delete, transaction save plus loan side effects, duplicate plus tags, pay and skip plus one-time rule removal. Deviation: the sequences stay where they were (ViewModels, `PlannedPaymentsLogic`) instead of moving to `shared/domain` use cases; moving them is `ARCH-02` and would double the diff without changing behaviour. Failure injection on real Room covers pay (rule delete fails), wipe (fails inside the transaction) and, from PR-01, account delete; pay is built from the stored row inside the transaction, so a stale list can't overwrite a later edit; the other actions use the same runner and are compile- and review-checked only, because their ViewModels are too large to construct in a focused test.
- **Priority / Category / Evidence**: P1 / Data integrity / Verified (code)
- **Where**: `DbTransactionRunner` is used in five places only (card delete, card edit, card repository, backup, CSV import). Not transactional: account delete (`TransactionsViewModel.kt:758-773`); delete all data (`LogoutLogic.deleteAllData`, 13 separate deletes); loan delete (`LoanDetailsViewModel.kt:391-405`, transactions then loan); planned rule save plus generation (`EditPlannedViewModel.kt:443-444`, up to 73 writes); transaction save plus loan side effects plus tag associations (`EditTransactionViewModel.saveInternal`); duplicate transaction plus tags (`:671-694`); pay or skip a planned payment (`PlannedPaymentsLogic.payOrGet*`, transaction then rule).
- **Problem**: A crash, kill or exception between steps leaves a state the UI cannot produce and the code does not expect.
- **Proposal**: Every user action that writes more than one row runs in one `DbTransactionRunner.run`. Move these sequences out of ViewModels into use cases in `shared/domain` (they are business rules).
- **Complexity**: M. **Regression risks**: long transactions block other writers; keep reads and computation outside the transaction block.
- **Acceptance criteria**: For each listed action, a test injects a failure after the first write and finds the database unchanged.
- **Tests**: androidTests with real Room and a failing fake step; reuse `DbTransactionRunnerTest`.
- **Related**: `FIN-02`, `FIN-04`, `SEC-02`, `ARCH-02`.

#### FIN-06 Failures and invalid rows disappear silently
- **Status**: **Implemented in PR-02, reduced.** `TransactionDao.countInvalid()` counts stored rows the mapper rejects (amount not above zero, no date, a missing own account, self transfer; transfers with a missing account stay with PR-01's orphan recovery), and Settings shows them in the existing *Data needs attention* area, refreshed by the same write events. Nothing is fixed, deleted or changed. Deviations: no repository API change (every caller would change, for a count one query gives) and no fix or delete actions (deleting financial rows needs its own decision; the notice explains that the rows are kept and backed up). Saves are explicit: a row the mapper refuses is reported as a failed save and the screen stays open (`INT-01`). Field-level messages are `INT-03`.
- **Priority / Category / Evidence**: P1 / Reliability and correctness / Verified (code) for the pattern; user impact Inferred
- **Where**: `TransactionRepository` drops any row whose mapping fails (`mapNotNull { ... getOrNull() }` at `:92`, `:242`, `:328`, `:335`, `:350`); mapping fails for amount ≤ 0, missing destination account, self transfer, missing source account, or missing date (`TransactionMapper.kt:50`, `:95-103`, `mapTime`). Save paths use `toDomain(...)?.let { save(it) }` and then close the screen whether or not a save happened (`EditTransactionViewModel.kt:800-809`). Exceptions are swallowed (`INT-01`).
- **Problem**: A row can exist in the database, be included in backups, and never be shown or counted. A save can do nothing and look successful. There is no way to notice either.
- **Proposal**: Make invalid data visible and saves explicit.
- **Approach**: (1) The repository returns valid transactions plus a count of rejected rows with reasons; a debug screen and a Settings notice list them with "fix" or "delete" actions. (2) Save functions return a result; the screen closes only on success (`INT-01`). (3) Validate before building the entity so the user gets a field error, not a silent skip.
- **Complexity**: M. **Acceptance criteria**: No `?.let { repository.save(it) }` followed by an unconditional close. A database seeded with one invalid row shows the notice.
- **Tests**: Repository tests with invalid entities; ViewModel tests for failed saves.
- **Related**: `INT-01`, `FIN-02`.

#### FIN-07 Money is stored and partly computed as `Double`
- **Status**: **Short term done for the ledger in PR-06.** The ledger converts each stored `Double` once (`toBigDecimal`, via its decimal string) and computes only in `BigDecimal`; `ExchangeRatesLogic`, `sumInBaseCurrency`, planned-payment totals (monthly estimates included) and category balances now sum in `BigDecimal`. Property test: sums of generated ledgers equal exact decimal arithmetic (`LedgerTest`). Storage is unchanged (no schema or backup migration). Still `Double`: the legacy UI states and `WalletAccountLogic.adjustBalance`.
- **Priority / Category / Evidence**: P2 / Financial precision / Verified (code)
- **Where**: Every amount column is `REAL` (schema 132). `PositiveDouble`, `Value` and `ExchangeRatesLogic` compute in `Double`; `FoldTransactions` and the card engine compute in `BigDecimal`; `WalletAccountLogic.adjustBalance` compares `abs(diff) < 0.009`.
- **Problem**: Binary floating point cannot represent most decimal fractions. Sums of many amounts accumulate error in the last digits; the error is far below a cent for realistic personal ledgers (a double has about 15 to 16 significant digits), so this is not an emergency, but equality checks, "is the balance zero" tests and reconciliation ("Matched" on the statement screen) depend on rounding that is done in different ways in different places.
- **Proposal**: Short term (P2): one `Money` policy. Convert `Double` to `BigDecimal` once at the storage boundary with `BigDecimal.valueOf`, compute only in `BigDecimal`, round only at display and at comparison, using the currency's fraction digits (`java.util.Currency.getDefaultFractionDigits`, with an override table for crypto). Long term (P3, optional): store integer minor units or decimal strings. That is a schema and backup-format migration touching every table and is not justified until the short-term policy is in place and a concrete defect remains.
- **Complexity**: M (short term), L (long term). **Regression risks**: display rounding differences of one minor unit.
- **Acceptance criteria**: No arithmetic on `Double` money outside the storage mappers. Property test: the sum of any generated ledger computed by the engine equals exact decimal arithmetic on the decimal strings of the inputs.
- **Tests**: Property tests; `ValueRoundingTest` extended.
- **Related**: `FIN-01`, `DSN-04`, `ARCH-02`.

#### FIN-08 Exchange rates have no date, no history and no sanity check
- **Status**: **Revised for the offline architecture and implemented in PR-05.** There is no feed, so no fetched-rate sanity check, dated feed path or remote confirmation flow. Schema 133 adds nullable `exchange_rates.updatedAt`: NULL for every rate stored before (never invented), set when the user saves a rate. Exchange rates shows "Updated <date>", "may be outdated" after 30 days, and "Update date unknown, may be outdated" for old rates, which are listed as "Saved earlier" (the former "Automatic" ones) and can be edited or deleted. New rates must use a currency Fern knows (`FernCurrency.fromCode`), differ from the base, and be finite and positive (`ValidRateTest`). Changing the base currency no longer fetches rates; the user adds rates for the new base. Historical rates (`NEW-18`) and the missing-rate behaviour (`FIN-03`) stay with their PRs.
- **Priority / Category / Evidence**: P2 / Financial correctness / Verified (code)
- **Where**: `exchange_rates` has columns `baseCurrency, currency, rate, manualOverride` only. `SyncExchangeRatesUseCase.sync` overwrites every non-manual rate with whatever the feed returns, provided it is positive. Feed URLs include a `@latest` npm path on a public CDN (`RemoteExchangeRatesDataSourceImpl.kt`).
- **Problem**: (1) The user cannot tell whether rates are from today or from last year. (2) Past months are re-valued at today's rate every time rates sync, so last year's "expenses in base currency" keeps changing. (3) A wrong response (bad deploy, compromised package) silently changes every converted total; a rate that is off by a factor of 100 is accepted.
- **Proposal**: Add `updatedAt` to the table and show "Rates updated 3 Dec" on Exchange rates and in the incomplete-total notice. Reject a fetched rate that differs from the stored one by more than a set factor (for example 5x) unless the user confirms, and keep the previous value. Pin the feed to a dated path where the API offers one, falling back to latest. Historical rates per transaction are a larger feature (`NEW` list, P3); the explicit `toAmount` on transfers already records the real rate where it matters most.
- **Complexity**: M (one additive column; group with `PERF-02`'s migration). **Dependencies**: none.
- **Acceptance criteria**: A mocked feed returning rates 100x off does not change stored rates and produces a visible warning. The update time is shown.
- **Tests**: `SyncExchangeRatesUseCaseTest` cases; migration test.
- **Related**: `FIN-03`, `SEC-06`, `PERF-10`.

#### FIN-09 Backups leave out manual rates, preferences and images
- **Status**: **Exchange rates done in PR-05** (offline: they can't be downloaded again). `FernWalletCompleteData.exchangeRates` holds every rate with `manualOverride` and `updatedAt`; null means the backup doesn't record rates (older versions), an empty list means the wallet had none. Import upserts them inside the import transaction and skips unusable rows (blank code, rate not finite and above zero); pre-restore copies include them, and undo replaces the wallet's rates only when the copy recorded them; "Delete all data" deletes them in the same transaction. A backup that records at least one rate is written as format 3, so older versions refuse it (`NEWER_VERSION`) instead of silently restoring without the rates; a wallet with no rates still writes format 2. Preferences and images stay with `PR-11`.
  **Completed in PR-11** (see `docs/BACKUP_FORMAT.md`). Format **4**, not 3: PR-05 had already shipped 3 for the rates, and builds from PR-05 to PR-10 would have restored a 3 without the images and settings, so 4 makes them refuse it (`NEWER_VERSION`); 1 to 3 are still read, and "Use the previous format" still writes 2 or 3. A format 4 file holds `data.json` (UTF-8, first) and `media/<id>.png|jpg`; an account's image fields name the entry, not a device path (the plan's "relative names in the database" was not done: the database keeps absolute paths of the private folder, which `AccountMedia.ownedFile` already confines, so no migration was needed). Images are validated from their header (type, 1 to 4096 px a side, 16 MP), size-capped (4 MiB each, 64 MiB together, 512 entries) and decoded and re-encoded by `AccountMediaStore` into new files before the transaction, deleted again if the restore fails; restores never delete image files, so Undo finds them. Preferences: an allow-list (`appearance_v1`, the ten `feature_*` switches, the Home support card, start day of month, hide income, category sort order, plus the five already exported); values are validated; the app lock can be turned on but not off by a backup and the other security settings are not restored; Undo restores the DataStore exactly (an unset key is removed). Tests: `BackupV4UseCaseTest` (round trip of rows, rates, preferences and images; rollback; Undo), `BackupArchiveV4Test`, `BackupPreferencesTest`, `BackupFeatureKeysTest`, `BackupV4AndroidTest` (real Room and image decoder; written, not run here). Not done: garbage collection of image files no account uses (small leak after restores), restoring security settings. **Revised in PR-11.1 (review round):** the reader now enforces the 512-image limit; the writer enforces what the reader accepts (JSON at most 128 MiB, images at most 512 and 64 MiB, otherwise left out and counted, or `TOO_LARGE`), so a backup is never reported saved that would not restore; the exported counts are those of the file; old UTF-16 backups keep their 256 MiB limit (`MAX_LEGACY_JSON_BYTES`); images stored by a restore are removed on any non-commit exit, including cancellation and out of memory; a failed Undo keeps its copy and puts the DataStore back.
- **Priority / Category / Evidence**: P2 / Backup completeness / Verified (code)
- **Where**: `FernWalletCompleteData` (`shared/data/core/.../backup/FernWalletCompleteData.kt`) holds accounts, budgets, categories, loans, loan records, planned rules, settings, transactions, four SharedPreferences flags, tags, tag associations, cards and statements. It does not hold `exchange_rates` (including manual overrides), DataStore preferences (appearance, feature toggles, start day of month is in SharedPreferences but not among the four exported keys), or account logo and background image files. `accounts.customLogoPath` and `backgroundImagePath` store absolute file paths.
- **Problem**: After a restore on a new phone, converted totals differ until rates sync and manual overrides are re-entered; the month start day, appearance and feature toggles reset; account images are gone and their paths point nowhere.
- **Proposal**: Backup format version 3: add manual exchange rates, the full preference set (allow-listed keys, not a raw dump), and an `media/` folder in the ZIP with the account images, referenced by relative name. Importers for versions 1 and 2 stay.
- **Approach**: `BackupArchive` already tolerates extra ZIP entries within its size budget; raise the entry handling to accept `media/*.png|jpg` with a per-file and total size cap, decode each through the same `AccountMediaStore` path used for picked images (never write the bytes as-is), and store relative names in the database going forward.
- **Security and privacy**: image entries are untrusted input: decode, re-encode, bound dimensions (the import path already does this for picked images).
- **Complexity**: M. **Regression risks**: older app versions must refuse version 3 cleanly (they do: `NEWER_VERSION`).
- **Acceptance criteria**: Export then import on an empty install reproduces: every table, manual rates, start day, appearance, feature toggles and account images. A round-trip test compares database dumps.
- **Tests**: `BackupDataUseCaseAndroidTest` round trip; `BackupArchiveRejectionTest` cases for oversized or malformed media entries.
- **Related**: `NEW-01`, `SEC-08`.

#### FIN-10 CSV export details
- **Status**: **Implemented in PR-02.** Backslashes are kept (RFC 4180 quoting only). Every text cell that would start with `=`, `+`, `-`, `@`, tab, carriage return or line feed, after any apostrophes, gets one leading `'`; the import of a Fern export (recognised by its `Tags` column) removes exactly one and reads it with opencsv's `RFC4180Parser`, so a round trip is lossless. Older Ivy exports are read as before. A `Tags` column lists tag names (", " between them); the importer ignores it for now (tag import belongs with PR-10's importer work), and a header with `Tags` stops the importer from reading column 15 as old Ivy colours. Amounts keep every digit the stored `Double` has instead of rounding to cents. The file is written row by row through a buffered writer, and a missing file descriptor is a failure, not a silent success. Deviation: no "safe for spreadsheets" switch, because the prefix is lossless for Fern import and nobody has asked to turn it off. Tested by export-then-parse property tests and examples, and by an export-then-import test through the real `CSVImporter` on Room. A failed read before writing is reported like a failed write.
- **Priority / Category / Evidence**: P3 / Data portability / Verified (code)
- **Where**: `shared/domain/.../usecase/csv/ExportCsvUseCase.kt`: `escapeSpecialChars()` removes every backslash from titles and descriptions; cells starting with `=`, `+`, `-` or `@` are written as they are; tags are not exported; the whole file is built in one `String`.
- **Proposal**: Keep backslashes (CSV quoting does not need them removed). Prefix cells that start with a formula character with a single quote, as OWASP's CSV injection guidance suggests, behind a "safe for spreadsheets" option that is on by default, and make the importer strip that prefix so a round trip is lossless. Add a Tags column. Write through a buffered writer.
- **Complexity**: S. **Tests**: extend `ExportCsvUseCasePropertyTest` with export-import round trips.

### 12.3 Security and privacy

#### SEC-01 App lock: no bypass by timing, configuration or settings
- **Status**: **Implemented in PR-03.** No unauthenticated path: the lock screen never unlocks without a successful prompt, and a device whose screen lock was removed stays locked and explains how to set one (button to security settings). Turning the lock on or off asks for the credential first; without one, a message explains it and nothing changes. The timeout is `LockPolicy` (shared/base) on `SystemClock.elapsedRealtime()`: recorded in `onStop` (not for configuration changes), checked in `onResume` (after the device-credential screen's result, which counts as a fresh authentication), with "Lock after" Immediately, 1 minute (default, as before) or 5 minutes. Prompts are only started when `BiometricManager.canAuthenticate` succeeds and the Activity is started; while a prompt is open the return check waits for its result, but an expired session locks at once on return (it never shows content while waiting), only one request runs at a time (the lock screen's automatic prompt can't overlap a pending Settings request, and a grace-ended prompt is closed, after which nothing it delivers counts and no new request starts until it reports back or 2 seconds pass), a result is accepted only for a request still pending (a late one after the timeout, or for a replaced request, unlocks nothing), the 3-second timer belongs to one request and is cancelled by any new one, and a prompt older than 5 minutes is never waited for, so a lost or never-shown prompt can't keep the lock off; so the order in which the device-credential screen's result and `onResume` arrive doesn't matter; a cancel after the timeout still locks. The pending Settings change lives in `RootViewModel`, so it survives recreation. Removing the screen lock while Fern is open locks it on return; a lock turned on by anything other than the authenticated Settings change (a backup import) locks the app at once. A new process or Activity starts locked. The setting is read live and window privacy follows preference changes at once (`SharedPrefs.changes()`). `BiometricPrompt` is built in `onCreate`, so a result after recreation still arrives; errors leave the app as it was. Deviations: biometric was updated from 1.4.0-rc01 to 1.4.0 (verified on Google Maven) but the classic `BiometricPrompt` API is kept instead of `registerForAuthenticationResult` (same behaviour, less churn; the plan's reason for the launcher, surviving recreation, is met by building the prompt in `onCreate`). Not done: a Robolectric test of the Settings flow (the policy, extras and preference observation are unit- and Robolectric-tested; the prompt itself needs a device).
- **Priority / Category / Evidence**: P1 / Authentication / Verified (code). Carries `docs/SECURITY.md` F2, F3 and part of F4.
- **Where**:
  - `app/.../ui/applocked/AppLockedScreen.kt:127-137`: if `hasLockScreen(context)` is false, `onContinueWithoutAuthentication()` unlocks (`RootActivity.kt:158-160`).
  - `RootViewModel.kt:196-213`: the 60-second timeout is a loop of `delay(1000)` that increments a counter; a cached or frozen process does not run it. `checkUserInactiveTimeStatus` (`:215-222`) then cancels the timer on resume, so the app comes back unlocked.
  - `RootViewModel.kt:59`, `:91`: `appLockEnabled` is read once at first start; switching the lock on in Settings has no effect until the process or Activity is recreated, and `FLAG_SECURE` handling depends on the same field.
  - `SettingsViewModel.kt:321-326`: the switch writes the preference with no authentication, in either direction.
  - `RootActivity.kt:408-411`: `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`.
- **Problem**: The lock can be passed by removing the device's screen lock, by waiting, or by flipping the switch on an unlocked app. A user who enables it believes more than it delivers.
- **Proposal**:
  1. Enabling the lock requires a device credential to exist and a successful authentication. If none exists, explain and link to system security settings; never auto-unlock.
  2. Disabling the lock requires a successful authentication.
  3. Timeout by clock: store `SystemClock.elapsedRealtime()` in `onStop` and compare in `onStart`. Lock immediately if the elapsed time exceeds the setting or if the process was recreated. Offer the timeout as a setting: immediately, 1 minute (current), 5 minutes.
  4. Lock state changes take effect at once: read the preference as a flow.
  5. While locked, compose nothing but the lock screen (already the case) and keep `FLAG_SECURE` set for the whole time the lock is enabled (see `SEC-03`).
  6. Keep `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` as the default: with no encrypted secret to release, a `CryptoObject` adds nothing (see section 19). Offer "require strong biometrics" only if `SEC-08`'s database encryption is ever built.
  7. Use the `registerForAuthenticationResult` API of `androidx.biometric` 1.4.0 (stable 2 December 2026) in place of constructing `BiometricPrompt` by hand.
- **User benefit**: The lock does what its name says.
- **Security and privacy**: this is the point. **Performance**: removes a once-per-second background loop. **Dependencies**: none new. **Complexity**: M.
- **Regression risks**: Locking users out: a device whose credential is removed after the lock was enabled must fail closed but offer a recovery path that does not expose data (explain that a screen lock is required, link to settings). Widgets and shortcuts that launch add-transaction must still land behind the lock.
- **Acceptance criteria**: With the lock on: (a) returning after the timeout always shows the lock screen, including after the process was frozen or killed (tested with a fake clock and with `am kill`); (b) removing the device credential does not unlock the app; (c) the switch cannot be turned off without authenticating; (d) turning it on takes effect without restarting.
- **Tests and verification**: Unit tests for a `LockPolicy` class with an injected clock; Robolectric tests for the settings flow; manual device checks listed in the PR.
- **Related / prerequisites**: `SEC-03`, `SEC-04`, `SEC-09`.

#### SEC-02 "Delete all user data" leaves copies behind
- **Status**: **Implemented in PR-02.** `LogoutLogic` (one wipe at a time) writes and syncs a `wipe-pending` marker before anything is erased and removes it only when every step succeeded. While it exists the app shows nothing but a wipe screen ("Deleting all data…", or "didn't finish" with Try again), backup and CSV imports and import undo are refused, and the reminder workers don't run (they share the wipe's lock), so nothing can be written in between and repeating the whole wipe is safe. Steps: refuse earlier Undo messages and wait for one that is running; under the import lock (waiting at most 30 s for a running import, so an import stuck on a question can't hang the wipe) erase every table in one transaction; then delete the pre-restore copies (kept if the transaction fails), account media, the cache, the legacy preferences file; cancel all work and then all notifications; clear DataStore and SharedPreferences (`commit()`). Outcomes: if the transaction fails on a fresh request, the marker is removed and nothing was erased (Settings says so). If any later step fails, the wallet rows are already gone and the wipe screen stays until a retry, or the next start, finishes it. If the marker can't be written, nothing is erased. Every file deletion is checked. An import that had started reading its file before a wipe is refused afterwards. The widget shows zeros when no wallet exists instead of the last numbers. Tested on Robolectric with real Room, WorkManager and DataStore: rollback (copies kept), marker write failure, a failure after commit (imports and reminders blocked, then finished), consecutive failures, concurrent wipes and a reminder waiting for a wipe, Undo refused. Exported files outside the app are not touched. Not done: the androidTest that lists app directories (the Robolectric tests check each location instead), and a change to the confirmation text. Work that outlives its screen is refused if a wipe ran since it was requested (`LogoutLogic.wipeCount`): widget updates (publishing, and clearing an empty widget, run under the wipe lock; a clear is skipped if a wallet exists by then), the saves that create rows (transaction save and duplicate, planned-payment save), account, category, loan and loan-record creation and editing, tag creation, editing and association, and the loan transactions created right after a loan or record. Pay, skip and the deletes only touch rows that exist, so they can't restore erased data. The wipe screen stays up until the back stack has been reset to onboarding. Residual risk: on power loss right after the commit, the marker's directory entry may not be on disk yet (the file is synced, its directory isn't), so leftover files would stay until the next *Delete all data*.
- **Priority / Category / Evidence**: P1 / Privacy / Verified (code)
- **Where**: `temp/legacy-code/.../LogoutLogic.kt` (`deleteAllData`, then DataStore and SharedPreferences are cleared). Not removed: `files/pre-restore/pre-restore-*.zip` (up to three full plain copies of the wallet, `PreRestoreSnapshots.kt`), the cached UPI QR image, WorkManager jobs, posted notifications other than card reminders, Glance widget state (`balance_v2`, `income_v2`, `expense_v2` in the widget's preferences). The 13 deletes are not one transaction (`FIN-05`).
- **Problem**: After the user chooses to erase everything, earlier wallets remain on disk and "Undo import" could bring one back; the home-screen widget can keep showing the old balance until its next update.
- **Proposal**: A `WipeAllDataUseCase`: one DB transaction for all tables, then delete pre-restore snapshots, media, caches, cancel all unique work, cancel all notifications, reset widget state and trigger a widget update. Say in the confirmation exactly what is erased and that exported backup files outside the app are not touched.
- **Complexity**: S. **Acceptance criteria**: After the wipe, the app's `files`, `cache`, `databases` and `shared_prefs` directories contain no user data (asserted in an androidTest that lists them); widgets show the empty state.
- **Tests**: androidTest as described.
- **Related**: `FIN-05`.

#### SEC-03 Screen privacy that the user controls
- **Status**: **Implemented in PR-03.** Settings has "Hide in recent apps" (on by default while the app lock is on) and "Block screenshots". Hide uses `setRecentsScreenshotEnabled(false)` on API 33+ and `FLAG_SECURE` below (the setting says that it also blocks screenshots there); block is `FLAG_SECURE` for the whole session. The focus-loss toggling is removed. Compose dialogs and sheets inherit the flag (`SecureFlagPolicy.Inherit`); the Material date and time pickers are separate windows that show only dates. Verification is manual (checklist in the PR).
- **Priority / Category / Evidence**: P2 / Privacy / Verified (code). Carries F5.
- **Where**: `RootActivity.onWindowFocusChanged` (`:359-369`) sets `FLAG_SECURE` only when the lock is enabled and the window has lost focus, and clears it otherwise.
- **Problem**: Toggling the flag on focus loss is timing-dependent (the recents thumbnail may be captured before the flag applies), and users without the app lock get no protection in recents.
- **Proposal**: Two independent settings under Privacy and security: "Hide app content in recent apps" (on by default when the app lock is on) and "Block screenshots". The first uses `Activity.setRecentsScreenshotEnabled(false)` on API 33+ and a constant `FLAG_SECURE` below that. The second sets `FLAG_SECURE` for the whole session. Dialog and sheet windows need the flag too if Material sheets are used (`MOT-03`).
- **Complexity**: S. **Acceptance criteria**: With "hide in recents" on, the recents card shows no financial content on API 28, 33 and current. **Verification**: manual on three API levels; cannot be checked in CI.

#### SEC-04 Notifications that do not leak on the lock screen
- **Status**: **Implemented in PR-03.** Card reminders are `VISIBILITY_PRIVATE` with a public version "A card payment is due" (no name, amount or date); while the app lock is on, that text is used everywhere, and turning the lock on, from Settings or a backup import, quietly replaces reminders already in the shade with the redacted text (in place, so none is lost; one that can't be replaced is removed). Building, posting, cancelling and redacting card reminders hold one lock; redaction also covers readable reminders posted in the last 2 seconds that Android may not list yet, and a cancelled reminder never comes back. Tested on the built `Notification` and on posted notifications (Robolectric). The daily transaction reminder shows only generic text and is unchanged. Planned-payment reminders (`NEW-02`, PR-07) follow the same rules.
- **Priority / Category / Evidence**: P2 / Privacy / Verified (code). Carries F8.
- **Where**: `CreditCardReminderWorker.show` builds a notification with card name, amount and due date and no visibility setting or public version.
- **Proposal**: `setVisibility(VISIBILITY_PRIVATE)` with a public version that says "A card payment is due" (no name, no amount). When the app lock is enabled, use the redacted text everywhere. Same rule for the planned-payment reminders in `NEW-02`.
- **Complexity**: S. **Tests**: unit test on the built `Notification` (visibility and public version text).

#### SEC-05 Exported components and intent input
- **Status**: **Implemented in PR-03.** The add-transaction extra is read as a string through `TransactionType.entries`; `getSerializableExtra` is gone, and any exception while reading extras counts as no extra (unit-tested with a malformed intent). `RootActivity` is `singleTask` and handles `onNewIntent`; widgets, shortcuts and the tile reuse the running instance (widgets no longer use `CLEAR_TASK`), and `onNewIntent` only navigates, so the lock screen stays on top and nothing opens before onboarding, the disclaimer or an unfinished wipe; an intent that arrives while the first start is still navigating is handled after it. The tile opens Add expense. `taskAffinity` is unchanged (F15: no need shown). Not done: the `dumpsys activity` smoke-test step (needs an emulator; in the PR checklist).
- **Priority / Category / Evidence**: P2 / Platform interaction / Verified (code); second item Inferred. Carries F6, F7, F15.
- **Where**: `RootViewModel.handleSpecialStart` (`:128-134`) calls `intent.getSerializableExtra(...)` on an exported activity and catches only `IllegalArgumentException`. `PaymentTileService.startRootActivity` starts `RootActivity` with `FLAG_ACTIVITY_NEW_TASK` only, while launcher aliases are the task roots.
- **Problem**: Another app can send an intent whose extras fail to unparcel and crash the app (a nuisance, not a data leak). The tile may stack a second `RootActivity` on the existing task; both instances would share the singleton `Navigation`, and the new one calls `resetBackStack()`. This second point was not tested.
- **Proposal**: Read only a string extra and map it through `TransactionType.entries`; wrap extra access so any unparcelling error is treated as "no extra". Give `RootActivity` `launchMode="singleTask"` and handle `onNewIntent` for the add-transaction action, so shortcuts, widgets and the tile always reuse one instance. Set an empty `taskAffinity` only if testing shows a need (F15).
- **Complexity**: S. **Acceptance criteria**: `adb shell am start` with a malformed extra does not crash; tile, shortcut and widget launches leave exactly one activity in the task (`dumpsys activity`).
- **Tests**: Robolectric intent tests; a smoke-test step in `scripts/ci/smoke_test_apk.sh`.

#### SEC-06 Network: minimal, bounded and optional
- **Status**: **Superseded by owner decision 3 (24.4), PR-05, then narrowed by decision 9** (`INTERNET` for the logo import only). Instead of bounding the network, Fern has none. Removed: Ktor and its OkHttp engine, the exchange-rate feed and sync use case, the GitHub releases and contributors API calls, remote avatars, `INTERNET` and `ACCESS_NETWORK_STATE` (including the WorkManager one, via `tools:node="remove"`). `check_apk_policy.py` has a `forbidden_permissions` rule and an `--aab` check, run on CI's release build and in `release.yml` (since decision 9, `INTERNET` is allowlisted for the logo import). No `network_security_config.xml` (nothing to configure) and no host allowlist test (no hosts). Links still open the browser, only on a tap.
- **Priority / Category / Evidence**: P2 / Network / Verified (code). Carries F12.
- **Where**: Outbound calls: exchange rates on every launch (`MainViewModel.kt:55-58`) and from Home, Settings, Onboarding and Exchange rates; GitHub API for Releases and Contributors when those screens open, plus avatar images loaded by Coil on the Contributors screen. No `networkSecurityConfig` file; `usesCleartextTraffic="false"`.
- **Proposal**: (1) An **offline mode** switch (`NEW-07`): when on, no component makes a request and the screens that need the network say so. (2) Sync rates at most once per interval, not on every launch. (3) Timeouts and debug-only logging (`PERF-10`). (4) Sanity checks on rates (`FIN-08`). (5) An explicit `network_security_config.xml` that states cleartext is not permitted and that only system trust anchors are used in release, so the policy is visible and enforced by lint. (6) Keep `PRIVACY.md` listing every host; add a unit test that fails when a new host string appears in production code without a matching entry in an allowlist file.
- **Not proposed**: certificate pinning (section 19).
- **Complexity**: S to M. **Acceptance criteria**: With offline mode on, an instrumented test with a failing-on-use network engine passes through launch, Home and Settings.

#### SEC-07 Platform configuration clean-up
- **Status**: **Implemented in PR-03.** `dataExtractionRules` exclude everything from cloud backup and device transfer (Fern's own backup is unaffected). `ui-tooling` is `debugImplementation` (`ui-tooling-preview` stays), so `PreviewActivity` left the release APK and `apk-policy.json`. `security-crypto` and `play:app-update` are removed (no references). All 25 `printStackTrace()` calls and the 3 `android.util.Log` calls use Timber (no tree in release); R8 strips `Log.v/d/i`. The file creator uses `application/zip` for backups and `text/csv` for exports and no longer passes a file path as `EXTRA_INITIAL_URI` (it expects a document URI).
- **Priority / Category / Evidence**: P2 / Configuration / Verified (code). Carries F9, F10, F11, F16.
- **Items**:
  - Add `android:dataExtractionRules` excluding everything from cloud backup and from device-to-device transfer, or deliberately allow device transfer; today `allowBackup="false"` leaves device-to-device behaviour to the manufacturer on Android 12+. Decide and document. The safer default for a finance app with its own backup feature is to exclude both.
  - Move `compose-ui-tooling` to `debugImplementation` and keep `ui-tooling-preview` in `implementation`, which removes the exported `PreviewActivity` from release and its entry from `apk-policy.json`.
  - Remove `androidx.security:security-crypto` (unused, and every API in it is deprecated as of 1.1.0) and `com.google.android.play:app-update` (unused).
  - Replace `printStackTrace()` (27 calls) and `android.util.Log` (3 calls) with Timber, which is a no-op in release; add R8 rules that strip `Log.v/d/i` as a second line of defence.
  - `RootActivity.createFileLauncher` passes a `java.net.URI` as `DocumentsContract.EXTRA_INITIAL_URI` (`:320-324`), which expects an `android.net.Uri`, and sets the MIME type `application/csv` for every created file including ZIP backups. Fix both.
- **Complexity**: S each. **Tests**: APK policy check; lint.

#### SEC-08 Optional encryption: backups first, database only on request
- **Priority / Category / Evidence**: P2 for encrypted backups, P3 for database encryption / Cryptography / Proposal
- **Rationale**: A backup file leaves the device (Downloads, cloud drive, messaging app) and loses the protection of Android's file encryption. That is where encryption helps most. The on-device database is already protected at rest by the platform.
- **Proposal A (P2), password-protected backups**: Optional. The user sets a password at export. Format: a small header (magic, version, KDF parameters, salt, nonce) followed by AES-256-GCM over the existing ZIP bytes. Key from the password with PBKDF2-HMAC-SHA256 at the iteration count OWASP currently recommends (600,000) using `javax.crypto` only, so no dependency is added. Argon2id would be stronger per unit of time but needs a native or third-party library; not worth a dependency here. Authentication tag failure maps to a new `ImportFailure.WRONG_PASSWORD_OR_CORRUPTED`. No password recovery; say so plainly at export.
- **Proposal B (P3), database encryption**: Only if users ask for protection against forensic access to an unlocked or rooted device. SQLCipher for Android (community edition, BSD-style licence, 4.21.0, supports Room 2 and 3) with a random key wrapped by an Android Keystore key. Costs: a native library of several megabytes per ABI, 5 to 15 percent overhead by the vendor's own estimate, a one-time re-encryption migration that must not lose data, and key-loss scenarios when Keystore keys are invalidated. Not recommended as a default (section 19).
- **Status**: **Proposal A implemented in PR-11**; B is still only a proposal. File: 8 byte magic, version, KDF id, cipher id, flags, iteration count, salt, nonce, then AES-256-GCM ciphertext and tag, with the whole header as authenticated data; PBKDF2-HMAC-SHA256, 600,000 iterations (read bound 100,000 to 2,000,000), 16 byte salt and 12 byte nonce from `SecureRandom`, password NFKC and UTF-8, only `javax.crypto`. One message, not chunks: decryption authenticates everything before the archive is parsed; a wrong password and any change (every single byte flip, truncation, appended or spliced bytes) end as `WRONG_PASSWORD_OR_CORRUPTED` with nothing written. `PASSWORD_REQUIRED` asks for the password, and a wrong one asks again with an explanation. Vectors from an independent implementation (`generate_vectors.py`), NIST test case 16 and RFC 7914 are committed. Passwords are never logged, saved in instance state or written to a file; char arrays are wiped (the text field's `String` can't be). Limit: a protected file is held in memory twice while it is opened. Full specification and threat model: `docs/BACKUP_FORMAT.md`. **Revised in PR-11.1:** the password is copied at every hand-over and wiped by its owner (also when the file picker is cancelled); 8 to 1,024 characters is enforced by the dialogs, the controller and `BackupCrypto`; an encrypted export is streamed without joining the header and ciphertext, and the container limit equals what the reader accepts. A protected export in the previous format can only be opened by a Fern that knows password protection, and the dialog says so.
- **Complexity**: M for A, L for B.
- **Acceptance criteria (A)**: Round trip with a password; wrong password and any single flipped byte are both rejected with no partial import; unencrypted backups still import; test vectors are committed.
- **Tests**: JVM unit tests with fixed vectors; fuzz-style test flipping random bytes; `BackupArchiveRejectionTest` extended.
- **Related**: `FIN-09`, `NEW-01`.

#### SEC-09 Widget privacy
- **Status**: **Implemented in PR-03, reduced.** The balance widget shows no amounts while the app lock or "Hide balance" is on, and then doesn't calculate or store any (so nothing stale can reappear); its add buttons stay. It refreshes when either setting changes (Settings or Home), rechecks them just before publishing, and publishing still runs under PR-02's wipe guard. Rejected: a separate "show amounts on widget" option at placement (needs a widget configuration activity; "Hide balance" already is the switch).
- **Priority / Category / Evidence**: P3 / Privacy / Verified (code)
- **Where**: `WalletBalanceWidget.kt`: the balance is hidden only when the app lock is enabled. The "Hide balance" setting is ignored.
- **Proposal**: The widget follows "Hide balance" too, and offers its own "show amounts on widget" option at placement. **Complexity**: S.

### 12.4 Supply chain and build integrity

Reviewed and judged good: SHA-pinned actions, wrapper validation with a pinned distribution checksum, SBOM generation and OSV scan, dependency review, CodeQL, gitleaks, zizmor and actionlint, APK manifest allowlist, signed and attested releases, JitPack restricted to one group. No change proposed except:

- `SUP-01` (P3): Gradle dependency verification remains off by decision (`docs/SECURITY.md`). Re-check whether Dependabot now updates `verification-metadata.xml`; if it does, enable verification for the release build only.
- `SUP-02` (P2) **Done in PR-13, differently from the proposal.** The only caller of the review library was unreachable (`rateUsCard()` was in no list, `reviewFernWallet()` had no other caller), so it was deleted with `review-ktx`, `play-services-tasks` and `kotlinx-coroutines-play-services` instead of being moved behind the `play` flavor. The `play` and `foss` flavors exist (same ID and code; signed by one key here, which says nothing about F-Droid's own key: `docs/STORE_DISTRIBUTION.md`), and the `foss` build fails if a `gms`, `play` or `firebase` library reaches its classpath. Original text: Proprietary Google Play libraries (`review-ktx`, `app-update`, `play-services-tasks`, `kotlinx-coroutines-play-services`) are in every build. Move the in-app review call behind a `play` product flavor and ship a `foss` flavor without them for GitHub and F-Droid. `STORE_DISTRIBUTION.md` already names this as the blocker for F-Droid.

---

## 13. Existing feature improvement matrix

Verdicts: Preserve, Polish, Fix, Improve, Extend, Simplify, Redesign, Consolidate, Replace, Remove. A feature can have more than one.

| Feature | Verdict | What was found | Action |
|---|---|---|---|
| Home dashboard | Polish, Redesign (list) | Good header; low list density; full reload on every change | `DSN-03`, `DSN-04`, `PERF-03` |
| Accounts | Fix, Redesign (visuals) | Deletion orphans transfers and never asks about them; colour-block cards | `FIN-02`, `DSN-05` |
| Income, expense, transfer entry | Improve | Fast keypad-first flow worth keeping; silent failures; chained modals | `INT-01`, `INT-03`, `MOT-03`, `FIN-06` |
| Transaction history | Redesign (rows), Extend | No multi-select, no filters outside Reports | `DSN-03`, `NEW-04`, `NEW-06` |
| Credit cards, statements, pay flow | Preserve | Best-built feature | Minor polish only |
| Card reminders | Fix | Permission never requested; content visible on lock screen | `REL-01`, `SEC-04` |
| Categories | Polish | Works; compact mode hidden behind a flag | `DSN-05` |
| Tags | Improve | Not exported to CSV, not searchable, associations not cleaned when a transaction is deleted | `FIN-10`, `NEW-04`, `FIN-05` |
| Budgets | Improve, Extend | A budget is a name, an amount and lists of category and account ids (`BudgetEntity`); no period, no history, no rollover | `NEW-08`, visual refresh |
| Planned and recurring payments | Fix, Extend | Occurrences run out; no due reminders | `FIN-04`, `NEW-02`, `NEW-05` |
| Loans | Polish | Works; `LoanTransactionsCore` (344 lines) has no tests; delete is not atomic | `FIN-05`, `TST-01`, `DSN-02` |
| Savings goal ("buffer") | Simplify | One number (`settings.bufferAmount`) shown as "Savings goal" with "Left to spend". It is a minimum-balance buffer, not a goal with progress over time | Rename to what it does ("Keep at least") or grow into real goals later (`NEW-13`, P3). Do not present it as both |
| Reports | Improve | Opens to "No Filter"; no trend view | Default filter, chips, `NEW-03` |
| Pie chart statistics | Polish | Custom canvas chart, adequate | `MOT-06` |
| Balance screen | Replace | Two numbers | `NEW-03` |
| Search | Extend | Title and description only; loads everything per keystroke | `NEW-04`, `PERF-04` |
| Multi-currency | Fix | Scale bug; silent 0 or 1:1 fallback | `FIN-01`, `FIN-03` |
| Exchange rates | Improve | No date, no sanity check | `FIN-08` |
| Backup and restore | Preserve, Extend | Solid import; incomplete content; manual only | `FIN-02`, `FIN-09`, `NEW-01`, `SEC-08` |
| CSV import (manual, with review) | Preserve | All-or-nothing with preview | none |
| CSV import (app presets: Money Manager, Wallet, Spendee, Monefy, One Money, Bluecoins, KTW, Fortune City, Financisto, Ivy) | Consolidate | Uses the old `CSVImporter` (`temp/legacy-code/.../csv/CSVImporter.kt:148`, `:481`, `:534`): row-by-row saves, no review, no transaction, failures only logged | Turn each preset into a column mapping for the reviewed importer; delete `CSVImporter` |
| CSV export | Improve | See `FIN-10` | `FIN-10` |
| Widgets | Improve | Unreliable update path; ignores "Hide balance"; two near-identical add-transaction widgets | `PERF-09`, `SEC-09`; merge the two RemoteViews widgets into one resizable Glance widget |
| Quick Settings tile | Fix, Improve | `PaymentTileService` only opens the app; the name suggests more | Open "Add expense" directly, through the lock; `SEC-05` |
| App shortcuts | Preserve | Three static shortcuts work through the lock | none |
| Daily reminder | Improve | Fixed at 20:00, three random texts, hard-coded title | Let the user pick the time; `REL-01` |
| App lock | Fix | See `SEC-01` | `SEC-01`, `SEC-03` |
| Appearance | Preserve, Extend | Strong | `DSN-06` |
| App icon picker | Preserve | Four aliases plus themed icon | none |
| Settings | Redesign (structure) | One long list | Section 7 |
| Advanced features (9 toggles) | Consolidate | Flags such as compact cards and standard keypad are preferences, not experiments | Move into the relevant Settings sections; make compact the default with `DSN-05` |
| Onboarding | Polish | Leftover `LOGIN` state name; import of a backup is offered on the path step | Section 7 |
| Customer-journey cards on Home | Simplify | Includes a "rate us" card that calls the Play in-app review API | Keep useful prompts (adjust balance, add planned payment, pin widget); drop "rate us" from the FOSS flavor (`SUP-02`) |
| Help and Support, Support My Work | Preserve | Clear | none |
| Releases and Contributors screens | Replaced (PR-05) | Only network use besides rates | Releases shows the bundled CHANGELOG.md; contributors are credited on Attributions with a browser link to GitHub; the Contributors screen and module are removed |
| Hide balance, hide income | Preserve, Extend | Not applied to the widget | `SEC-09` |
| "Transfers as income / expense" | Preserve | Changes how totals are computed in some paths only (`includeTransfersInCalc` in `WalletAccountLogic`) | Define it once in the ledger (`ARCH-02`) and explain it in the setting's description |
| Start day of month | Preserve, Fix | Not in backups; widget may ignore it in a cold process | `FIN-09`, `PERF-09` |
| Language | Preserve | Uses the system per-app language screen | `DSN-09` |
| Leftovers of cloud sync | Remove | `users` table, `isSynced` and `isDeleted` columns, `deleteCloudUserData` and `cloudLogout` events (`SettingsViewModel.kt:376-386`), `attachmentUrl`, `dataBackupCompleted` | Remove dead UI and code paths. Keep the columns: old backups contain them |

---

## 14. Recommended new features

Selection rule: a feature is recommended only if it uses data the app already has, works fully offline, needs no account, and does not duplicate something that exists. Each was checked against the code for overlap.

### 14.1 Recommended

#### NEW-01 Scheduled local backups
- **Priority**: P1. **Why**: the app's own disclaimer tells users backups are their responsibility, and today a backup happens only when the user remembers. Device loss is the most likely way to lose everything.
- **What**: The user picks a folder once through the system folder picker; the app keeps a persisted permission and writes a dated backup there on a schedule (daily or weekly), keeps the last N files, and shows "Last backup: 2 days ago" in Settings with a warning after a set age. A cloud-synced folder chosen by the user (a Drive or Nextcloud folder exposed by its app) gives off-device copies without the app touching the network.
- **Overlap**: reuses `BackupDataUseCase.exportToFile`. A legacy "GitHub auto backup" worker was removed upstream (`DisableGitHubAutoBackupMigration`); this is its local, account-free replacement.
- **Correctness**: export already runs in one read transaction. Verify each written file by reading it back with `BackupArchive.readJson` before deleting older ones.
- **Privacy**: files are plain unless `SEC-08` proposal A is enabled; recommend enabling it when the folder is cloud-synced, and say so in the UI. The backup password for scheduled runs has to be stored; keep it wrapped by an Android Keystore key and explain the trade-off, or schedule only unencrypted backups and leave encrypted ones manual. Decide with the owner.
- **Performance**: a periodic `CoroutineWorker` with `requiresBatteryNotLow`; no network constraint.
- **Dependencies**: none new (WorkManager, Storage Access Framework). **Complexity**: M. **Maintenance**: low.
- **Status**: **Implemented in PR-11** (owner decision 7 taken as requested: the password is kept Keystore-wrapped, with explicit consent, and a run never falls back to plain text). `AutoBackupRunner` builds the backup in memory while no restore or wipe writes the wallet, writes `<name>.part` in the folder chosen with the system folder picker, reads it back (size, SHA-256, and as a restorable backup with the same counts), renames it only then (again with the wallet held, so a wipe in between leaves no pre-wipe file) and only then deletes older files with Fern's own names beyond the newest 3, 5, 10 or 30. Failure or cancellation deletes the `.part` and keeps every earlier file; a killed process's `.part` is removed by the next run. Handled and shown with a reason: revoked permission, full folder, write failure, failed verification, unreadable password, out of memory, a restore holding the wallet. WorkManager: unique periodic work (daily or weekly, battery not low, no network) and a unique "Back up now"; "Delete all data" cancels it, gives the folder back, deletes the password and key. Screen: Settings > Automatic backups (status with a warning when late, folder, schedule, number kept, password protection with a consent dialog and a confirmation before going back to plain files). Reuses `BackupDataUseCase`. Not done: a notification on failure (status is in Settings only), a restore picker inside the app (the system file picker opens the folder), device-level testing of real providers (Drive, Nextcloud) beyond a fake folder with failure injection, grouping Settings into a "Data and backup" section (it is still one list). Tests: `AutoBackupRunnerTest`, `AutoBackupControllerTest`, `CredentialWrapperTest`, `AutoBackupWorkTest` (real WorkManager under Robolectric), `BackupDialogsTest`, Paparazzi goldens. **Revised in PR-11.1:** settings and the saved password change atomically (`AutoBackupStore.transaction`, a revision); a run publishes only if the revision is unchanged, so turning encryption on, changing the password or the folder during a run never publishes a stale or plain file (`Superseded`, re-run at most 3 times); the wallet lock is held only while the bytes are built, never during provider writes; publishing is crash-safe for providers with rename (`.part`, then rename) and without (a `.incomplete` marker deleted last), and unfinished files are never counted or kept by retention; folder access that can't be kept is refused; errors are shown. Switching off keeps the folder grant on purpose (switching on again needs no new choice); choosing another folder or "Delete all data" releases it.
- **Placement**: Settings, "Data and backup".
- **Acceptance**: A scheduled run produces a restorable file; revoked folder permission is detected and shown; retention never deletes the only good backup.
- **Tests**: WorkManager test with `TestListenableWorkerBuilder`; fake `DocumentFile` tree.

#### NEW-02 Due reminders for planned payments
- **Priority**: P1. **Why**: the app tracks due dates and already has "Upcoming" and "Overdue" sections, but only credit cards notify.
- **What**: Optional notification on the due day (and N days before) per rule or globally, grouped into one summary when several are due, with "Mark paid" and "Skip" actions that go through the app lock when it is on.
- **Overlap**: generalize `CardReminderPlanner` and `CreditCardNotifications` into one reminder planner; one daily worker instead of two.
- **Correctness**: depends on `FIN-04` (occurrences must exist). **Privacy**: `SEC-04` rules. **Dependencies**: none. **Complexity**: M.
- **Placement**: Planned payment editor and Settings, "Notifications".
- **Acceptance**: A rule due today produces exactly one notification; paying it removes the notification.
- **Status**: **Implemented in PR-07.** One reminder per unpaid planned transaction (not per rule, and not one summary: each can be paid or skipped on its own) on the channel "Planned payments" (`PLANNED_PAYMENT_DUE`). Setting: Settings, Planned payment reminders: off, on the due day (default), or also 1, 3 or 7 days before (`planned_reminder_days`, in backups; it needs "Show notifications" and the system permission). `PlannedPaymentReminderPlanner` (pure, next to `CardReminderPlanner`) decides; `PlannedPaymentReminders.sync()` posts and cancels from the data on every run, so pay, skip, edit, delete, restore and rule changes all end or move a reminder: the daily worker (the card worker, now also the top-up, 12 h) and a debounced Room invalidation hook on `transactions` and `planned_payment_rules` (`FernAndroidApp`) call it, pay and skip cancel at once, and changing the setting syncs at once. Dedup: the planner's key (payment id, kind) is stored in preferences, pruned to the payments still in the window and marked only after the system accepted the notification, so a blocked or permission-less run is retried; a notification has tag `pp_<id>`, so re-posting replaces it. `CreditCardNotifications` is shared (one lock for posting, redacting and cancelling; redaction covers `pp_` reminders), and `reminderNotification` is the one builder with the card privacy rules: private lock-screen version "A planned payment is due", everything redacted while the app lock is on and when it is turned on (`RootViewModel.onPreferenceChanged`), `FLAG_IMMUTABLE` on every PendingIntent, no exact alarms. Each button's intent carries the full payment UUID and the action in its data (`fern://planned-payment/<uuid>/<action>`), so two PendingIntents can never merge through a request-code hash collision (`FLAG_UPDATE_CURRENT` would have handed one payment's button the other's id). A shown reminder whose text changed (an edited amount, title or date) is updated in place without an alert, one that was dismissed is not shown again, and a lock-redacted one is never compared or rewritten. `sync()` runs on the IO dispatcher; `syncSafely()` (hook and Settings) logs a failure and rethrows cancellation. The imported setting must be one of the values Settings offers (`SharedPrefs.PLANNED_REMINDER_DAY_OPTIONS`: off, 0, 1, 3, 7), else it is ignored. **Buttons**: "Mark paid" and "Skip" are activity PendingIntents to `RootActivity` carrying the action and the transaction id as strings; `RootViewModel` keeps one pending request, registered on the main thread, and runs it once when the session is verified unlocked: at once if the app is unlocked and was not out of sight (`LockPolicy.isAway` false: no resume will follow), after the return check in `onReturned` if it was (that check locks an expired session first), or in `onAuthenticated` if the lock screen is up; a cancelled or failed authentication drops it; onboarding, the disclaimer and an unfinished wipe block it, and it runs under the wipe lock. Skip from a notification shows the same Undo. The id is a random UUID that only the notification carries: no further token. Wipe: notifications are cancelled, the dedup key and the setting are removed with the preferences. Not done: a grouped summary notification when several are due (Android groups them itself beyond four), per-rule settings (they would need a column and a migration), repeating a missed reminder, reminders for overdue payments. Limits: WorkManager is inexact, so a reminder can come hours late in Doze or battery saver, and the due day is judged by the clock when the worker runs. Tests: `PlannedPaymentReminderPlannerTest`, `PlannedRemindersTest` (Robolectric: once only, also after a dismissal, advance and due-day, pay, skip, edit, delete, off, blocked permission, lock redaction, redaction of a shown one, immutable activity intents, crafted intents), `PlannedPaymentRequestTest` (lock waits, cancel drops, expired session, running app).

#### NEW-03 Net worth and cash-flow trends
- **Priority**: P2. **Why**: the app answers "what is my balance now" and "what did I spend this month", not "am I doing better than three months ago". The data is all there, and credit cards already make liabilities explicit.
- **What**: (a) Net worth over the last 6, 12 or all months: assets, liabilities (cards, loans borrowed) and net, as a line or stacked bar. (b) Income against expense per month with the difference. (c) Category spend for this period against the average of the previous three. Replaces the Balance screen and becomes the first card in Reports.
- **Overlap**: replaces `BalanceScreen`; reuses Reports filters.
- **Correctness**: month-end balances come from the ledger (`ARCH-02`); foreign-currency history is valued at current rates unless historical rates exist, and the screen must say so (`FIN-08`).
- **Performance**: one grouped SQL query per series with `PERF-02` indexes; cache per month, invalidate on write.
- **Dependencies**: none required. If axes, markers and scrolling are needed beyond the existing canvas charts, Vico (Apache-2.0, Compose-native, `minSdk` 24) is the candidate; evaluate before adding.
- **Complexity**: M to L. **Placement**: Reports tab and the Home balance long-press destination.
- **Status**: **Implemented in PR-12 (Part B).** The Balance screen is now "Net worth and cash flow" (`feature/balance`, same route, so Home's balance long-press and click lead to it) and a card with the six-month net worth trend is the first item of Reports (it opens the screen; it follows "Hide balance"). **Series**: 6 months, 12 months or all history (at most 480 periods, older history is the opening balance); assets, liabilities and net worth at each period end, income against expenses per period, and spending per category in the current period against the mean of the previous three that have history (a period before the first transaction is unknown, not zero; with no earlier period there is no average). The "months" are Home's: the start-day setting applies, the last period ends now (so the last point equals Home's balance). **Rules** (`InsightsCalculator`, pure, `shared/domain`): an account's balance at a period end is the opening rows plus the periods up to it (income and transfers in minus expenses and transfers out, each transfer side at its own amount, only transactions that happened, so planned and future-dated ones are in no period); a credit card's opening outstanding is subtracted from the period it started in; net worth counts accounts in the balance (a balance below zero, an overdraft or a card, is a liability); cash flow counts accounts in the balance and every credit card, never transfers; loans add what is still outstanding at that date (borrowed: liability, lent: asset; principal and increase/decrease records, as the Loans screen, interest never); "after planned payments" is today's net worth with the unpaid planned transactions due in the next 30 days (and overdue ones) applied. **Currencies**: values are converted at today's rate (`RateTable`, the same arithmetic as `exchange`, DECIMAL128); an account or loan with no usable rate is left out of every figure and named in the notice, never zero or one to one; when anything was converted the screen says past months use today's rates (there is no rate history, `FIN-08`). **Queries** (`InsightsSql`): one grouped statement per series, whatever the number of months: the periods are a `VALUES` table joined to `transactions` with `CROSS JOIN ... INDEXED BY index_transactions_dateTime`, result one row per period, account and kind (the transaction mapper's exclusions, non-positive amounts, self transfers, transfers without both accounts, are applied in SQL); bounds are computed in Kotlin with the zone's own rules. Left to choose, SQLite built a temporary index of the whole table (1.9 s for ten years, 100,000 rows); with the hints it is 0.2 s. **Cache** (`InsightsRepository`): results are kept until Room reports a commit to `transactions`, `accounts` or `credit_cards` (any writer: edit, Undo, import, wipe); a result read while a write lands is not stored; the newest period ends at the clock, so it is keyed by its start (the moving end is not part of the key) and an entry also remembers the instant it was read for and the date of the next settled transaction after it: it is served while the clock is inside that window and read again when a transaction dated in the future falls due, so figures stay exact without a write; the key includes each period's index (the same four periods are 2 to 5 of six months and 8 to 11 of twelve); at most 16 entries are kept, the least recently used going first (`InsightsCacheRoomTest`); a read first asks Room to deliver pending notifications, which uses `InvalidationTracker.refresh`, an API Room marks for its own use (lint `RestrictedApi`, suppressed in one place; `InsightsRoomTest` fails if an upgrade changes it). Rates are not cached, so a changed rate needs no query. **Charts** (`shared/ui/core`, `TrendLineChart`, `TrendBarChart`): custom canvas, see `MOT-06`. **Vico evaluation**: not added. What the screens need (a line of up to 480 points with two labelled axes, a selected-month marker, grouped bars that scroll when there are more than 12) is about 300 lines on `Canvas` and shares colours, motion and reduced motion with the rest of the app; Vico would add a dependency, its own theming and its own animation to bridge to `FernMotion`, and its accessibility support would still need the same summary, actions and text list. Revisit if zoom, panning over years or stacked areas are wanted. **Tests**: `InsightsCalculatorTest` (rules above, float noise, rounding), `InsightPeriodsTest` (start day, clamping, clock changes, caps), `InsightsRoomTest` (every period end against the ledger's functions on the history cut there, every period's income and expense against `Ledger.load`, a card's opening, hidden accounts, a currency without a rate, future-dated and planned rows, loans, a write after the first load), `LargeWalletRoomTest` (100,000 transactions, plan checked, printed times), `BalanceViewModelTest` (a newer span replaces a slower older one, retry, hide balance), `InsightsScreenTest` (figures, note only when converted, month rows, chart actions for TalkBack, hidden amounts absent from text and descriptions, reduced motion), `BalancePaparazziTest` (light, dark, hidden), `TrendChartMathTest`. **Not done**: a device run of the chart gestures and TalkBack; a per-month result cache (a write can touch any month, so the whole series is recomputed); the 6/12-month series still sum the whole opening history once (about 0.2 s at 100,000 rows; a stored running balance would remove it).

#### NEW-04 Search with filters
- **Priority**: P2. **What**: Search across title, description, category, account, tag and amount (exact or range), with chips for type, date range, account and category; recent searches kept on device. Shares one filter model and one SQL builder with Reports, so "save this search as a report" is free.
- **Overlap**: merges Search and the Reports filter overlay into one filter component. **Dependencies**: none. **Complexity**: M. **Related**: `PERF-04`.
- **Status**: **Implemented in PR-12 (Part A).** `TransactionFilter` (`shared/data/core`, plain data) and `TransactionFilterSql` (one parameterized statement, every value bound; a list longer than 40 is one delimited argument, and the exchange rates of an amount filter are one delimited string looked up by currency code, so neither a long list nor a long rate table can reach SQLite's variable limit) are used by Search and Reports; `TransactionRepository.findAll(filter, amountContext)` maps the rows and applies the exact text rule. Dimensions: text (title or description, several terms, excluded terms), type, account (a transfer matches either end), category (including "no category"; Reports keeps its rule that a category filter never removes a transfer, Search does not), tags (any included, none excluded), date range (a row's own date: happened, or due while unpaid; both bounds inclusive, which fixes a transaction at exactly the first instant of a period being left out of Reports), exact or ranged amount. **Amounts** are in the base currency: `amount / rate` in SQL with the stored rates, compared with a 1e-9 tolerance; a transfer into a selected account from outside the selection counts what arrived in the receiving currency (`amountForFilter`, which stays as the reference the tests compare with); a currency without a usable rate is in no range and is named. **Unicode and PERF-04** unchanged: SQL only narrows with the escaped, widened `likePattern` (moved here), `matchesText` decides (root-locale lower case; Reports used the device locale before, which broke Turkish `I`); 150 ms debounce and one running query, cancelling the coroutine interrupts the statement; typing, chips and a refresh caused by a committed change or an Undo elsewhere share that one job, and a result is shown only when all of it was read, so an older result never replaces a newer one; a null or blank account currency is the base currency in amounts; any asset code can have a rate (the rate string escapes `%`, `|` and `=`). **UI**: Search has chips for type, date, account, category, tags and amount (an active chip has a clear cross and a TalkBack "Clear" action), recent searches (last 8, on the device only, wiped with "Delete all data", the last search that finished with a result is saved when leaving; one still running, cancelled or empty is not), and "Save as report filter". Reports opens on this month with every account, category and type (no more "No Filter"), shows the filter as chips that open the existing editor, and has Saved filters (up to 20, relative months stay current, deleted accounts, categories and tags are dropped, stored in the app's preferences, not in backups). Also fixed: after applying a filter, Reports' account list and row lookups used only the selected accounts. **Tests**: `TransactionFilterTest`, `FilterRoomTest` (real SQLite, every dimension, the transfer rule against `amountForFilter` for every selection, 5,000 accounts), `QueryPlanRoomTest`, `SearchViewModelTest`, `ReportFilterMappingTest`, `FilterChipsTest`, Paparazzi (chips, selection). **Not done**: FTS (still not needed, see `PERF-04`), a result limit (an empty search still lists every titled transaction), text search by category, account or tag name.

#### NEW-05 Subscriptions and recurring overview
- **Priority**: P2. **What**: A view of recurring rules as "what I am committed to": monthly and yearly cost per rule and in total, next due date, grouped by category. `PlannedPaymentsLogic.amountForMonthInBaseCurrency` already computes the monthly equivalent.
- **Not included at first**: automatic detection of subscriptions from history. A later, optional local heuristic (same title and similar amount at a regular interval, suggested for the user to confirm) is P3.
- **Complexity**: S to M. **Placement**: Planned payments screen, as its summary header.
- **Status**: **Implemented in PR-07** (summary header only; no detection). `RecurringSummary` (`PlannedPaymentsLogic.recurringSummary`): recurring expenses with a valid interval, each converted with `ExchangeRatesLogic` and turned into a monthly amount with the existing `monthly()` (30.436875 days a month), summed in `BigDecimal`; yearly is twelve months; grouped by category, largest first; the three soonest next due dates come from one grouped query (`findNextDueByRule`, earliest unpaid row from today on). A rule whose account currency has no usable rate is left out and counted ("n recurring payments are left out: no exchange rate"), next to the existing missing-rate notice; income is not part of it (the section totals show it). `RecurringSummaryCard` uses the screen's own colours and text styles, no new component. Tests: `RecurringSummaryTest` (exact decimals, missing rate, ordering). No golden: the screen has no Paparazzi test.

#### NEW-06 Multi-select and bulk edit
- **Priority**: P2. **What**: Long-press to select transactions; change category, account or tags, or delete, in one DB transaction with one Undo. Frequent need after imports.
- **Correctness**: moving transactions between accounts with different currencies must be refused or ask for confirmation; transfers and loan-linked rows have their own rules. **Complexity**: M. **Related**: `INT-08`, `FIN-05`.
- **Status**: **Implemented in PR-12 (Part C)** with `INT-08`. `BulkTransactionEditor` (`shared/domain`) changes category, account or tags (add and remove) or deletes the selected transactions in one `DbTransactionRunner` transaction; the rules are decided again inside it from the current rows and a failure rolls everything back. **Rules** (`BulkRules`, pure): unpaid planned transactions are never touched (they have Pay and Skip); transfers have no category or single account (not changed, but taggable and deletable); loan-linked transactions can be recategorised and tagged but not moved or deleted; a move needs the same currency (an account without one counts as the base currency) and no credit card on either side; a deleted paid occurrence of a planned payment is kept hidden (like a skipped one) so its rule does not generate that date again. Per action: unpaid planned transactions are skipped by every action; a category change also skips transfers; delete skips only loan-linked transactions (transfers and credit-card transactions can be deleted); a move skips transfers, loan-linked transactions, credit-card accounts on either side and accounts in another currency; tags apply to everything that happened. Every skipped row is counted with its reason and the message says so ("3 changed. Left as they are: 2 transfers, 1 loan transaction."). **Integrity**: deleting also deletes the tag associations of the rows it removes (a paid occurrence of a planned payment is kept hidden, with its tags); Undo restores the associations it removed, only for the rows it restores and only for tags that still exist; a tag change adds only tags that still exist and its Undo skips transactions deleted since. An account with no or a blank currency is in the base currency (settings), as in Insights and Reports. **One Undo** per change (`BulkUndo`), registered in the same non-cancellable step that commits the change (`BulkActions`), so leaving the screen or a cancelled reload cannot lose it; it is not offered once a wipe began or the wallet was replaced (a restore, Undo of a restore, "Delete all data"; `DataObserver.walletReplacements`, raised inside the replacing database transaction and taken back if that transaction fails and rolls back) since the change, and the Undo checks the same counter inside its own transaction, before and after its writes, and rolls back if it moved (adding rows by CSV import or a rolled-back account delete do not count); lists reload from `DataWriteEvent.TransactionsChanged`, not from a callback: it puts back the rows that are still exactly as the change left them and counts the others (edited or deleted since) instead of overwriting them. Lists use the shared `transactions(selection = ...)`: long-press selects, a tap toggles while a selection exists, the row says "selected" to TalkBack and offers selecting as its long-click action, the bar shows the count (live region), a currency-aware total (exact in one currency, converted with a named list of currencies left out otherwise, transfers counted but not summed) and the four actions; system back leaves the selection; a second change while one runs is ignored. **Where**: Search, Reports, and the account and category screens. **Not done**: Home's list (it has swipe rows; the shared list already supports selection, Home's ViewModel is not wired), selecting planned payments, "select all". **Tests**: `BulkRulesTest` (rules and totals), `BulkTransactionEditorRoomTest` (real SQLite: every rule, Undo, a conflict, a failure half way, two changes at once, 1,200 rows), `SelectionUiTest`, `SearchViewModelTest` (once, no double submit), Paparazzi (selection bar).

#### NEW-07 Offline mode
- **Status**: **Superseded by owner decision 3 (24.4), PR-05, then narrowed by decision 9** (`INTERNET` for the logo import only). There is no switch: Fern is always offline. The `INTERNET` permission was removed here; decision 9 later allowed it for the logo import only, and the release checks allowlist exactly that.
- **Priority**: P2. **What**: One switch that guarantees no network use. See `SEC-06`. Cheap, and it makes the privacy promise verifiable by the user. **Complexity**: S.

#### NEW-08 Budgets with a period, history and optional rollover
- **Priority**: P2 (period and history), P3 (rollover). **What**: Give a budget a period (month, following the start-day setting) and show past months' results; optionally carry unspent or overspent amounts forward.
- **Correctness**: rollover changes what "remaining" means; define it in a pure calculator with tests before any UI. Needs one additive column or table. **Complexity**: M. **Placement**: Budgets screen.
- **Status**: **Period, history and monthly start day implemented in PR-12 (Part D); rollover stays deferred, as the plan says.** Migration 133 to 134 is additive: `budgets.period TEXT NOT NULL DEFAULT 'MONTH'` and `budgets.createdAt INTEGER` (null for existing budgets), so every existing budget is the monthly budget it was (`Migration133to134SchemaTest`; `BudgetPeriodsRoomTest` opens a database built from Room's exported v133 schema, as a device has it, through the real migrations and checks the rows; `FernRoomDatabaseMigrationTest` has the device version, written and compiled, not run here). Backups: both fields travel only when they are not the default, so a monthly budget is written exactly as before; an older backup restores as monthly; unknown keys are ignored (`BackupBudgetPeriodsTest`); a stored period this version does not know reads as a month. An older Fern restoring a backup with a week or year budget treats it as monthly. **Periods** (`BudgetPeriods`): month (follows the start-day setting, a start day past a short month is clamped), week (first day of the week of the device's locale) or year (twelve start-day months from January); bounds in the user's zone, contiguous across clock changes. **Calculator** (`BudgetCalculator`, pure): expenses only, never income or transfers; a budget's accounts and categories restrict it (an uncategorised expense is in no category budget), with none it counts every expense; each expense is converted at today's rate and a currency without a rate is left out and named (before, it was counted as zero without a word); `spent`, `remaining`, `ratio`, within or over; history is the earlier finished periods (six, three for years), newest first, starting with the period the budget was made in. History is measured against the budget's current limit (no per-period snapshot), which the screen says. `BudgetProgressUseCase` reads one grouped query per period kind (the same `InsightsSql.categoryFlows`, cached until a write) instead of loading the month's transactions again for every budget. The budgets screen shows the period and its dates on each budget, a History list per budget with words as well as colour, and the period choice in the editor; the toolbar totals stay monthly (a weekly or yearly budget is not part of "this month"). **Rollover** is not built: it needs decisions about late edits, deleted periods and negative carry that are not made. **Tests**: `BudgetCalculatorTest`, `BudgetPeriodsRoomTest`, `BudgetHistoryTest`, `BudgetPaparazziTest`.

### 14.2 Worth doing later (P3)

| ID | Feature | Why later |
|---|---|---|
| `NEW-09` | Instalment (EMI) tracking on cards | Real need in the app's main market; needs a schedule model on top of statements. Build after `FIN-04`'s recurrence calculator exists and reuse it. |
| `NEW-10` | Split transactions (one payment, several categories) | High value but touches the core transaction model, every total, CSV and backup formats. Do only after `ARCH-02`. |
| `NEW-11` | Calendar of due items | A month grid of planned payments and card due dates. Pure presentation over existing data; low risk, moderate value. |
| `NEW-12` | Local categorisation rules ("title contains X then category Y") | Extends the existing title-suggestion logic; deterministic and offline. Useful mainly with imports. |
| `NEW-13` | Savings goals with targets and dates | Only if the buffer is first renamed (section 13). Needs a model for assigning money to goals. |
| `NEW-14` | Account groups and ordering by group | Helpful beyond about eight accounts; otherwise clutter. |
| `NEW-15` | Shared credit limits and add-on cards | Niche; model as a parent card reference when requested by users. |
| `NEW-16` | Templates for frequent transactions | "Duplicate" already covers most of it; add pinned templates to the add menu if users ask. |
| `NEW-17` | Calculators (loan EMI, savings growth) | Self-contained and offline, but separate from the ledger; low priority. |
| `NEW-18` | Historical exchange rates per transaction | Fixes re-valuation of past periods properly; needs a rate-per-date store and a source for past rates. |

---

## 15. Features or components to simplify, consolidate or remove

| Item | Action | Evidence | Reason |
|---|---|---|---|
| `shared/domain/usecase/{account,wallet,category,exchange}` stubs | Remove or implement (see `ARCH-01`) | 14 `TODO("Not implemented")` bodies; no caller outside `shared/domain` | A call would crash at run time |
| Fake DAOs and fake repositories in `src/main` | Move to a test-fixtures source set (**open**: nothing outside tests uses them, but 13 files and the test dependencies of six modules have to move together) | `shared/data/core/src/main/java/com/fernwallet/data/db/dao/fake/*`, `repository/fake/*` | Test code in production sources; several fakes also contain `TODO()` |
| `ExchangeRatesLogic` | Remove after `FIN-03` | Second exchange implementation | One way to convert. **Open (Part C):** still called by Planned payments, Loans, `WalletCategoryLogic`, the editors and the card payment screen; not deletable until those move to the ledger |
| Legacy `CSVImporter`, `CSVMapper`, `CSVNormalizer` | Replace with presets for the reviewed importer | Section 13 | One import pipeline. **Not done (Part C): the repository has no real export file of any app**, so no preset can be proven yet; the column mapping of all ten apps is pinned by `ImportPresetsPinnedTest` so the replacement has a line to reproduce, and the old importer stays |
| `FernModal`, `EditBottomSheet` custom overlays | Consolidate into `FernSheet` | `MOT-03` | One sheet |
| `Navigation.modalBackHandling`, `Navigation.onBackPressed` | Remove after `MOT-03`, `MOT-04` | Both are marked `@Deprecated` in `Navigation.kt` | Source of the "dead back" bug |
| `temp/old-design` module | Fold into `shared/ui/core` after `DSN-01` | 2,772 lines, every symbol `@Deprecated` | One design system |
| Hard-coded palette in `com.fernwallet.wallet.ui.theme` (`FernColors.kt`, 315 lines) | Reduce to what category and account colour pickers need | 204 imports | Palette tokens replace UI uses |
| `springBounce*` helpers | Remove after `MOT-02` | 30 call sites | One motion vocabulary |
| Two add-transaction widgets | Merge | `AddTransactionWidget`, `AddTransactionWidgetCompact` | One resizable widget. **Done in Part C as one implementation, not one receiver:** both receivers and their manifest entries stay (a placed widget is identified by its receiver class, and removing one would orphan placed widgets; not tested on a device), the code and the click wiring are shared and tested |
| Cloud-sync leftovers | Remove code paths | Section 13 | Dead |
| `androidx.security:security-crypto`, `com.google.android.play:app-update` | Remove | Declared, unused | `SEC-07`. **Already removed in PR-03** (no declaration or reference found in Part C) |
| `material-icons-extended` | Remove after `ICO-01` | 18 references | Build time and consistency |
| 10 orphaned screenshot goldens | Delete | Files with spaces in their names under `feature/{accounts,balance,categories,loans}/src/test/snapshots/images`; no test with those names exists, and `feature/balance` has no test class at all | They are never verified and mislead reviewers |
| `rememberScrollPositionListState` global map | Replace with saved state per back-stack entry | `shared/ui/core/.../RememberScrollPosition.kt` (a process-wide `mutableMapOf`) | See `ARCH-03` |
| Unused third-party logos and import-guide images | Remove after usage check | `ICO-06` | Size |
| `PLAN.md` at the repository root | Archive to `docs/archive/` once this plan is adopted | It describes finished work | One current plan. **Done in Part C:** `docs/archive/PLAN-pr46-bug-fixes-motion-logos.md`; the changelog links follow |

Do not remove: the radial add menu, the swipe shortcuts, the Quick access hub, the four app icons, per-token colour editing, the disclaimer screen, or any import preset before its replacement is tested with real export files from that app.

---

## 16. Architectural modernization strategy

Principle: finish one thing at a time, in place. No rewrite, no new layers. The target is fewer ways to do the same thing.

#### ARCH-01 Unimplemented domain use cases are compiled into the app
- **Status**: **Done in PR-06: deleted.** No caller existed outside `shared/domain` (checked again). Removed: `ExchangeUseCase`, `AccountBalanceUseCase`, `WalletBalanceUseCase`, `WalletStatsUseCase`, `CategoryStatsUseCase`, the three `TODO` functions of `AccountStatsUseCase`, `ExchangedAccountStats`, the unused `TimeRange` and `@UnfinishedDomainApi`. They computed in `Double` (`NonZeroDouble`), so implementing them would have added a second, less precise ledger. `AccountStatsUseCase.calculate(account, transactions)`, `StatSummaryBuilder` and `BalanceBuilder` stay with their tests. No `TODO(` is left in `shared/domain/src/main`; the detekt rule still waits for the fake DAOs.
- **Status**: **Compile-time guard implemented in PR-01.** Every `TODO("Not implemented")` function, and `AccountBalanceUseCase.calculate(account, outCurrency)` which calls one, carries `@UnfinishedDomainApi` (`@RequiresOptIn(level = ERROR)`), so a call is a compile error (checked with a throwaway call). The implemented overloads stay callable and `@Inject` constructors are unchanged, so nothing else had to move. Chosen over `@Deprecated(level = ERROR)` because these functions are unfinished, not deprecated. Implementing or deleting them stays with `ARCH-02`; the detekt rule against `TODO(` waits for that too, because the fake DAOs in `src/main` still contain `TODO()`.
- **Priority / Category / Evidence**: P1 / Dead code and crash risk / Verified (code)
- **Where**: `shared/domain/.../usecase/exchange/ExchangeUseCase.kt:21,32,44`; `category/CategoryStatsUseCase.kt:25,32,40,47`; `wallet/WalletBalanceUseCase.kt:28,39`; `wallet/WalletStatsUseCase.kt:28,39`; `account/AccountStatsUseCase.kt:32,40,47`: fourteen function bodies that are `TODO("Not implemented")`. `AccountBalanceUseCase.calculate(account, outCurrency)` calls one of them. A search found no caller of any of these classes outside `shared/domain`.
- **Problem**: They are injectable. The next contributor (or coding agent) who follows `docs/guidelines/Architecture.md` and injects `WalletBalanceUseCase` gets a `NotImplementedError` at run time, in the balance path. They also make the module look like a finished domain layer.
- **Proposal**: Implement them as the single ledger (`ARCH-02`) or delete them. Do not leave them as they are. Until then, annotate the classes `@Deprecated(level = ERROR)` or remove their `@Inject` constructors so misuse fails at compile time.
- **Complexity**: S to guard, M to implement (as part of `ARCH-02`). **Acceptance criteria**: No `TODO(` in `src/main` outside test fixtures; a detekt rule forbids it.
- **Tests**: detekt rule; existing `AccountStatsUseCasePropertyTest` and `BalanceBuilderTest` stay or move with the code.

#### ARCH-02 One ledger: a single place that computes balances, totals and conversions
- **Status**: **Steps 1 and 2, and part of 3, done in PR-06.** `temp/legacy-code/.../domain/ledger/Ledger.kt`: a pure core (`accountSums`, `ledgerSnapshot`, `LedgerTotal`) and one loader. It lives next to its inputs (`exchange()`, the legacy acts and models) because `shared/domain` cannot depend on `temp/legacy-code`; moving it with `Exchange.kt` belongs with the legacy removal (PR-10). Home, Accounts, the Balance screen (`CalcWalletBalanceAct` delegates to it) and the widget use it; the account screen (`CalcAccBalanceAct`, `CalcAccIncomeExpenseAct`) uses its per-account rule; the card tiles reuse its history. Deleted: `CalcIncomeExpenseAct`, `AccountDataAct`. Intended differences from the old path, both tested: a currency without a rate is reported instead of counted as 0, and a row that names its own account as destination, or an income or expense that still names one, counts once in its own account. Reports, Budgets, Planned payments and Loans are not on the ledger yet (step 3), and `WalletValueFunctions`, `ExchangeTrns` and `ExchangeRatesLogic` remain for them (step 4). **PR-10 Part C:** the acceptance property test exists: `ReportsEqualsLedgerTest` generates ledgers (income, expenses and transfers with their own amount on each side, in two currencies, one excluded account) and asserts that Home's balance, the sum of the account balances and Reports' all-time net figure are the same number (400 cases, exact to 1e-18 because Reports converts per transaction and the ledger per account). Writing it found a real defect: `WalletValueFunctions.transferIncome` (Reports, new model) converted the amount that left an account, in the sender's currency, instead of what arrived (`toValue`, in the receiver's currency), so a transfer with a fee or a custom rate, or one from an account outside the selection, was counted wrongly. The test failed on the first case; it now passes after the one-line change (the legacy twin used by the pie chart, Categories and the account screen had always been right: "Do not remove copy()"). This is an intended difference from the old Reports figures, only for transfers whose two sides differ. **Not done:** Reports still computes its own totals through `CalcTrnsIncomeExpenseAct` (it filters by period, category, tags and keywords and includes planned items, which the ledger does not, so moving it needs a decision on those); Budgets, Planned payments, Loans, the pie chart and Categories keep their own paths, so `ExchangeRatesLogic`, the `Legacy*` value functions, `ExchangeTrns` and `WalletAccountLogic` cannot be deleted yet (call sites listed in the Part C notes of the PR). Nothing was deleted that a screen still uses. **PR-10 Part C audit (Reports against the ledger on real data):** `ReportsVsLedgerRoomTest` (7 tests, Room on Robolectric) runs the real `TransactionRepository`, the account filter and `reportFigures` of the Reports ViewModel, `CalcTrnsIncomeExpenseAct`, `MissingExchangeRatesAct` and the real `Ledger` over the same data: a currency without a rate (JPY), a card with an opening outstanding, a card excluded from the balance, an excluded savings account, a transfer with a fee, and planned transactions due before and after now. **Confirmed discrepancy, fixed:** Reports' headline balance, income, expenses, history and pie-chart input included planned (unsettled) transactions, because `TransactionRepository.findAll()` returns rows without a `dateTime`; the ledger counts settled rows only, and the same planned transactions were also listed under Upcoming and Overdue (counted twice on screen). Mutating the code back to the old behaviour fails six of the seven tests. Now: the headline figures, the history and the pie chart use settled transactions only (equal to the ledger for the same accounts); Upcoming and Overdue keep their own sections and totals; the figure under "Reports" is the **net of the filtered, settled transactions** (income + transfers in - expenses - transfers out), not a wallet balance, and a caption under it says so ("Net of the filtered transactions that happened. Not your wallet balance: credit card opening balances are not included."); the wallet balance is what Home and Accounts show, and it includes a card's opening outstanding. A second line, "Net with planned payments: X", shows the projected net (settled plus every planned transaction) and only appears when the filter has planned transactions. Both lines and the headline use the shared currency-aware formatter (`Double.format(currencyCode)`: two decimals for fiat, crypto precision for crypto, the locale's separators and minus, a plus sign for a gain); the first version of the projected line used a fiat-only formatter and rounded a small crypto amount to 0.00; `ReportsBalanceFormatTest` covers fiat, crypto, signs and a German locale. No calculation changed. Upcoming versus overdue was also decided by comparing the due time in the device's zone with the current UTC time, wrong by the zone offset; it now compares instants, and a transaction due exactly now is overdue. **Defined differences that remain, and are asserted:** a credit card's opening outstanding is part of the ledger balance but not a transaction, so Reports' net equals the ledger balance plus that outstanding; Reports can select an account excluded from the balance, the ledger's Home total cannot. A currency without a rate is left out of both and named in both. The CSV export from Reports still contains planned transactions (it is a list of what matched the filter, not a total).
- **Priority / Category / Evidence**: P1 / Domain consistency / Verified (code)
- **Where**: Three transaction models (`com.fernwallet.base.legacy.Transaction`, `com.fernwallet.data.model.Transaction`, `TransactionEntity`); two exchange implementations (`Exchange.kt`, `ExchangeRatesLogic.kt`); balance logic in `AccountValueFunctions`, `WalletValueFunctions` and their `Legacy` twins, `WalletAccountLogic`, `AccountDataAct`, the card `CardLedger`, and the stubbed use cases; some readers go through `TransactionRepository` (which validates and drops rows) and some read `TransactionDao` directly (`PlannedPaymentsLogic`, `TrnsWithRangeAndAccFiltersAct`, `CategoryTrnsBetweenAct`, `TransactionReminderWorker`, `CSVImporterV2`).
- **Problem**: The same question ("what is this account's balance", "what was spent this month") is answered by different code on different screens. `FIN-01`, `FIN-02`, `FIN-03` and `FIN-06` are all consequences. Every fix has to be made in several places and can be missed in one.
- **Proposal**: A `Ledger` in `shared/domain`, modelled on the credit-card engine: pure calculators over plain inputs, `BigDecimal` with one rounding policy, explicit results for missing rates, and one loader that fetches inputs through repositories (or SQL aggregates for all-time sums, `PERF-03`). Every screen, the widget and the workers ask the ledger.
- **Approach** (incremental, each step shippable):
  1. Write the calculators and property tests against the current behaviour, with the known defects fixed and documented (`FIN-01`, `FIN-03`).
  2. Move Home and the widget to the ledger behind a debug comparison with the old path.
  3. Move Accounts, the account screen, Reports, Budgets, Planned payments and Loans, one per change.
  4. Delete `ExchangeRatesLogic`, the `Legacy*` value functions, `WalletAccountLogic` and the direct-DAO readers as their last callers go.
  5. Keep `CardLedger` as it is; it becomes a client of the same exchange and rounding policy.
- **User benefit**: The same number on every screen. **Performance**: enables `PERF-03`. **Dependencies**: none. **Complexity**: L, spread over several PRs.
- **Regression risks**: The highest in the plan, because it touches every total. Controlled by step 2's comparison and by property tests written before any caller moves.
- **Acceptance criteria**: One exchange function and one balance function in production code. A test suite that, for generated ledgers, asserts Home balance equals the sum of account balances equals Reports' net figure for all time.
- **Tests and verification**: Kotest property tests; golden-file tests using two or three anonymized real backups if the owner can supply them; `CreditCardBalanceConsistencyTest` kept.
- **Related / prerequisites**: `FIN-01` (first), then `FIN-03`, `FIN-07`, `PERF-03`, `PERF-05`.

#### ARCH-03 Screen state: scoping, restoration and navigation arguments
- **Priority / Category / Evidence**: P2 / State management / Verified (code); process-death behaviour Inferred
- **Where**:
  - 18 screens are `isLegacy = true` (`Screens.kt`), so their ViewModels live in the Activity's store (`NavigationRoot.kt:186-208`): one `TransactionsViewModel` and one `EditTransactionViewModel` for the whole session, never cleared.
  - `Navigation` keeps the back stack in memory only; `RootViewModel.start` calls `nav.resetBackStack()` on a new Activity (`:97`). One `SavedStateHandle` use in the whole app; `rememberSaveable` in 7 files; no `SaveableStateHolder`.
  - `TransactionsScreen` and `PieChartStatisticScreen` carry full `List<Transaction>` objects as navigation arguments (`Screens.kt:43`, `:53`); `EditPlannedScreen` carries an amount as `Double`.
  - `rememberScrollPositionListState` stores scroll positions in a process-wide map keyed by string.
- **Problem**: (1) After the system kills the app in the background, the user returns to Home; an unsaved transaction form is lost. On Android 16 large screens, rotation and resizing happen more often (`DSN-08`), which stresses the same paths. (2) Shared legacy ViewModels must reset themselves on every visit; a missed field shows the previous visit's data. (3) Object lists as arguments cannot be saved and tie screens to stale snapshots.
- **Proposal**:
  1. Make `Screen` types `@Serializable` (ids and primitives only) and save the back stack in the Activity's saved state; restore it in `RootViewModel.start` instead of resetting.
  2. Wrap each entry in a `SaveableStateHolder` keyed by `NavEntry.id` inside `NavigationRoot`, so `rememberSaveable` state (scroll, text fields) survives being off screen and process death. Then delete the global scroll map.
  3. Flip screens from `isLegacy = true` to per-entry ViewModels one at a time, starting with Edit transaction and the account screen; each flip includes a test that two visits do not share state.
  4. Replace list arguments with a filter description (ids, period) that the destination loads itself.
  5. Keep in-progress form input in `SavedStateHandle` for the transaction, planned payment and card editors.
- **Complexity**: M to L. **Dependencies**: none (kotlinx-serialization is already used).
- **Regression risks**: Legacy screens may rely on the shared instance (for example a result passed back through the shared ViewModel). Flip one at a time.
- **Acceptance criteria**: With "Don't keep activities" on and after `am kill`, returning to the app restores the same screen with the same form input for the three editors. No `isLegacy = true` remains at the end.
- **Tests and verification**: Robolectric `ActivityScenario.recreate()` tests; `NavigationTest` round-trip of a saved back stack; a manual process-death checklist per migrated screen.
- **Related**: `DSN-08`, `MOT-03`.
- **Status**: **Steps 1, 2, 4 and 5 implemented in PR-09 for the three editors; step 3 done for two screens, not "no `isLegacy` left".** (1) Every `Screen` is `@Serializable` (ids, enums and text; UUID, `List<UUID>` and `ImmutableList<UUID>` through small serializers, discriminator `screen` because `type` is a property of some screens); `Navigation.saveState()` and `restoreState()` write and read the stack with each entry's stable id and the id counter, `NavigationSavedState.attach`, called from `RootActivity.onCreate`, registers the provider for the Activity's whole lifetime (the lock screen or a wipe replaces the screens, and drafts must still be saved then and found before any entry exists); it writes the stack, the saved state of the live entries only, and a fingerprint of the handled launch intent, and keeps an offered but unused restore as it was. `RootViewModel.start` restores the stack, after handing the entry states to the stores, only for an onboarded wallet with the disclaimer accepted and no wipe running; in every other case the restored entry states are discarded, so they can't meet new entries with the same ids. The app still starts locked, so nothing shows before unlocking. `NavigationRoot` drops the state of entries that are no longer live when it enters the composition, so a wipe that happened while the lock or wipe screen was up leaves no draft behind. Launch intents: the app remembers a fingerprint of every intent it has acted on or dropped (the launch intent, each one that came through `onNewIntent`, queued start-up ones when they are drained, at most 16, saved with the back stack); one counts as new unless the system marks it as coming from the recents list or its fingerprint is in that list. The fingerprint is built only from validated fields (the action cut at 100 characters, the transaction type if it is one of the enum's names, a planned-payment button if it is pay or skip with a UUID), so large or malformed extras from other apps neither lengthen it nor can make it throw (`RestoreAndIntentTest`). a new widget or shortcut tap that reached a restored app opens one editor on top of the restored screens, and a payment button still waits for the lock and runs once. Limit: a new tap that is identical to one handled before the kill, and that arrives as the Activity's own intent (not through `onNewIntent`), is taken for the old one; taps that arrive through `onNewIntent` are always handled. (2) `NavigationRoot` wraps every entry in `SaveableStateHolder` keyed by `NavEntry.id` (released when the entry is gone), so `rememberSaveable` state, including list scroll, survives being under another screen and process death; the process-wide scroll map is deleted (`rememberScrollPositionListState` is now plain `rememberSaveable`, so two visits no longer share a scroll position). (3) `Screen.entryScopedViewModels` (default `!isLegacy`) lets a legacy screen opt in: `EditTransactionScreen` and `EditPlannedScreen` do, keeping their Surface; each entry has an `EntryViewModelStoreOwner` with its own `ViewModelStore`, lifecycle and `SavedStateRegistry` (`ScreenViewModelStores`), and the Activity's saved state carries every live entry's registry under its id, so `@HiltViewModel`s with a `SavedStateHandle` get the entry's own (Hilt's factory takes the handle from the creation extras, which carry the entry's registry; read in its code and exercised through a plain factory in `SavedEntryStateTest`, not through Hilt itself), restored after process death. Two visits do not share state (`SavedEntryStateTest`, `ScreenViewModelStoresTest`). The account screen (`TransactionsScreen`) is **not** flipped: it keeps shared state it resets on every visit, and flipping it needs the per-screen test from the finding. (4) `TransactionsScreen` and `PieChartStatisticScreen` no longer carry `List<Transaction>`; they carry `selectionId`, a UUID of a list that `Navigation.holdTransactions` keeps while a screen using it is on the back stack; the key is derived from the transactions' ids, so a repeated tap on the same chart or row opens one screen. This bounds the arguments and the saved text (a few hundred characters whatever the selection), but the list itself is **not** restorable: the Reports filter (types, period, accounts, categories, amounts, keywords, tags) lives inside `ReportViewModel` and could not be described by ids alone without moving that logic, so after process death a stack is restored only up to the first screen whose selection is gone (back at Reports). `EditPlannedScreen.amount` is exact decimal text instead of a `Double`. (5) The new-transaction, new-planned-payment and credit-card editors keep what was typed in their entry's `SavedStateHandle` (`EditTransactionDraft`, `EditPlannedDraft`, `CardForm` as bundles of text and ids): amounts are decimal text, ids and dates are validated when applied (a deleted account or category is skipped), the existing change handlers re-apply each part (no new write path, no write during restore), editing an existing transaction or rule keeps using the database as the source, and the draft is removed the moment the write succeeded, before the screen closes, so a saved transaction cannot come back and be saved twice. A draft keeps the identity of what it builds (the new transaction's id, the new rule's id, the new card's id): the tags chosen for a new transaction are written against its id as they are chosen, so after a restore they are still attached and a re-save is an update, never a second row; a draft whose transaction or rule already exists is dropped. The title the field shows (`initialTitle`) is restored with the draft. A wipe resets the stack and clears every entry, so a draft never outlives it. Tests: `NavigationStateTest` (9: round trip of every kind of screen, stable ids, bounded text, dropped selections, garbage input, wipe, double tap), `SavedEntryStateTest` (5: draft back after "process death" through a real `Parcel`, restored but not opened, independent visits, cleared entries), `DraftRoundTripTest` (5: exact 30-digit amounts, unusable parts dropped, typed amounts stay short decimal text), `NavigationRestorationTest` (5: the production wiring against a process born from saved state: the draft is on the first frame, stays while locked and across repeated saves, survives a save before the restore was applied, is gone after a wipe, is not handed to new entries when the stack is rejected), `RestoreAndIntentTest` (14: real `RootViewModel.start`, including intents through `onNewIntent` and queued during start-up, recents-only intents and hostile extras: restored stack, still locked, consumed versus new intents, payment button exactly once and only after unlocking, wipe running, not onboarded, disclaimer), `EditorRecreationTest` (1: the transaction editor created by the production Hilt factory from an entry owner on a real `RootActivity`, amount, title and transaction id after a new Activity and stores). **Not done**: the same recreation test for the planned-payment and credit-card editors (their drafts are covered by the pure round-trip tests), tag association rows of an abandoned draft stay in the database (they are keyed by an id nothing else uses), and the manual process-death checklist ("Don't keep activities" and `am kill` on a device), the remaining 16 legacy screens, `FernWalletCtx`'s remaining state (see `ARCH-05`). **PR-10 Part C:** two more screens are per-entry (`ExchangeRatesScreen`, `BalanceScreen`): a new ViewModel for each visit, with a test through the real `NavigationRoot` that fails when the flag is off (`PerEntryViewModelTest`). Both ViewModels load on every visit, nothing else shares them, so nothing relied on the shared instance. **Still `isLegacy`:** Main, Onboarding, CSV, Transactions, Pie chart, Planned payments, Categories, Settings, Import, Reports, Budgets, Loans, Search and Loan details; each shares a ViewModel or is large (Import and CSV share `OnboardingViewModel`), so they stay until each gets its own change and test. The acceptance "no `isLegacy = true` remains" is not met.

#### ARCH-04 One design system module
- **Priority / Category / Evidence**: P2 / UI architecture / Verified (code). See `DSN-01`, `DSN-02`.
- **Status**: **Partly implemented in PR-10 Part A.** `assertModuleGraph` (now a CI step) forbids `:shared:*`, the Attributions, Disclaimer, Features and Releases features and the add-transaction widget from depending on `:temp:*`. The other 19 feature, widget and test modules still depend on `temp/old-design` and `temp/legacy-code` and leave the exceptions list as Parts B and C migrate them.
- **Proposal**: `shared/ui/core` owns tokens and components (`FernTheme`, `FernTopBar`, `FernSheet`, `FernAmount`, `FernTransactionRow`, `FernAccountTile`, `FernEmptyState`, buttons, fields). `temp/old-design` and `temp/legacy-code/.../ui/theme/components` shrink as screens migrate, then go. New code may not import from `temp/` (module-graph assertion already exists in the root build: `com.jraska.module.graph.assertion`; add the rule there).
- **Complexity**: spread across the design PRs. **Acceptance criteria**: The module graph check forbids `feature/* -> temp/old-design` for migrated features.

#### ARCH-05 Shared mutable singletons
- **Priority / Category / Evidence**: P2 / Concurrency and lifecycle / Verified (code); failures Inferred
- **Where**: `RepositoryMemo` keeps a plain `mutableMapOf` that is read and written from several coroutines on the IO dispatcher (`RepositoryMemo.kt:34`). `FernWalletCtx` is a `@Singleton` that holds Activity callbacks (`onShowDatePicker`, `onShowTimePicker`, `createNewFile`, `openFile`), `LazyListState`s, caches and the selected period.
- **Problem**: Unsynchronized map access can throw `ConcurrentModificationException` or return stale data under concurrent reloads (Home reload, widget update and a worker can overlap). The singleton keeps a reference to the last Activity's lambdas until the next Activity replaces them, and its in-memory period is what widgets read in a cold process (`PERF-09`).
- **Proposal**: Guard `RepositoryMemo` with a `Mutex` or use a concurrent map plus an immutable snapshot for `findAll`. Split `FernWalletCtx`: pickers and file launchers become Compose-side state (`rememberLauncherForActivityResult`, Material 3 pickers), period and start day move to a small repository with stored values, list states go with `ARCH-03`.
- **Complexity**: S for the memo, M for the split. **Tests**: a concurrent stress test for the memo (many coroutines saving and reading); leak check with LeakCanary in debug builds (debug-only dependency, Apache-2.0).
- **Status**: **The memo done in PR-09; the `FernWalletCtx` split not started.** `RepositoryMemo` keeps one immutable snapshot (generation, version, map, complete flag) in an `AtomicReference`: reads never see a map that changes, every change is a compare-and-set, `items` is a snapshot, and a bulk write (backup import, wipe: `DataObserver.allDataChangeGeneration`) empties it. A read that went to the database installs its result only if nothing changed while it ran, so a slow read cannot bring back a deleted item or overwrite a newer write; and a read inside a database transaction is never kept (it may see data that is then rolled back). **It holds no lock across a database call.** An earlier version serialized writes with a `Mutex`, which inverted with Room's writer lock inside a transaction (one coroutine held the mutex waiting for the database, another held the transaction waiting for the mutex). Now a write never puts its value in the cache: when its database call returned, however it ended (done, failed, cancelled), the cache lets go of the item and of the claim to hold everything, and `RoomDbTransactionRunner` (which puts a `TransactionEnd` in the context of the outermost transaction) makes it do so again once the transaction committed or rolled back, so a read that began in between loses its compare-and-set. The next read loads what was committed; the price is a database read after a write instead of a cache hit (the tables are small). Tests: `RepositoryMemoTransactionTest` (6, real Room on a file database, Robolectric: a write inside a transaction and one outside never wait for each other (fails with the old mutex, checked), rollback leaves nothing even of what was read inside, a read that began before the commit cannot keep the old row, a cancelled write, a rolled-back delete, bulk invalidation) and `RepositoryMemoConcurrencyTest` (8: 400 concurrent saves and reads with real threads, an old snapshot stays unchanged, a read that starts during a delete or `deleteAll`, overlapping writes, bulk invalidation while readers run), plus the existing `RepositoryMemoInvalidationTest`. Public API unchanged. Open: the `FernWalletCtx` split (pickers and launchers into Compose, period into a repository, list states), the leak check with LeakCanary.

#### ARCH-06 Naming and module hygiene
- **Priority / Category / Evidence**: P3 / Maintainability / Verified (code)
- **Items**: Modules named `temp/*` hold a third of the app; package declarations do not match directories in places (suppressed with `InvalidPackageDeclaration`); Kotlin packages are `com.fernwallet.*` by decision (`docs/Package-Identity.md`). Proposal: keep packages; rename nothing until the code inside `temp/` has shrunk through the other items; then move what remains into proper modules. A rename now would only create merge conflicts.

#### PLAT-01 Upgrade Compose, Material 3 and the AndroidX libraries around them
- **Priority / Category / Evidence**: P1 / Platform / Verified (code) and current release notes
- **Where**: `gradle/libs.versions.toml`: `compose = "1.7.8"`, `compose-material3 = "1.2.1"`, `compose-activity 1.9.1`, `lifecycle-viewmodel-compose 2.8.4`, `appcompat 1.8.0`, `glance 1.1.0`, `coil 2.7.0`. Stable at the time of writing: Compose 1.13.1, Material 3 1.5.0 (both checked on developer.android.com on 5 December 2026). Dependabot is configured but has not moved these; they are declared as individual versions rather than through the Compose BOM.
- **Problem**: Six minor versions of fixes and performance work are missing; Material 3 Expressive components, `MotionScheme`, stable shared transitions and deferred transitions are unavailable; Kotlin 2.4 with a 2024-era Compose runtime is an unusual pairing that gets little testing by anyone else.
- **Proposal**: Move to the Compose BOM and current stable AndroidX versions in one dedicated PR with no feature work.
- **Approach**: (1) Adopt the BOM; remove per-artifact versions. (2) Fix compile errors and deprecations (expect changes in `AnimatedContent`, shared transitions, ripple and `Indication`, `ModalBottomSheet` state, `LocalLifecycleOwner` package). (3) Check Paparazzi compatibility with the new Compose version before starting; this is an open compatibility question and may force a Paparazzi upgrade first. (4) Re-record goldens once, reviewing the diff images. (5) Run the full emulator suite and the release smoke test. (6) Upgrade Coil 2 to 3 separately (package and API changes) or leave it; only account images and contributor avatars use it.
- **User benefit**: Indirect: fixes, smoother scrolling from newer lazy-layout work, and the base for sections 6 to 9. **Performance**: expected better, to be measured with `PERF-07` before and after. **Security**: stays inside supported versions. **Dependencies**: no new ones. **Complexity**: M to L.
- **Regression risks**: Subtle layout, ripple and animation changes everywhere. Mitigation: no other change in the PR; golden diff review; a beta build for testers.
- **Acceptance criteria**: All tests green; goldens re-recorded with reviewed diffs; no new lint errors; macrobenchmark numbers not worse than before.
- **Related / prerequisites**: Before `DSN-*`, `MOT-01`, `MOT-02`, `MOT-03`. After `PERF-07` so there is a baseline.
- **Status**: **Implemented in PR-08** (steps 1 to 5; step 6, Coil, deliberately left). Compose BOM `2026.12.00` (Compose 1.13.1, Material 3 1.5.0; `material-icons-*` stay 1.7.8, the BOM's own pin), `activity` 1.13.0, `lifecycle` 2.11.1, Glance 1.2.0. The BOM is applied in `fern.compose`, `fern.widget` and `:app` for `implementation`, `debugImplementation`, `testImplementation` and `androidTestImplementation`; no Compose artifact has a version of its own. Resolved versions checked with `dependencies` on `releaseRuntimeClasspath`, `debugUnitTestRuntimeClasspath` (app, ui-tests, widget) and `debugAndroidTestRuntimeClasspath`: every `androidx.compose.*` artifact is 1.13.1 or 1.5.0 (material 3), icons 1.7.8. **`compileSdk` had to go from 37 to 37.1** (`compile-api-minor` in the catalog): Compose 1.13.1 AARs declare 37.1 as their minimum, and `checkAarMetadata` fails below it. `targetSdk` 34 and `minSdk` 28 are unchanged. Paparazzi 2.0.0-alpha05.1 needed no upgrade: it renders with Compose 1.13.1. Code changes were small: `ResizeMode.ScaleToBounds` is now `scaleToBounds()`, `Paint.asFrameworkPaint()` (error level) is `nativePaint`, 13 `FocusRequester()` calls inside composition are `remember`ed, the Settings language row's `Locale.getDefault()` uses `LocalConfiguration` (the currency search keeps its helper `toLowerCaseLocal()` for both the query and the list, so both are lowercased with the same locale), and one `LocalContext as Activity` cast uses `LocalActivity`; the last three groups are new Compose lint errors (16, all fixed in code, baseline untouched). Screenshot review: four goldens differed. (1) `ElevatedCard` changed its default container from surface plus a tonal tint to `surfaceContainerLow` (light: `#EEEEEE` became white; dark: `#1D1D20` became a slightly different shade); `OpenSourceCard` pins the old colours, so its goldens and the Disclaimer card are byte-identical again. (2) The disabled filled button's container opacity is 0.10 in Material 3 1.5 (0.12 in 1.2.1; `FilledButtonTokens`), which moved the Disclaimer button from 221 to 226 (light) and from 44 to 40 (dark): accepted, two goldens re-recorded (`DisclaimerScreenPaparazziTest` none-checked, light and dark). This default applies to every disabled Material 3 button in the app; only that screen has a golden. One test needed a new input, not a looser assertion: see `MOT-01` (`HubChevronTest`). Other deprecation warnings (`Divider`, `ClickableText`, `KeyboardOptions`, `Slider`, `ColorScheme` without the "fixed" roles, `Icons.Filled.Arrow*`) compile and behave as before; they are not part of this PR. Measurements and what could not be run: `docs/PERFORMANCE.md`, "PR-08".

#### PLAT-02 Target Android 16 (API 36)
- **Priority / Category / Evidence**: P1, and a hard gate for the first Google Play release / Platform / Verified (code and policy)
- **Owner decision (2026-12-05)**: Google Play is a release channel in future, not now. GitHub releases stay the only channel until then, so nothing shipping today is blocked by the target SDK, and this work keeps its place in phase 4 instead of jumping ahead of the money and data fixes. No Play upload happens before PR-09.
- **Where**: `target-sdk = "34"`. `docs/STORE_DISTRIBUTION.md` already records the blocker; `play-publish.yml` refuses to upload below 36.
- **Problem**: Since 31 August 2026 Google Play accepts new apps and updates only if they target API 36. The same policy says existing apps must target API 35 or higher to stay available to new users on devices running a newer Android version than the app targets.
- **What changes at 35 and 36** (from the Android behaviour-change pages):
  - Edge-to-edge is enforced and the opt-out is ignored at 36. The app already calls `enableEdgeToEdge()`; audit every screen's insets, especially legacy modals and screens that set status bar colours by hand (`setStatusBarDarkTextCompat`).
  - Predictive back system animations are on by default and `onBackPressed` is not called. The app already opted in and uses `PredictiveBackHandler`; finish `MOT-04`.
  - On displays of 600 dp smallest width and up, orientation, aspect-ratio and resizability restrictions are ignored: the portrait lock stops applying on tablets and foldables (`DSN-08`).
  - Review foreground-service, exact-alarm, notification and intent-security changes for 35 and 36 against the two workers and the widgets; none is expected to bite (WorkManager only, no exact alarms, explicit immutable `PendingIntent`s), but confirm on a device.
- **Approach**: Raise to 35, test, then 36, in one PR after `PLAT-01`. Update `apk-policy.json` and `STORE_DISTRIBUTION.md`.
- **Keeping the Play route open until then**: keep `play-publish.yml` and its target-SDK precondition as they are; keep the in-app review call, but behind the `play` flavor (`SUP-02`), instead of deleting it; the unused `app-update` library is still removed (`SEC-07`) and comes back in the `play` flavor only if in-app updates are built. Play has raised the required target level about once a year, so check the level in force when the first Play release is prepared; if it has moved past 36, repeat the last step of this finding for the newer level before uploading. `compileSdk` is already 37.1.
- **Complexity**: M. **Acceptance criteria**: Smoke test passes on API 28, 31, 34, 35 and 36 emulators; tablet landscape check from `DSN-08`; `play-publish.yml` precondition passes.
- **Related / prerequisites**: `PLAT-01`, `DSN-08` step 1, `MOT-04`, `REL-01`.

### 16.1 Decisions that stay

| Decision | Keep because |
|---|---|
| Custom `Navigation` and `NavigationRoot` | It already has seekable predictive back and container transforms. Navigation 3 (stable 1.2.x) offers a similar model, but moving 30 screens to it buys nothing a user would notice. Revisit only if maintaining the transition code becomes a burden after `PLAT-01`. |
| Hilt, Room 2, DataStore, WorkManager, Ktor, kotlinx-serialization | Current, maintained, sufficient. Room 3 exists in a new package (`androidx.room3`); no reason to migrate now. |
| `ComposeViewModel` with `@Composable uiState()` | Used consistently by newer screens; replacing it is churn. |
| Arrow `Either` in the data layer | Already there and used well in mappers and validators. Do not spread the FRP `then` chains from `temp/legacy-code` into new code. |
| Multi-module structure | Fine. No new modules except `:benchmark`. |

---

## 17. Testing and reliability strategy

### 17.1 What exists

130 test files outside `ci-actions`: JVM unit tests (Kotest assertions, MockK, Turbine, property tests), Paparazzi goldens (80 images), Robolectric Compose tests in `shared/ui/ui-tests`, emulator tests for data and domain including Room migrations, Python tests for CI scripts, a release APK smoke test. CI runs all of it on pull requests and gates on lint, detekt, CodeQL, dependency review and the APK policy.

### 17.2 Gaps, by risk
- **Status**: **Implemented in PR-09, not exercised on a device.** `target-sdk` is 36 (it was 34; 35 was not shipped on its own: without a device or emulator the two steps cannot be told apart), `minSdk` 28 and `compileSdk` 37.1 are unchanged. Reviewed in code, one by one: edge-to-edge (`enableEdgeToEdge()` and `setDecorFitsSystemWindows(false)` were already there; the manifest and themes have no opt-out; `window.statusBarColor` in `FernLegacyTheme` is a no-op now and harmless; the legacy inset readers are now Compose's observable insets, see `DSN-08`); predictive back (`enableOnBackInvokedCallback` was already true, nothing overrides `onBackPressed` or reads `KEYCODE_BACK`, the last two screen overrides are gone, see `MOT-04`); orientation and resizability (on 600 dp and wider the portrait lock stops applying; the content stays a 600 dp column, `DSN-08`); foreground services (the app declares none; the only one in the merged manifest is WorkManager's `SystemForegroundService`, and no worker calls `setForeground`); exact alarms and `SCHEDULE_EXACT_ALARM` (not used; reminders are WorkManager); notifications (`POST_NOTIFICATIONS` is requested since PR-03; actions use explicit immutable `PendingIntent`s from user taps); the quick-settings tile (already starts the Activity through the `PendingIntent` overload on API 34 and up); widgets (explicit, immutable intents; Glance rendering test passes); 16 KB page size (all eight native libraries have 16 KB `LOAD` alignment and the APK passes `zipalign -c -P 16`); release policy (`check_apk_policy.py` passes on the APK and the AAB: `targetSdk=36`, the same 8 permissions as before, no `INTERNET`, 13 exported components as before). `play-publish.yml`'s precondition (target 36) now passes. **Not done**: the smoke test and the manual checklist on API 28, 31, 34, 35 and 36 emulators, a tablet profile, the lock screen and notification actions on a real Android 15 and 16, and the integration-test job above API 34 (still 34). The release smoke test now runs on API 34 and 36 and, after launching, kills and restarts the app from "history", opens a tablet-sized window (`wm size`) and sends the exported add-transaction intent, failing on a crash, an ANR, a dead process or any adb command that fails or does not start the activity, in every step (`SmokeTestApkTest` runs the script against a stand-in adb); this was written without running it, so its first CI run on API 36 is its first test. They remain the acceptance criteria of this finding; run them before the first Play upload.

#### REL-01 Notifications are never permitted on Android 13 and later
- **Status**: **Implemented in PR-03.** Asked in context only: turning on "Show notifications" or card reminders, or tapping a *Notifications are off for Fern Wallet* notice shown under those switches while notifications are blocked. The system prompt is used while Android offers it; once refused for good (or switched off in system settings) the notice opens the app's notification settings. "Asked" is recorded only when the prompt returned an answer. Never at launch. Deviation: no separate explanation screen before the prompt; the switch or notice the user tapped is the explanation. Not done: the instrumented `GrantPermissionRule` worker test (needs an emulator).
- **Priority / Category / Evidence**: P1 / Feature reliability / Verified (code)
- **Where**: `POST_NOTIFICATIONS` is declared in the manifest. No code requests it: there is no `ActivityResultContracts.RequestPermission`, no `requestPermissions` and no link to notification settings anywhere in the Kotlin sources. The "Show notifications" switch only writes a preference.
- **Problem**: On Android 13+ a newly installed app targeting API 33 or higher cannot post notifications until the user grants the permission. Daily reminders and credit-card due reminders therefore never appear for new users unless they find the system setting themselves. `CreditCardNotifications.canPost()` correctly detects this and stays silent, so nothing looks broken.
- **Proposal**: Ask at the moment of intent: when the user turns on "Show notifications", enables reminders on a card, or creates the first planned payment with a reminder. Show a one-screen explanation first; if denied, show the state in Settings with a button to system notification settings. Never ask at first launch.
- **Complexity**: S. **Privacy**: none. **Dependencies**: none.
- **Acceptance criteria**: On an API 33+ emulator with a fresh install, enabling card reminders leads to the system prompt; after granting, a due reminder is posted by the worker in a test; after denying, Settings shows "Notifications are off for Fern Wallet" with a working link.
- **Tests**: Robolectric test for the request flow; instrumented test with `GrantPermissionRule` for the worker.
- **Related**: `NEW-02`, `SEC-04`, `PLAT-02`.

#### TST-01 Tests for the money path that runs today
- **Status**: **PR-01 part done.** New `ExchangeTest` pins `exchange()` (the `FIN-01` table, a 25,000,000 VND income through `WalletValueFunctions`, invalid rates, zero, property tests for extreme, inverse and cross-currency conversions against exact arithmetic with a 10⁻³⁰ relative bound); `OrphanTransfersTest` and `DeleteAccountUseCaseTest` cover the deletion invariants (no balance change under "keep", exactly the previewed change under "delete", nothing left pointing at the account). The fold and account-balance invariants were already pinned by `CreditCardBalanceConsistencyTest`. Still open: `PlannedPaymentsGenerator`, `PlannedPaymentsLogic`, `LoanTransactionsCore`, `WalletAccountLogic.adjustBalance`, the undo and export/import total invariants, and recurrence.
- **Priority / Category / Evidence**: P1 / Financial tests / Verified (code): `temp/legacy-code/src/test` has six test classes, none for `exchange()`, `foldTransactions`, `AccountValueFunctions`, `WalletValueFunctions`, `PlannedPaymentsGenerator`, `PlannedPaymentsLogic`, `LoanTransactionsCore` or `WalletAccountLogic.adjustBalance`.
- **Proposal**: Before changing any of them, pin current behaviour with characterization tests, then add property tests for the invariants:
  - Balance = income − expense + transfers in − transfers out, for any ledger.
  - Sum of account balances in base currency = wallet balance.
  - A transfer never changes the wallet total when both accounts share a currency.
  - Converting A to B to A returns the start within one minor unit.
  - Deleting and undoing a transaction leaves every total unchanged.
  - Export then import leaves every total unchanged.
  - Recurrence: occurrence k is independent of how many were generated before.
- **Complexity**: M. **Dependencies**: none (Kotest property is present). **Related**: precedes `FIN-01`, `ARCH-02`, `PERF-03`.

#### TST-02 Database and backup compatibility
- **Status**: **Migration part done in PR-05**: 132 to 133 on empty and populated databases, 125 to 133 with seeded accounts, transactions and rates, and the existing 106 to latest chain. Backups are unchanged by 133 (exchange rates are not in backups). Still open: the backup-file corpus and the schema-change guard for the backup format.
- **Priority / Category / Evidence**: P1 / Data safety / Verified (code): migration tests exist for recent versions (`FernRoomDatabaseMigrationTest`, `Migration128to129Test`, `Migration130to131SchemaTest`), and schema JSON files are exported from 125 upward.
- **Proposal**: (1) A migration test that walks from the oldest exported schema to the newest with seeded rows in every table and compares row counts and sums. (2) A corpus of backup files, one per format version and one real Ivy Wallet export, kept under `shared/data/core/src/test/resources`, imported in a test on every PR. (3) A test that fails if the backup JSON schema changes without a format-version bump.
- **Complexity**: S to M.

#### TST-03 Screenshot coverage where the redesign happens
- **Deferred from PR-01 (tracked here)**: rendered tests of dialogs. Paparazzi doesn't capture dialog windows, so the account delete dialog (`DeleteModals`: loading, failed with Try again, transfer question, card) and `OrphanTransfersDialog` (nothing preselected, Continue disabled until chosen) are covered only by the pure `deleteStep` and `AccountDeletionSessions` unit tests. Also untested: the `TransactionsViewModel` write-event reload guard (stale screen, deleted account or category), because that ViewModel has too many dependencies to construct in a focused test; its pure helpers are covered. Add Robolectric Compose tests in `shared/ui/ui-tests` (or device screenshots) with the first PR that touches these dialogs, at the latest PR-10.
- **Status**: **Partly implemented in PR-10 Part B.** Ten orphaned goldens deleted (the old space-named variants and the Balance screen, which has no test). `DeleteAndOrphanDialogsTest` (Robolectric, because Paparazzi cannot draw dialogs): the orphan-transfer question preselects nothing and Continue waits for an answer, with nothing to keep there is no choice, dismissing confirms nothing; the delete modal does nothing while loading and deletes once; the name confirmation follows its flag. New goldens: Home with compact rows, the shared components and rows, the System-colours screen. **Not done:** the `TransactionsViewModel` write-event reload guard (too many dependencies to construct), and goldens for Edit transaction, Settings, Budgets, Planned payments, Onboarding, Balance, Pie chart, Import and the lock screen.
- **Priority / Category / Evidence**: P2 / Visual regression / Verified (code): no goldens for Edit transaction, Settings, Budgets, Planned payments, Onboarding, Balance, Pie chart, Import or the lock screen; 10 orphaned golden files.
- **Proposal**: Delete orphans. Add goldens for each screen as it is touched, in light, dark, AMOLED, font scale 1.5 and, once `DSN-08` lands, one wide configuration. Keep the total reasonable: states that differ only by data do not need separate images.

#### TST-04 Navigation, back and state restoration
- **Priority / Category / Evidence**: P2 / Behaviour / Verified (code): `NavigationTest`, `ScreenViewModelStoresTest`, `SharedContainerTransitionTest`, `SystemBackTest`, `HubChevronTest` exist.
- **Proposal**: Extend the Robolectric suite with: back from every sheet and nested sheet (`MOT-03`), `recreate()` on the three editors (`ARCH-03`), rapid double navigation (two taps on a row open one editor), and back during a transition.
- **Status**: **Partly done in PR-09.** Added: saved back stack round trip, stable entry ids, process-death restoration of entry state through a real `Parcel`, two visits not sharing state, wipe and cleared entries, bounded arguments, double tap opens one entry (`NavigationStateTest`, `SavedEntryStateTest`), the wide-window column (`WideWindowTest`) and the memo stress test. Still open from the proposal: back from every sheet and nested sheet (`MOT-03`, with the sheet work in PR-10), `recreate()` of the three editors with their real ViewModels, back during a transition.

#### TST-05 Accessibility checks
- **Status (PR-13)**: **Automated in the release gate (2026-12-25)** by `AccessibilityChecksTest` on the emulator job (controls, dialogs, sheet, notices, pie chart, Insights); TalkBack and font scale still need a device. At PR-13: Contrast of status colours as small text is tested on every preset and mode (`ContrastAaTest`) and was fixed; the CSV buttons grow with the font. The Compose accessibility checks were tried on the JVM and are inert under Robolectric (a 16 dp unlabeled clickable passes), so they would need the emulator job. The manual TalkBack script is in `docs/RELEASE_READINESS.md`.
- **Priority / Category / Evidence**: P2 / Accessibility / Verified (code): semantics work is under way (143 uses of `semantics` in 45 files); no automated check.
- **Proposal**: Enable the accessibility checks of the Compose UI test framework (or the Accessibility Test Framework through Espresso in emulator tests) for touch target size, missing labels and contrast on the five core screens. Add a manual TalkBack script to the release checklist: add a transaction, pay a card, read the Home balance, change month.

#### TST-06 Performance regression
- **Priority / Category / Evidence**: P2 / Performance / see `PERF-07`. Benchmarks run on a physical device before each release and the numbers go into the release notes draft. Not a PR gate.

#### TST-07 Release smoke test
- **Status (PR-13)**: extended with landscape on a tablet-sized window and the largest font with animations off, each with a kill and restore; CI runs it for `foss` on API 34 and 36 and for `play` on API 36; the saved-icon check runs on the APKs. Widget broadcast, tile service and a bundled-backup import are still open. Not run here (no emulator).
- **Priority / Category / Evidence**: P2 / Release / Verified (code): `scripts/ci/smoke_test_apk.sh` installs and launches the release APK on an emulator.
- **Proposal**: Extend it by a few `adb` steps that catch R8 and manifest mistakes: launch through each shortcut action, send the widget update broadcast, start the tile service, import a small bundled backup through an instrumentation hook, and check `logcat` for crashes. Run it on API 28 and the highest supported API.

#### REL-02 Crashes and ANRs
- **Status**: **Part (1) implemented in PR-02, the rest rejected.** `CalcWalletBalanceAct` no longer throws for an account with a blank name (it is only a label) or a blank currency (base currency, as elsewhere), so one such row no longer takes down Home and the widget. `AccountMapper` and the legacy `Account.toDomainAccount` (account editor, account balance) follow the same rule (a blank name reads as "Unnamed account", which is only displayed, never written by an import; a missing currency was already the base currency), so the account's transactions are no longer dropped from lists and totals by the transaction mapper, and a backup with such an account restores instead of being refused. Only a deleted account is still unreadable. Open: the label is English; translating it needs a resource lookup in the data layer and is left for the next PR that touches account screens. Rejected: unknown enum text mapping to a safe default in `RoomTypeConverters` (it would invent a transaction type or interval for a financial row; unknown values can't be stored today because import parsing rejects them), the local crash log and strict mode (new crash-reporting infrastructure, out of PR-02's scope). See section 19.
- **Priority / Category / Evidence**: P2 / Stability / Verified (code) for the mechanisms; no crash data exists, by design
- **Where**: 70 uses of `!!` in 39 files; `error("...")` in calculation paths (for example `CalcWalletBalanceAct` throws when an account name is blank or a currency is missing, which would take down Home and the widget for one bad row); `Theme.valueOf`, `TransactionType.valueOf` and `UUID.fromString` in Room type converters throw on an unexpected stored value; JSON and CSV parsing of large files on a coroutine that the UI awaits.
- **Proposal**: (1) Replace throwing in calculators with skipping and counting the bad row (`FIN-06`). (2) Make type converters tolerant: unknown enum text maps to a safe default and is reported. (3) Since there is no crash reporting, add a local, opt-in crash log: an uncaught-exception handler that writes the stack trace to a file in app storage, and a "Share last crash report" button in Help that lets the user attach it to a GitHub issue. Nothing is sent automatically. (4) Strict mode in debug builds to catch main-thread disk access.
- **Complexity**: S to M. **Privacy**: the crash file can contain data from exception messages; strip messages from known data classes and show the user the text before sharing.

#### REL-03 Low memory and large inputs
- **Priority / Category / Evidence**: P3 / Robustness / Inferred from code
- **Where**: `BackupArchive.MAX_JSON_BYTES` is 256 MB; the import holds the raw bytes, the decoded `String` (UTF-16, so twice the byte count in memory) and the parsed object graph at the same time. Export builds the whole JSON `String`.
- **Problem**: A file well under the cap can exhaust the heap on a device with a 256 MB heap limit. The failure is a crash, not the friendly `TOO_LARGE` message.
- **Proposal**: Decode with `Json.decodeFromStream` from the ZIP entry stream; write UTF-8 in format version 3 (halves the size; the reader already accepts UTF-8); catch `OutOfMemoryError` at the import boundary and map it to `TOO_LARGE`; lower the cap to a size that was actually tested on the low-end reference device.
- **Status**: **Implemented in PR-11, limit not device-measured.** Format 4 is UTF-8 and written with `encodeToStream`; the pre-restore copy is streamed; import keeps the JSON bytes once and decodes them as a stream (no UTF-16 string beside them); `OutOfMemoryError` at the import boundary is `TOO_LARGE`; the cap is 128 MiB (was 256 MiB of UTF-16, about the same wallet size). A JVM test writes and reads 100,000 transactions; `BackupV4AndroidTest.aHundredThousandTransactionsRoundTrip` exists for the small-heap emulator but was not run (no device here), so the cap is a reasoned number, not a tested one. **Revised in PR-11.1:** the 128 MiB cap applies to format 4; UTF-16 files keep 256 MiB; the writer refuses to write what the reader would refuse; the scheduled run verifies the stored file by a streamed digest and the bytes already in memory (no second copy); manual export catches out of memory and deletes the unusable document. Still not device-measured.
- **Complexity**: S to M. **Tests**: import of a generated 100,000-transaction backup in an instrumented test on a small-heap emulator.

### 17.3 CI

Keep the pipeline as it is. Additions: the query-plan and round-trip tests ride in the existing emulator job; a manual "generate baseline profile" workflow; APK size reporting in the release-build job; a translation coverage report. No new required checks that would slow every PR by more than a couple of minutes. Do not add a second static analyser or a second screenshot tool.

---

## 18. Recommended libraries, APIs and external resources

Rule: prefer what the platform and AndroidX already provide. Every row is either already in the build or justified by a finding. Versions are those found on 5 December 2026; re-check before use.

### 18.1 Upgrades to things already used

| Library | From | To | Licence | Why | Notes |
|---|---|---|---|---|---|
| Compose (via BOM) | 1.7.8 | 1.13.1 (BOM 2026.12.00) | Apache-2.0 | `PLAT-01` | Done in PR-08; Paparazzi needed no change; needs `compileSdk` 37.1 |
| Compose Material 3 | 1.2.1 | 1.5.0 | Apache-2.0 | Expressive components, `MotionScheme`, sheet fixes | Use the standard motion scheme as base |
| `androidx.activity`, `lifecycle` | 1.9.1, 2.8.4 | current stable | Apache-2.0 | Needed by newer Compose; `collectAsStateWithLifecycle` | Add `lifecycle-runtime-compose` |
| `androidx.biometric` | 1.4.0-rc01 | 1.4.0 | Apache-2.0 | Stable release; result-launcher API for `SEC-01` | |
| Coil | 2.7.0 | keep, or 3.x later | Apache-2.0 | Not urgent | Separate change |

### 18.2 New dependencies recommended

| Library | Scope | Licence | Maintainer | Size and overhead | Used for | Compatibility question |
|---|---|---|---|---|---|---|
| `androidx.profileinstaller` | runtime (already transitive) | Apache-2.0 | Google | tiny | `PERF-01` | none |
| `androidx.benchmark` macro and micro, `androidx.baselineprofile` plugin | separate test module | Apache-2.0 | Google | not shipped | `PERF-07` | Plugin support for AGP 9.5 to confirm |
| `androidx.metrics:metrics-performance` (JankStats) | debug and benchmark builds | Apache-2.0 | Google | small | `PERF-07` | none |
| `androidx.core:core-splashscreen` | runtime | Apache-2.0 | Google | small | `MOT-07` | none |
| `androidx.lifecycle:lifecycle-runtime-compose` | runtime | Apache-2.0 | Google | small | `PERF-05` | match lifecycle version |
| LeakCanary | debug only | Apache-2.0 | Square | not shipped | `ARCH-05` | none |

### 18.3 Candidates to evaluate only if a stated need arises

| Library | Licence | Would be used for | Decision rule |
|---|---|---|---|
| Vico 3.4.x (`com.patrykandpatrick.vico:compose`) | Apache-2.0 | Trend charts in `NEW-03` | Add only if the existing canvas charts cannot provide axes, markers and scrolling with reasonable effort. `minSdk` 24, Compose-native, active releases. **Evaluated in PR-12 (`NEW-03`): not added**, the canvas charts provide them. |
| `androidx.compose.material3.adaptive` | Apache-2.0 | Two-pane layouts, `DSN-08` step 2 | Only if step 2 is built. |
| SQLCipher for Android 4.21.x | BSD-style | `SEC-08` proposal B | Only on explicit user demand; see section 19. |
| Navigation Event (`androidx.navigationevent`) | Apache-2.0 | Successor to `PredictiveBackHandler` | Adopt if the chosen `activity-compose` version deprecates the current API (`MOT-01`). |

### 18.4 Platform APIs to use instead of libraries

`javax.crypto` AES-GCM and PBKDF2 for backup encryption; Android Keystore for wrapping a stored backup password; `Activity.setRecentsScreenshotEnabled` and `FLAG_SECURE`; the Storage Access Framework with persisted tree permissions for scheduled backups; `java.util.Currency` for fraction digits and symbols; `RenderEffect` if `DSN-10` is ever built; `SystemClock.elapsedRealtime` for the lock timeout; Compose `animateItem`, `SeekableTransitionState`, `SharedTransitionLayout` for motion.

### 18.5 Assets

| Asset | Licence | Use |
|---|---|---|
| Material Symbols (Rounded) | Apache-2.0 | App chrome icons (`ICO-01`) |
| Raleway, Open Sans (variable) | SIL OFL 1.1 | Existing typefaces; variable files for size |
| Simple Icons | CC0 for icon data; marks remain trademarks | Existing rule in `LOGO_LICENSES.md`; no change |
| Tabler Icons | MIT, Copyright (c) 2020-2026 Paweł Kuna | The 414 `ic_vue_*` picker icons; notice in `ICON_LICENSES.md` and the Attributions screen |
| Former Iconsax IDs (`ic_vue_*`) | MIT (Tabler) per file, plus the licensed logos (`ICON_LICENSES.md`) | Replaced in PR-16 (`ICO-03`) |

### 18.6 Design references (for inspiration, not copying)

- Material 3 and Material 3 Expressive guidance and the research behind it (46 studies, more than 18,000 participants, per Google Design): useful for button groups, emphasis and motion physics.
- Fern's own credit-card screens: the internal reference for density and tone.
- Open-source finance apps reviewed for feature ideas: Cashew (flexible budget periods, selected-transaction budgets), Actual Budget (local-first, optional end-to-end encrypted sync, envelope budgeting). Both confirm that scheduled backups, flexible budgets and strong search are what users of local-first finance apps expect. Neither is a model for Fern's visual style.
- Commercial apps often cited for finance UI quality (for example Copilot Money, Monarch, YNAB, Wallet by BudgetBakers) were not installed or reviewed for this plan. Their commonly described patterns (a single hero number, dense one-line transaction rows, trend-first reports) match the direction in section 6, but nothing here is taken from them.

---

## 19. Rejected recommendations

| Proposal | Decision | Reason |
|---|---|---|
| Replace the custom navigation with Navigation 3 or Navigation Compose | Rejected | The custom host already does seekable predictive back, per-entry ViewModels and container transforms. Migration would touch all 30 screens for no user-visible gain and would risk the transitions that were just tuned. |
| Rewrite legacy screens to Material 3 in one pass | Rejected | 30,000 lines with no UI tests on most of them. The plan migrates screen by screen behind shared components. |
| Encrypt the database by default (SQLCipher) | Rejected as default; optional P3 | Android already encrypts app data at rest. The realistic attacker holds an unlocked phone, where the app would decrypt anyway. Costs: native library size, 5 to 15 % overhead, a risky one-time migration, and permanent data loss if a Keystore key is invalidated. |
| Bind the app lock to a Keystore `CryptoObject` | Rejected unless the database is encrypted | With nothing encrypted there is no key to release; it would add complexity and biometric-enrolment failure modes without adding protection. |
| Certificate pinning for the exchange-rate feed | Rejected | The data is public and not secret; the hosts are third-party CDNs whose certificates rotate outside the project's control, so pins would break silently. Sanity checks and manual overrides address the actual risk (wrong numbers). |
| Root, emulator or tamper detection; code obfuscation beyond R8 defaults | Rejected | Open-source app with no server secret. These punish legitimate users (custom ROMs are common among the audience of a FOSS finance app) and stop no relevant attacker. |
| Cloud sync, accounts, bank connections or aggregators | Rejected | Contradicts the local-first, account-free identity; needs servers, credentials and paid APIs. A user-chosen synced folder for backups (`NEW-01`) covers the off-device copy. |
| Reading bank SMS or notifications to create transactions | Rejected | Needs sensitive permissions that Google Play restricts, parses private messages, and is brittle per bank and language. |
| Cloud or on-device AI for categorisation, insights or chat | Rejected | Cloud breaks the privacy promise; on-device models add tens of megabytes and unpredictable results to an app whose value is exact numbers. Deterministic rules (`NEW-12`) cover the useful part. |
| Analytics or automatic crash reporting | Rejected | Removed on purpose. A local, user-shared crash log (`REL-02`) replaces it. |
| "Liquid glass" or blur as a style for content | Rejected | Section 6.4: lowers contrast behind amounts and costs GPU time on every scrolled frame. Glass is allowed only on navigation and controls, with tiers, a baseline and a budget (`DSN-10`). |
| Material 3 Expressive everywhere, expressive motion scheme as default | Rejected | Overshoot and bold shape changes on routine money actions conflict with the app's calm tone. Use selected components with the standard scheme. |
| Lottie or Rive animations | Rejected | A runtime and binary assets for effects that four small animated vectors cover. |
| A charting library added up front | Rejected | The custom charts work. `NEW-03` was built on them in PR-12 and showed no gap; see its status for what would change that. |
| Room 3, Kotlin Multiplatform, or a different DI framework | Rejected | No user benefit; large churn. |
| Storing money as integer minor units now | Deferred (P3) | Touches every table and the backup format. Do the `BigDecimal` policy first (`FIN-07`) and reassess. |
| Foreign keys on existing tables in the next migration | Rejected | Existing data can violate them (`FIN-02`), and because the owner chose to ask users instead of repairing automatically, it can keep violating them until each user answers. Reconsider only with a migration that tolerates unanswered rows. |
| Full-text search index | Rejected for now | `LIKE` over an indexed, limited query is enough at this scale; revisit with measurements. |
| Pull-to-refresh on Home | Rejected (as in the changelog) | Data is local and reloads on change; the gesture is used for the hub. |
| Replacing the radial add menu with a standard FAB | Rejected | It is distinctive and has shortcuts; replace only if an Expressive FAB menu keeps them. |
| Per-finding pull requests | Rejected | Related changes are grouped into 15 PRs to keep review and regression testing manageable. |
| Gamification, streaks, badges, ads, paid tiers | Rejected | Not what this product is. |
| Investment, stock or crypto price tracking | Rejected | Needs paid or unreliable price feeds; outside a spending tracker's scope. Crypto remains available as a manual-rate currency. |
| Renaming `com.fernwallet.*` packages | Rejected (existing decision) | Churn without benefit; documented in `docs/Package-Identity.md`. |
| `MathContext.DECIMAL64` for conversions (`FIN-01` approach, step 1) | Rejected in PR-01 | 16 digits drop the minor unit for 10¹² at a rate of 10⁻⁶ (10¹⁸ needs 20 digits). DECIMAL128 costs nothing measurable here. |
| A `Double.toMoney()` helper and a ban on `Double.toBigDecimal()` (`FIN-01` approach, steps 2 and 4) | Rejected in PR-01 | `BigDecimal.valueOf(d)` is the same `Double.toString` conversion, so the helper changes nothing once division takes a `MathContext`; detekt runs without type resolution here, so a forbidden-call rule could not see BigDecimal operators. |
| Unknown enum text in Room type converters maps to a safe default (`REL-02` step 2) | Rejected in PR-02 | A default would give a financial row a type or interval it never had. Unknown values can't be written today (import parsing rejects them), so a crash on read would point at real corruption. |
| Local crash log and strict mode (`REL-02` steps 3 and 4) | Deferred from PR-02 | New infrastructure, not a reliability fix; revisit with `SUP-01`. |
| Repository returns rejected-row counts (`FIN-06` approach, step 1) | Rejected in PR-02 | Every caller would change to carry a count that one `countInvalid()` query gives the Settings notice. |
| Fix or delete actions for invalid rows (`FIN-06`) | Deferred from PR-02 | Deleting financial rows needs its own decision and an Undo; the notice reports them only. |
| "Safe for spreadsheets" switch for CSV export (`FIN-10`) | Rejected in PR-02 | The prefix is always on and lossless for Fern import; a switch adds UI nobody asked for. |
| Moving PR-02's multi-step writes into `shared/domain` use cases (`FIN-05`) | Deferred to `ARCH-02` | The transaction boundary is what fixes the defect; the move would double the diff without changing behaviour. |
| `registerForAuthenticationResult` launcher API (`SEC-01` step 7) | Rejected in PR-03 | Biometric is updated to 1.4.0, but the classic `BiometricPrompt` built in `onCreate` already survives recreation; switching APIs changes no behaviour. |
| Separate "show amounts on widget" option at placement (`SEC-09`) | Rejected in PR-03 | Needs a widget configuration activity; the widget follows "Hide balance" and the app lock instead. |
| Explanation screen before the notification prompt (`REL-01`) | Rejected in PR-03 | The prompt only appears after the user turned on a notifying feature or tapped the notice that explains it. |

---

## 20. Prioritized implementation roadmap

### 20.1 All findings by priority

| Priority | Findings |
|---|---|
| **P0** | `FIN-01` conversion scale; `FIN-02` orphan transfers and refused backups |
| **P1** | `FIN-03`, `FIN-04`, `FIN-05`, `FIN-06`; `SEC-01`, `SEC-02`; `REL-01`; `PERF-01`, `PERF-02`, `PERF-03`, `PERF-07`; `ARCH-01`, `ARCH-02`; `PLAT-01`, `PLAT-02` (gate for the first Google Play release, a future channel); `INT-01`; `TST-01`, `TST-02`; `NEW-01`, `NEW-02`; `DSN-08` (once API 36 is targeted) |
| **P2** | `FIN-07`, `FIN-08`, `FIN-09`; `SEC-03` to `SEC-07`, `SEC-08` (A); `SUP-02`; `PERF-04`, `PERF-05`, `PERF-06`, `PERF-09`, `PERF-10`; `ARCH-03`, `ARCH-04`, `ARCH-05`; `DSN-01` to `DSN-07`, `DSN-09`, `DSN-10`; `MOT-01` to `MOT-05`, `MOT-07`; `INT-02` to `INT-05`, `INT-07`, `INT-08`; `ICO-01`, `ICO-03`, `ICO-04`; `TST-03` to `TST-07`; `REL-02`; `NEW-03` to `NEW-08` |
| **P3** | `FIN-10`; `SEC-08` (B), `SEC-09`; `SUP-01`; `PERF-08`; `ARCH-06`; `MOT-06`; `INT-06`; `ICO-02`, `ICO-05`, `ICO-06`, `ICO-07`; `REL-03`; `NEW-09` to `NEW-18` |

### 20.2 Phases

| Phase | Goal | PRs | Exit condition |
|---|---|---|---|
| 0. Stop the bleeding | Money and backups are correct | PR-01 (implemented) | The two P0 defects have failing-then-passing tests; a patch release can ship |
| 1. Trust | Writes are atomic, failures are visible, the lock and reminders work | PR-02, PR-03 | No silent failure paths in save, delete, wipe; lock checklist passes |
| 2. Measure and speed up | Numbers exist; startup and data paths are fast | PR-04, PR-05 | First benchmark baseline recorded; indexes in place |
| 3. One core | One ledger; recurring payments that keep going | PR-06, PR-07 | Home, Accounts and widget on the ledger; old and new paths agree |
| 4. Platform | Current toolkit and target SDK | PR-08, PR-09 | API 36, goldens re-recorded, tablet-safe |
| 5. One look | Design system, core screens, secondary screens | PR-10 | No screen imports from `temp/old-design`; one sheet; one chrome |
| 6. More value | Backups v3, insights and tools | PR-11, PR-12 | Scheduled backup restorable; trends and filters shipped |
| 7. Ship | Localization, accessibility, FOSS flavor, release | PR-13 | Release checklist in section 23 passes |

Phases 0 to 2 are independent of any visual decision and can start immediately; the decision phase 0 needed (how account deletion treats transfers) is made. Phase 5 needs the owner decisions still open in section 24.4.

---

## 21. PR-by-PR implementation blueprint

Each blueprint is meant to be handed to an engineer or coding agent together with the finding records it lists. "Capability" describes the kind of model or engineer suited to the work: **A** = strongest available reasoning model at high effort, for changes where a subtle mistake costs users money or data; **B** = strong general coding model at medium to high effort; **C** = fast model at medium effort for mechanical, well-specified work. Every PR must: keep the working tree free of unrelated changes, add or update tests in the same PR, update `CHANGELOG.md`, and state what was and was not verified on a device.

### PR-01 Money and backup integrity
- **Status**: **Implemented** (pull request "PR-01: money and backup integrity"). Verified: JVM unit tests of `shared/data/core`, `shared/domain`, `temp/legacy-code` and the touched feature modules, Paparazzi verification of the touched feature modules, `detekt`, `lintRelease` with the lint gate, the compose-stability check, `:app:assembleDebug`, and compilation of the new Room androidTest. Not verified: anything on a device or emulator (the androidTest was compiled, not run), and the new dialogs visually (no golden: Paparazzi does not capture dialog windows).
- **Deviations from the sequence below**, each with its reason:
  - Step 2: `MathContext.DECIMAL128`, not DECIMAL64, and no `Double.toMoney()` helper (see section 19). The transfer editor's own rate division (`EditTransactionViewModel`) had the same defect and is fixed too.
  - Step 4: the keep branch is one row-level rule (`OrphanTransfers`) shared by account deletion, import and recovery rather than a call to `DeleteCreditCardUseCase.preservedSides`: dangling transfers cannot be mapped to models, which `preservedSides` needs. A test checks that both produce the same rows. The preview is re-checked inside the delete transaction, so a stale preview changes nothing. Loan references are left as they are (a loan whose account is gone already falls back to the base currency, and backups do not check loans).
  - Step 6: the one-time prompt appears on the main screen at start-up; **Later** stops it from opening by itself and the Settings notice stays until the user answers. Undo restores exactly the rows the repair changed (not a whole-wallet snapshot, which would also undo later edits and drop soft-deleted rows); it refuses if any of them changed since.
  - Step 7: no detekt rule (detekt runs without type resolution). The stubs carry `@UnfinishedDomainApi` (`@RequiresOptIn(level = ERROR)`) instead of `@Deprecated(level = ERROR)` or removed `@Inject` constructors.
- **Objective**: Fix the two P0 defects and pin the current money path with tests.
- **Findings**: `FIN-01`, `FIN-02`, `TST-01` (exchange, fold, value functions, account deletion), `ARCH-01` (compile-time guard only).
- **Modules and files**: `temp/legacy-code` (`domain/pure/exchange/Exchange.kt`, `ExchangeTrns.kt`, `domain/pure/transaction/*`), `shared/data/core` (`temp/migration/TempMigrationUtils.kt`, `backup/BackupIdentity.kt`, `backup/BackupDataUseCase.kt`, mappers), `shared/domain` (new `account/DeleteAccountUseCase.kt`, shared conversion code with `creditcard/DeleteCreditCardUseCase.kt`), `feature/transactions` (`TransactionsViewModel.deleteAccount`, the delete dialog in `TransactionsScreen.kt`), the import screen in `feature/import-data`, string resources, `config/detekt`.
- **Sequence**:
  1. Characterization tests for `exchange()`, `foldTransactions`, `AccountValueFunctions`, `WalletValueFunctions` with today's results, including the rows of the `FIN-01` table marked as known-wrong.
  2. `Double.toMoney()` helper; replace `toBigDecimal()` on money values; `MathContext.DECIMAL64` division and multiplication; `signum()` zero checks. Flip the known-wrong expectations.
  3. Property tests (round trip, bound against exact arithmetic).
  4. `DeleteAccountUseCase` in one DB transaction with both answers (keep on the other accounts, or delete) and a read-only preview; delete dialog with counts and the required choice, shown only when the account has transfers with other accounts; wire the ViewModel.
  5. Import: ask the same question instead of refusing a file with dangling transfers, apply the answer inside the import transaction; result screen message; keep refusing rows without a source account.
  6. One-time prompt for transfers that are already dangling: same two answers, snapshot first, Undo, postponable with a Settings notice. Nothing changes without an answer.
  7. detekt rule banning `BigDecimal` `/` and `Double.toBigDecimal()` outside the helper; `@Deprecated(level = ERROR)` or removed `@Inject` on the stub use cases.
- **Prerequisites**: none.
- **Benefits**: Correct converted totals; backups always restorable; consistent balances after account deletion.
- **Regression risks**: Totals change for multi-currency users, and for users with dangling transfers once they answer the prompt. The first must be explained in release notes; the second is shown per account in the prompt itself. This PR now contains UI (one dialog, one prompt), so it needs goldens and a manual pass on a device.
- **Tests**: New `ExchangeTest`, `FoldTransactionsTest`, `DeleteAccountUseCaseTest` (both answers, preview, no-transfer case); ViewModel test that a dismissed dialog deletes nothing; goldens for the dialog; extended `BackupRestoreIdentityTest` and `BackupDataUseCaseAndroidTest` with a dangling-transfer fixture under both answers and cancel; prompt and Undo test on a seeded database.
- **Acceptance**: Criteria of `FIN-01` and `FIN-02`.
- **Capability**: A, high effort.

### PR-02 Atomic writes, visible failures, complete wipe
- **Status**: **Implemented** (pull request #73). Verified: JVM unit tests of all modules, Robolectric tests on real Room in `shared/ui/ui-tests` (`AtomicWritesRoomTest`: pay rollback, double and stale pay, invalid-row counts, wipe rollback, marker write failure, failure after commit with imports and reminders blocked until finished, consecutive failures, concurrent wipes, refused Undo, a blank-named account keeping its transactions, CSV export then import through `CSVImporter`), Paparazzi verification of settings, transactions and main, `detekt`, `lintRelease` with the lint gate, the compose-stability check and `:app:assembleDebug`. Not verified: anything on a device. Deviations, each explained in its finding record and in section 19: the writes stay in their ViewModels and `PlannedPaymentsLogic` (no new use cases), no `SaveResult` type (toasts plus the form staying open), no repository API change for rejected rows, no tolerant enum converters, no crash log, no CSV switch. Still open from TST-03: the `TransactionsViewModel` reload-guard test (same reason as in PR-01), and ViewModel tests of the editor guards.
- **Objective**: No multi-row action can half-finish; no save can fail silently; "delete everything" deletes everything.
- **Findings**: `FIN-05`, `FIN-06`, `INT-01`, `INT-04` (save guards), `SEC-02`, `REL-02` (calculators skip bad rows, tolerant converters), `FIN-10`.
- **Modules and files**: `shared/domain` (new use cases: save transaction with tags and loan effects, delete loan, pay or skip planned payment, wipe all data), `shared/data/core` (`TransactionRepository` rejected-row reporting, `RoomTypeConverters`), `feature/edit-transaction`, `feature/planned-payments`, `feature/loans`, `feature/settings`, `temp/legacy-code` (`LogoutLogic`, `PlannedPaymentsLogic`, `LoanTransactionsCore`), `shared/ui/core` (failure snackbar).
- **Sequence**: (1) Result type for saves and a failing-fake test per editor. (2) Move each multi-step write into a use case wrapped in `DbTransactionRunner.run`. (3) Repository returns rejected-row counts; Settings notice. (4) `WipeAllDataUseCase` including snapshots, work, notifications and widget state. (5) Replace `printStackTrace()` in touched files with Timber. (6) CSV export fixes.
- **Prerequisites**: PR-01 (shares `DeleteAccountUseCase` and transaction patterns).
- **Benefits**: A crash or error can no longer leave half-written data; the user is told when something was not saved; erased data is really gone.
- **Risks**: Longer transactions; behaviour change when a save that used to be silently skipped now shows an error.
- **Tests**: Failure-injection androidTests per action; ViewModel tests; wipe test that lists app directories.
- **Acceptance**: Criteria of the listed findings.
- **Capability**: A, high effort.

### PR-03 App lock, notification permission, privacy
- **Status**: **Implemented** (pull request "PR-03: app lock, notification permission, privacy"). Verified: JVM unit tests of all modules (`LockPolicyTest`, `RequestedTransactionTypeTest`), Robolectric `PrivacyTest` (card reminder visibility and redaction, widget rule, hide-in-recents default, preference observation), Paparazzi verification of settings, credit cards, transactions and main, `detekt`, `lintRelease` with the lint gate, compose stability, and the release APK policy check on a locally signed release build. Not verified: anything on a device (checklist in the PR).
- **Objective**: The lock cannot be bypassed by time or configuration; reminders can actually appear; sensitive content is not shown where it should not be.
- **Findings**: `SEC-01`, `SEC-03`, `SEC-04`, `SEC-05`, `SEC-07`, `SEC-09`, `REL-01`.
- **Modules and files**: `app` (`RootActivity`, `RootViewModel`, `AppLockedScreen`, manifest, new `data_extraction_rules.xml`), `feature/settings`, `feature/credit-cards` (reminder toggle), `temp/legacy-code/notification/*`, `widget/balance`, `gradle/libs.versions.toml`, `.github/apk-policy.json`.
- **Sequence**: (1) `LockPolicy` with injected clock and unit tests. (2) Wire to lifecycle (`onStop` / `onStart`), preference as flow, authentication for enable and disable, no auto-unlock. (3) Biometric 1.4.0 launcher API. (4) Privacy settings for recents and screenshots. (5) Notification permission flow and redacted public versions. (6) `singleTask`, `onNewIntent`, string-only extras, tile opens add-expense. (7) Data extraction rules, tooling dependency scope, unused dependency removal, file-launcher fixes.
- **Prerequisites**: none (can run in parallel with PR-02).
- **Benefits**: The lock holds, reminders reach users on Android 13 and later, and balances stay off the lock screen and recents.
- **Risks**: Lock-out scenarios; task and launch-mode changes affecting widgets and shortcuts.
- **Tests**: `LockPolicyTest`, Robolectric settings and intent tests, notification content tests, smoke test additions. Manual device checklist in the PR description: API 28, 33 and latest; fingerprint, PIN-only and no-credential devices.
- **Acceptance**: Criteria of the listed findings.
- **Capability**: A, high effort. Needs a physical device or emulator for the checklist.

### PR-04 Benchmarks, baseline profile, startup
- **Status**: **Implemented** (pull request "PR-04: benchmarks, baseline profile, startup"). Verified: JVM unit tests of all modules (860 passed, including `BenchmarkSeedTest` and the Robolectric tests), `check_apk_policy.py` and `apk_size_report.py` tests, detekt, a real release build (policy passes, stability check passes), the benchmark variants and both benchmark APKs build, `actionlint` and `zizmor` on the new workflow. **Not verified**: anything that needs a device, which is every performance number, the generated profile and the splash. Details and the measured before/after table: `docs/PERFORMANCE.md`.
- **Deviations from the sequence below**: step 3 recorded no numbers (no device) and step 5 did not replace the handwritten profile (the manual workflow does the generation; the adoption steps are in `docs/PERFORMANCE.md`). The new modules are `:benchmark:seed`, `:benchmark:macro` and `:benchmark:micro` instead of a single `:benchmark`, because the macrobenchmark APK must not contain the app's data layer.
- **Objective**: Make performance measurable and get the cheap startup wins.
- **Findings**: `PERF-07`, `PERF-01`, `MOT-07`, `PERF-08` (size reporting only), `PERF-06` (stability config).
- **Modules and files**: new `:benchmark` module, `settings.gradle.kts`, `app` manifest and `baseline-prof.txt`, `scripts/ci/check_apk_policy.py`, a seed-data utility, `.github/workflows` (manual profile-generation workflow, APK size step).
- **Sequence**: (1) Confirm benchmark and baseline-profile plugin compatibility with AGP 9.5. (2) Seed-data loader for the reference data set. (3) Macrobenchmark journeys and first baseline numbers recorded in `docs/PERFORMANCE.md` (a new file created by that PR). (4) Manifest fix for App Startup; verify profile installation. (5) Generated baseline profile replaces the hand-written one. (6) Splash screen API. (7) Compose stability configuration file.
- **Prerequisites**: none.
- **Benefits**: Performance claims become checkable; faster first launches on sideloaded installs.
- **Risks**: Build-time increase; variant configuration mistakes that could ship a benchmark build. The release workflow must reject non-release variants (it already rejects debug-signed builds).
- **Tests**: The benchmarks themselves; APK policy check for the initializer.
- **Acceptance**: `PERF-07` and `PERF-01` criteria; a recorded baseline.
- **Capability**: B, medium to high effort. Needs a physical device for meaningful numbers.

### PR-05 Schema 133, indexes, rate metadata, network hygiene, offline mode
- **Status**: **Implemented, revised by owner decision 3** (pull request "PR-05: fully offline architecture and database optimization"). The network items (`PERF-10`, `SEC-06`, `NEW-07`, sequence steps 3 and 4, mock-engine and offline-mode tests) became "remove all network use"; see those records. Review fixes: Hilt worker factories, `FIN-03` notice, rates in backups, Unicode and long-query search, widget retry, early return and immediate hiding, CI target for emulator tests. Verified: all JVM tests, Paparazzi verification, detekt, lint gate, Compose stability, a signed release APK and AAB (no `INTERNET`; the policy fails main's APK), the benchmark builds. Device-only checks are open: the migration androidTests run in CI's emulator job; widget, exchange-rates and search behaviour on a phone are manual.
- **Objective**: One additive migration that makes queries scale and rates trustworthy; a network layer that is bounded and can be switched off.
- **Findings**: `PERF-02`, `FIN-08`, `PERF-04`, `PERF-10`, `SEC-06`, `NEW-07`, `PERF-09`, `TST-02`.
- **Modules and files**: `shared/data/core` (entities, `Migration132to133`, schema `133.json`, DAOs, `KtorClientModule`, `RemoteExchangeRatesDataSourceImpl`, `ExchangeRatesRepository`), `shared/domain` (`SyncExchangeRatesUseCase`), `feature/search`, `feature/exchange-rates`, `feature/settings`, `feature/main` (sync trigger), `widget/balance`, `app/src/main/res/xml/network_security_config.xml`.
- **Sequence**: (1) Entities with indexes and `exchange_rates.updatedAt`; hand-written migration; migration and query-plan tests. (2) Rate sanity checks and update time in UI. (3) Timeouts, debug-only logging, sync interval. (4) Offline mode switch honoured by every network caller. (5) SQL search with debounce and cancellation. (6) Widget update through a worker. (7) Full-chain migration test and backup corpus test.
- **Prerequisites**: PR-01 (dangling transfers are resolved only when each user answers, so no foreign keys are added here). PR-04 for before and after numbers.
- **Benefits**: Queries stop slowing down as history grows; rates carry a date and cannot be silently replaced by nonsense; the app can run with no network at all.
- **Risks**: Migration time on large databases; insert slowdown; schema export mismatch between annotation and SQL.
- **Tests**: `FernRoomDatabaseMigrationTest` extended; `EXPLAIN QUERY PLAN` test; mock-engine network tests; offline-mode test.
- **Acceptance**: Criteria of the listed findings; benchmark numbers recorded.
- **Capability**: A for the migration, B for the rest; high effort overall.

### PR-06 Ledger core: Home, Accounts and widget
- **Status**: **Implemented** (pull request "PR-06: financial ledger correctness and performance"). Verified: JVM unit tests of all modules (897 tests), Robolectric tests on the real app (`LedgerInvalidationTest`), Paparazzi verification, `detekt`, `lintRelease` with the lint gate, compilation of the microbenchmarks. Not verified: anything on a device (no benchmark run; the JVM measurements in `docs/PERFORMANCE.md` are not phone timings), the new notices and the "?" rate visually. Deviations, each explained in its finding record: the ledger is in `temp/legacy-code`, not `shared/domain`; no SQL aggregates (`PERF-03` step 3 rejected for precision); property tests replace the debug-build shadow comparison; `ExchangeRatesLogic` stays as an adapter; screens other than the widget are not reloaded on every write.
- **Objective**: One calculation engine for balances, totals and conversion, adopted by the most-used surfaces.
- **Findings**: `ARCH-02` (steps 1 and 2), `ARCH-01` (implement or delete), `FIN-03`, `FIN-07`, `PERF-03`, `PERF-05`.
- **Modules and files**: `shared/domain` (new `ledger/*`, replacing the stub use cases), `shared/data/core` (aggregate DAO queries, invalidation signal), `feature/home`, `feature/accounts`, `feature/main`, `widget/balance`, `temp/legacy-code` (callers only; old code stays until PR-10).
- **Sequence**: (1) Pure calculators and property tests. (2) Aggregate queries. (3) Explicit "no rate" result and the incomplete-total notice component. (4) Home on the ledger with a debug-build comparison against the old path. (5) Accounts and widget. (6) Lifecycle-aware collection and a single invalidation signal.
- **Prerequisites**: PR-01, PR-05.
- **Benefits**: The same number on Home, Accounts and the widget, computed once and quickly; honest totals when a rate is missing.
- **Risks**: The highest in the plan (every headline number). Ship the comparison in a beta before deleting anything.
- **Tests**: Property tests listed in `TST-01`; microbenchmarks; `CreditCardBalanceConsistencyTest`; ViewModel tests with missing rates.
- **Acceptance**: `ARCH-02` and `PERF-03` criteria for the three surfaces; zero differences logged by the comparison across the test corpus and a beta period.
- **Capability**: A, high effort.

### PR-07 Planned payments that keep going, and reminders
- **Status**: **Implemented** (pull request "PR-07: reliable recurring payments, subscriptions and local reminders"). Verified: JVM and Robolectric tests of the new code (calculator, top-up on real Room, skip and Undo, reminders, request gating), the existing suites, `detekt`, and `lintRelease`. Not verified: anything on a device (reminders after Doze, the notification buttons with a real lock screen, a time-zone change, the Settings row and the summary card visually; neither screen has a golden), and no database exported by an older release was run through it (legacy rows are simulated). Deviations: see the finding records (`FIN-04`: module of the use case, 12-occurrence horizon; `NEW-02`: one notification per payment, global setting; `INT-02`: skip only). No schema change, so no migration test.
- **Objective**: Recurring payments never run out; due items can notify.
- **Findings**: `FIN-04`, `NEW-02`, `NEW-05` (summary header), `INT-02` (skip with Undo).
- **Modules and files**: `shared/domain` (new `planned/RecurrenceCalculator`, `TopUpPlannedPaymentsUseCase`, generalized reminder planner), `temp/legacy-code` (`PlannedPaymentsGenerator`, `IntervalTypeExt`, `notification/*`), `feature/planned-payments`, `feature/home` (due sections), `app` (start-up top-up).
- **Sequence**: (1) Calculator with property tests. (2) Top-up use case in one transaction; matching with existing rows. (3) Triggers: app start, after import, daily worker. (4) Reminder planner shared with cards; notification actions through the lock. (5) Subscriptions summary. 
- **Prerequisites**: PR-02 (atomic pay and skip), PR-03 (permission and notification privacy).
- **Benefits**: Recurring payments continue indefinitely and can remind the user when due.
- **Risks**: Duplicated or shifted occurrences for existing rules.
- **Tests**: Calculator property tests; use-case tests with a test clock; migration-style test on a database exported before the change.
- **Acceptance**: `FIN-04` and `NEW-02` criteria.
- **Capability**: A, high effort.

### PR-08 Compose, Material 3 and AndroidX upgrade
- **Status**: **Implemented** (pull request "PR-08: Compose, Material 3 and AndroidX modernization"). Verified on a desktop JVM and in CI-equivalent runs: all unit and Robolectric tests, Paparazzi, `detekt`, `lintRelease` and its gate, release APK and AAB with R8, the APK policy (permissions, exported components, no `INTERNET`), the Compose stability check, and the CI tooling tests. Not verified: anything on a device or emulator (no benchmark run, so no startup or frame numbers; predictive back, container transform and widget on a launcher by eye). See `PLAT-01`, `MOT-01` and `docs/PERFORMANCE.md`.
- **Objective**: Current stable toolkit with no functional change.
- **Findings**: `PLAT-01`, `MOT-01`.
- **Modules and files**: `gradle/libs.versions.toml`, `buildSrc`, every module that fails to compile, all golden images.
- **Sequence**: As in `PLAT-01`. Nothing else in this PR.
- **Prerequisites**: PR-04 (baseline numbers). Best done while no large UI PR is open.
- **Benefits**: Six releases of fixes and performance work; unlocks Material 3 Expressive components and stable transition APIs for the design phase.
- **Risks**: Wide but shallow regressions; Paparazzi compatibility.
- **Tests**: Whole suite; golden diff review; benchmarks before and after.
- **Acceptance**: `PLAT-01` criteria.
- **Capability**: B, high effort (breadth, many small judgement calls on deprecations).

### PR-09 API 36, large screens and state restoration
- **Status**: **Implemented** (pull request "PR-09: platform modernization and lifecycle reliability"). Verified on a desktop JVM: all unit, Robolectric and Paparazzi tests (1,084 JVM tests, no golden changed), `detekt`, `lintRelease` and its gate, the release APK and AAB (policy, signature, `targetSdk=36`, 16 KB alignment), the CI tooling tests. **Not verified**: anything on a device or emulator (API 28 to 36 smoke tests, a tablet, process death with `am kill`, notification actions and widgets on Android 15 and 16), the PR-04 benchmarks. Per finding: `PLAT-02`, `DSN-08`, `ARCH-03`, `ARCH-05`, `MOT-04`, `TST-04`.
- **Objective**: Meet the target-SDK requirement that the future Google Play release depends on, and behave correctly when the system rotates, resizes or kills the app.
- **Findings**: `PLAT-02`, `DSN-08` (step 1), `ARCH-03`, `MOT-04`, `ARCH-05`, `TST-04`.
- **Modules and files**: `gradle/libs.versions.toml` (`target-sdk`), `app` manifest, `shared/ui/navigation` (`Navigation`, `NavigationRoot`, `Screens.kt`), `temp/old-design` (`FernUI.kt`), editors in `feature/edit-transaction`, `feature/planned-payments`, `feature/credit-cards`, `feature/onboarding`, `feature/import-data`, `shared/data/core` (`RepositoryMemo`).
- **Sequence**: (1) Serializable screens, saved back stack, `SaveableStateHolder`. (2) Form state in `SavedStateHandle` for three editors. (3) Width-capped containers and window size class. (4) Remove the two back overrides. (5) Thread-safe memo. (6) Raise target SDK to 35, then 36; fix what breaks. (7) Flip the first legacy screens to per-entry ViewModels.
- **Prerequisites**: PR-08.
- **Benefits**: The app becomes eligible for Google Play when the owner opens that channel, works on tablets and foldables, and keeps the user's place and input when the system recreates it.
- **Risks**: Legacy screens depending on shared ViewModels; inset regressions.
- **Tests**: Recreate and process-death tests; goldens at wide sizes; smoke test on API 28 to 36.
- **Acceptance**: `PLAT-02`, `DSN-08` step 1 and `ARCH-03` criteria (the last for the three editors).
- **Capability**: A, high effort. Needs emulators at several API levels and a tablet profile.

### PR-10 Incremental UI/UX, motion, icon, component and secondary-screen refinement
- **Status**: **Parts A and B partly done, Part C partly done** (see the Part C notes below; the unfinished items of each finding are in its status line). Earlier: **Part A and Part B done except the items listed in each finding's status** (branch `pr-10-ui-ux-refinement`, PR #83): `DSN-06`, `MOT-02`, `ICO-04` implemented; `DSN-01`, `DSN-02`, `DSN-04`, `DSN-07`, `ICO-01`, `ARCH-04` partly; `ICO-03` documented with the question open. `DSN-03`, `DSN-05`, `MOT-03`, `MOT-05`, `INT-03`, `INT-05`, `INT-07` and `TST-03` (Part B) are each partly done, see their status lines. Part C: see its notes. This is the old PR-10 to PR-12 combined (decision of 2026-12-12), because their findings share files, goldens and review.
- **Objective**: Refine what exists, never redesign it: tokens, components, motion, icons, the daily screens and every secondary screen, in small focused commits, each keeping the screen's appearance unless its own acceptance list says otherwise. Split into several PRs only if one cannot be verified safely.
- **Permanent UI/UX direction** (applies to this PR and everything after): inspect the real Compose source and goldens before touching a screen; **preserve** the Home and Accounts two-tab navigation with the scroll-aware bottom bar; the collapsing Home header, animated amounts, month swipes and privacy controls; the Quick Access circular reveal, draggable chevron, tile wave and gesture physics; the custom FAB fan-out, directional shortcuts, rubber-band resistance and planned-payment action; customizable account appearances, compact mode and the credit-card section; the transaction editor hierarchy, the draggable account and amount sheet and its interactions; FernTheme customization, the visual identity and `FernMotion`. Change only what a finding names.
- **Findings**: all of Part A, B and C below (`DSN-01`, `DSN-02`, `DSN-03`, `DSN-04`, `DSN-05`, `DSN-06`, `DSN-07`, `ARCH-04`, `MOT-02`, `MOT-03`, `MOT-05`, `ICO-01`, `ICO-03`, `ICO-04`, `INT-03`, `INT-05`, `INT-07`, `TST-03`, plus the section 7 rows, `ARCH-02` steps 3 to 5, `ARCH-03` for the remaining screens, section 15 removals, CSV preset consolidation, the widget merge and `INT-02`). Nothing from the three original entries is dropped; the financial, legacy-cleanup, CSV-compatibility and security requirements inside them (ledger numbers, import presets with a real sample per preset, `CSVImporter` removal only after that, the Reports-equals-ledger property test) stay in force.
- **Order of work**: Part A, then B, then C, as focused commits; goldens are re-recorded once per part with reviewed diffs. Its prerequisites are the union of the three: PR-08 (done), PR-06 for data (done), PR-09 for state, and the owner decisions in section 24.4.
- **Done in PR-09 for this entry**: `ARCH-03` (the three editors, serializable routes, saved back stack), `MOT-04`, `DSN-08` step 1 and `ARCH-05`. The remaining legacy screens still have `isLegacy = true`; flipping them is Part C.

#### Part A (was PR-10): Fern design system foundation
- **Objective**: One theme, one set of components, one icon family for chrome, one motion vocabulary.
- **Findings**: `DSN-01`, `DSN-02` (components and lint rule), `DSN-04`, `DSN-06`, `DSN-07`, `ARCH-04`, `MOT-02`, `ICO-01`, `ICO-03`, `ICO-04`.
- **Modules and files**: `shared/ui/core` (theme, tokens, `FernTopBar`, `FernBottomAction`, `FernAmount`, `FernEmptyState`, `FernLoading`, motion package, drawables), `temp/old-design` (aliases), detekt and module-graph rules, all goldens.
- **Sequence**: (1) Tokens and theme mapping; re-record goldens once. (2) Components with their own goldens. (3) Motion consolidation. (4) Icon replacement from the usage list; `ICON_LICENSES.md`. (5) Dynamic colour preset.
- **Prerequisites**: PR-08 (done). Owner decisions in section 24.4.
- **Benefits**: Every later screen change draws from one set of tokens and components; the chosen accent and typeface apply everywhere.
- **Risks**: Every screen shifts slightly; review cost of golden diffs.
- **Tests**: Goldens; mapping unit tests; contrast tests.
- **Acceptance**: Criteria of the listed findings.
- **Capability**: B, high effort, with a human design review of the golden diffs.

#### Part B (was PR-11): core screens and one sheet
- **Objective**: The screens used every day adopt the design system: Home list, Accounts, account screen, transaction editor, and the shared sheet.
- **Findings**: `DSN-03`, `DSN-05`, `MOT-03`, `MOT-05` (card and category routes), `INT-03`, `INT-05`, `INT-07`, `TST-03`.
- **Modules and files**: `shared/ui/core` (`FernTransactionRow`, `FernAccountTile`, `FernSheet`), `feature/home`, `feature/accounts`, `feature/transactions`, `feature/edit-transaction`, `feature/main`, `temp/legacy-code` (modals being ported).
- **Sequence**: (1) `FernSheet` and three ported modals; device comparison; decide the engine. (2) Transaction rows on Home, then everywhere the list is used. (3) Account tiles and account screen header. (4) Editor layout and inline validation, with task timing before and after. (5) Remaining modals. (6) New container routes.
- **Prerequisites**: Part A; PR-06 for data (done); PR-09 for state (done).
- **Benefits**: The daily screens become denser, more consistent and easier to scan, with one sheet behaviour.
- **Risks**: Muscle memory in the editor; transition start and end bounds.
- **Tests**: Goldens for every changed screen and state; back and nested-sheet tests; macrobenchmark scroll and transition.
- **Acceptance**: Criteria of the listed findings; performance budgets in 11.1 hold.
- **Capability**: B, high effort. Device required. Consider splitting into two PRs (sheets and editor; lists and accounts) if review size demands it.

#### Part C (was PR-12): secondary screens and legacy removal
- **Re-scope (2026-12-25): the rest of Part C is post-release work.** That is the legacy layer (about 35,000 lines), the 18 `isLegacy` screens, `ExchangeRatesLogic`, `CSVImporter` and `temp/old-design`. This plan's own rules require a beta comparison before anything that computes money is deleted, and a device for each screen that changes behaviour. Neither exists before the first release. The money defects found in that code were fixed where they are (#102) instead of by rewriting it.
- **Status (PR #83, Part C so far)**: **Done:** the Reports-equals-ledger property test and the Reports transfer fix (`ARCH-02`); per-entry ViewModels for the exchange rates and balance screens (`ARCH-03`); one implementation behind the two add-transaction widgets; `PLAN.md` archived and the unused non-legacy category act deleted (section 15); the permanent icon-ID compatibility list `docs/compat/icon-ids.txt` with its CI test (`ICO-03`); saved custom colours that cannot be read are not applied on any preset and are kept, with a label in the editor (`DSN-06`); the column mapping of all ten import apps pinned. **Done in the audit round:** the Reports-against-ledger test on real Room data with the fix above (`ARCH-02`); the icon-ID list now pins the original 305 IDs by a SHA-256 of the sorted list as shipped before PR-10 (commit `2acf83c`, verified equal to both the drawable files and the picker list at that commit), so swapping or renaming an ID with the count unchanged fails the test, and new IDs go below an "added" marker.
**Done for the secondary screens (accessibility, localisation, states; no redesign):**
  - *Icon buttons* (`CircleButton`, `CircleButtonFilled`, `CircleButtonFilledGradient`, used by every secondary screen): they had no role and a default label of the English word "icon". The default is removed, so the compiler lists every caller; Back, Close, Sort, Filter, Reorder, Add income/expense, Clear and the sheet expander now have real labels (the expander also reports Expanded/Collapsed) and `Role.Button`. Compose already extends their touch target to 48 dp for hit testing (asserted in `CircleButtonAccessibilityTest`); making the layout 48 dp was tried and dropped because it moved 28 goldens by a few pixels for no gain.
  - *Pickers*: icon choices and currency rows are `selectable` radio buttons with a readable name (the raw `ic_vue_*` id or "item icon" was read before; list icons are decorative); the category icon chooser has a label and role; the search clear icon is a labelled button; cards on Categories, Loans, Loan records, Planned payments, Recurring rule, Pie chart and Exchange rates have `Role.Button`; the Loans tabs are `Role.Tab` with selected state; Settings' version and the Terms and Privacy pills are 48 dp buttons; the Reports filter overlay's "Clean filter", "Select all/Clear all" and the amount range are buttons of 48 dp.
  - *Lock screen*: the explanatory text follows the palette (`UI.colors.gray`, AA-tested) instead of a fixed grey; "App locked" is a heading. There is no PIN, only the system biometric/credential prompt.
  - *Import*: the whole review screen and the CSV mapping controls were hard-coded English; they are string resources now (the English text is unchanged, the confirm button uses a plural), and each review row is one toggle so a screen reader reads its text with its state (the checkbox had no name).
  - *Empty states that wait for the data*: Categories, Exchange Rates and the Pie chart had none (a blank screen); they now show `FernEmptyState`, and Budgets, Loans and Planned payments no longer show theirs while the data is still loading (it flashed on every open). Each uses a loaded signal the ViewModel sets after the first read.
  - *Motion*: the Reports "generating report" overlay fades in and out with `FernMotion`. The plan's earlier "22 tween calls in `temp/`" is out of date: the only `tween` calls left outside `FernMotion` itself are two in `HistoryMotion` (history entrance) that already use the motion system's durations and easings.
  - Category sort rows no longer clip at large font sizes (`heightIn`).
**Not done, and why:**
  - *Moving Reports, Budgets, Planned payments, Loans, the pie chart and Categories onto the ledger*, and with it deleting `ExchangeRatesLogic`, `ExchangeTrns`, the `Legacy*` value functions and `WalletAccountLogic`: each of those screens has filters, planned items or stored conversions the ledger does not model, so a move changes numbers and needs its own decision and tests; no call site of the old functions was removed.
  - *The remaining `isLegacy` screens* (14): they share ViewModels (Import and CSV share the onboarding one) or are large; one flip per change.
  - *CSV preset consolidation and removing `CSVImporter`*: the repository holds **no real export file of any supported app**, so nothing can be proven; the old importer stays, pinned by `ImportPresetsPinnedTest`.
  - *One merged add-transaction widget receiver*: would orphan placed widgets and cannot be verified without a device.
  - *Fake DAOs to a test-fixtures source set, cloud-sync leftovers* (Settings entry, `isSynced` writes): unchanged; the first touches six modules' test dependencies, the second is a visible Settings row and a Room column.
  - *Visual restyling of the secondary screens*: not done. Categories, Budgets, Exchange Rates keep their bottom back button, and Loans, Pie chart and Planned payments their custom bottom bars, on purpose (`DSN-02`, the app's identity; moving to `FernTopBar` changes the layout and goldens of at least eight screens and is a product decision). Settings, Reports and Onboarding keep `FernToolbar`. The fixed 30 sp balance sizes (Categories, Loans, Pie chart) and `Gray`/`White` fixed colours in the legacy pickers were not changed: the large-font golden test covers the Fern components only, and nothing here can be judged without a device. Still open from Parts A and B: tracking and line heights of Fern's text styles, the fixed accent colours and their detekt rule (35 files), `FernErrorState` and placeholder rows (no screen has a failing load to show), the Home currency position, a true minus sign, the currency-symbol setting, the Disclaimer screen's English strings (legal text, translated by the owner).
  - *Not covered by a test*: the new empty states and the loaded signals (they live in private composables and ViewModels; checked by reading and by the unchanged goldens, whose states have data). The Import strings are not translated (other languages fall back to English, as for the strings added in earlier parts).
  - *Device verification*: none was possible. Not run on a device: the flipped screens' state on rotation and process death, the widgets on a launcher, the saved-colour fallback on a real theme change.
- **Objective**: Every remaining screen on the design system and the ledger; delete what is no longer used.
- **Findings**: Section 7 rows for Categories, Budgets, Planned payments, Loans, Reports, Pie chart, Exchange rates, Settings, Onboarding, Disclaimer, Import, lock screen visuals, pickers; `ARCH-02` (steps 3 to 5); `ARCH-03` (remaining screens); section 15 removals; CSV preset consolidation; widget merge; `INT-02`.
- **Modules and files**: the remaining `feature/*` modules, `widget/*`, `temp/legacy-code`, `temp/old-design`.
- **Sequence**: One feature at a time: move to the ledger, restyle, flip to a per-entry ViewModel, add goldens, delete the legacy pieces it used. Then delete `ExchangeRatesLogic`, legacy value functions, `CSVImporter`, `FernModal`, the deprecated `Navigation` members and orphaned goldens. Fold what remains of `temp/old-design` into `shared/ui/core`.
- **Prerequisites**: PR-06 (done), Parts A and B.
- **Benefits**: The whole app looks and calculates one way; about 30,000 lines of legacy code shrink toward zero.
- **Risks**: Many small behaviour differences; import presets need real sample files per app before the old importer is removed.
- **Tests**: Per-feature goldens and ViewModel tests; import tests with one sample per preset; property test that Reports totals equal ledger totals.
- **Acceptance**: No `isLegacy = true`; no import from `temp/old-design` in `feature/*`; section 15 items gone or explicitly kept with a reason.
- **Capability**: B, medium to high effort; may be delivered as a series of small PRs under this heading.

#### PR-10.1: resolution of the review findings on PR #83
Greptile, HeyDeer and Vorflux left 21 discussions on the merged PR #83 (7 + 14, with two of them the same finding). Each was read against the code; 18 were confirmed and fixed, 1 was fixed in part, 2 were deferred with a reason. Regression tests were added or strengthened for every fix; mutation checks (the old code against the new test) were run for the Escape, the amount layout, the content-description check and the Reports figures.

| # | Reviewer | Finding | Verdict | Resolution |
|---|----------|---------|---------|------------|
| 1 | Greptile | Escape does nothing once an action button has the focus (`FernModal`) | Confirmed | `ModalActionsRow` handles Escape like the sheet (`dismissOnEscape`); `KeyboardInputTest` focuses the close button in keyboard mode and presses Escape (fails without the change) |
| 2 | Greptile | Search shows unpaid transactions as compact rows, losing due date and pay actions | Confirmed | `usesCompactRow(setting, transaction)`: compact only when `dateTime != null`; `CompactRowChoiceTest` |
| 3 | HeyDeer | Reports amount filter (and CSV export) used the sent amount for a transfer into the selection from outside it | Confirmed | `Transaction.amountForFilter` compares `toValue` in the receiving account's currency when only the receiver is selected, the sent amount otherwise; `ReportsVsLedgerRoomTest` on real rows |
| 4 | HeyDeer | Compact rows do not say income, expense or transfer to TalkBack (the amount has no sign) | Confirmed | the type icon carries the localized type; `CompactRowSemanticsTest` |
| 5 | HeyDeer | Compact row can clip the amount or the currency at narrow widths and large fonts | Confirmed | `RowAmount` measures: type shrinks to 70%, then the currency goes on its own line and the number wraps at its digit groups; a wide amount moves under the text even at normal size; `LargeFontLayoutTest` |
| 6 | HeyDeer | `LargeFontLayoutTest` checked only ellipsis and one line, so a clipped amount passed | Confirmed | the test now compares the laid-out line with the box (catches clipping) for the amount and the currency, with a 24-character crypto amount at 200%; it fails on the old code |
| 7, 18 | HeyDeer, Vorflux | Content-description check reads line by line, misses a value on the next line, a second literal after an exempt one, and XML; could pass by scanning nothing | Confirmed (same finding) | whole-file search, XML `android:contentDescription`, minimum file counts, and a test of the checker itself |
| 8 | Vorflux | System colours: `Outline` took `outlineVariant` (about 1.7:1 borders) | Confirmed | maps the `outline` role; test asserts the mapping and at least 3:1 on the background |
| 9 | Vorflux | System colours: `Card` and `Elevated` swapped against `FernMaterial3Theme` | Confirmed | `Card` is `surfaceContainerHighest`, `Elevated` is `surfaceContainerHigh`; test; the System colours golden changed (border and card tint) and was reviewed. Side effect: in dark mode a wallpaper's highest container is lighter, so the contrast check rejects it more often and Fern's card stays; that is the safe direction |
| 10 | Vorflux | Colour conflict resolution drops surfaces before text | **Deferred, not changed** | The loop keeps going until nothing fails, so the claim that the text override always survives is not right: when the text also fails on the base surface both are dropped. Which of two conflicting colours the user "meant" cannot be known; the alternative changes the result for saved settings without a clear gain. A characterization test now pins what is guaranteed: the palette reads and both saved colours stay stored |
| 11 | Vorflux | A saved System choice on a phone before Android 12 left no card selected | Confirmed | the System card stays visible and selected with the note "Android 12+"; every other card works; Paparazzi golden of that state |
| 12 | Vorflux | `testScheme` is a public mutable top-level | **Partly fixed** | `systemColorsSupported` now reads the platform only and nothing but `systemColorScheme` reads the test scheme; it stays public because the settings module's screenshot test (another module) sets it, and `internal` is not visible across modules; it is documented and reset by the test |
| 13 | Vorflux | `FernFieldError` marks the message as the error (announced twice), not the field | Confirmed | the message is a polite live region only; the name field (`FernNameTextField`) and the amount section carry `error`; `ModalAmountSection` now applies the `modifier` it accepted and ignored; `InlineValidationTest`. Not done: the account chooser row has no error semantics of its own (its message is still announced) |
| 14 | Vorflux | `AmountFormat` builds formatters on every call; suggests a per-locale `ThreadLocal` cache | **Deferred** | No measurement shows a cost: the legacy code did the same, the list rows format a few numbers per frame, and a cache adds locale-change and thread-safety rules. To be reconsidered only with a macrobenchmark that shows it (none could be run here) |
| 15 | Vorflux | Exchange Rates empty state flashes while loading and shows for a search with no match | Confirmed | `loaded` (first emission and base currency) and `hasAnyRates`; three states through `listEmpty`; `ListEmptyTest` |
| 16 | Vorflux | Categories empty state shows "no categories yet" for a search with no match | Confirmed | `hasCategories` and the same `listEmpty`; "No categories match" state |
| 17 | Vorflux | Disclaimer button label is English in code | Confirmed, extended | title, intro and button are string resources and a CI test keeps typed-in text out of those composables. The four legal clauses stay reviewed English (the code says not to translate them) until the owner supplies reviewed translations |
| 19 | Vorflux | `MotionSpecsTest` compared a spec with itself | Confirmed | asserts each stiffness step's value and the 0.85 damping, and `FernAnimationTest` asserts the legacy names |
| 20 | Vorflux | `ReportsEqualsLedgerTest` copied the Reports filter and formula | Confirmed | moved next to `:feature:reports` and calls the real `isInAccounts` and `net()`; its doc says what is real and what is not (rates from a map; the ViewModel itself is covered by the Room test) |
| 21 | Vorflux | `ReportsBalanceFormatTest` ran without Robolectric so fiat codes fell back silently | Confirmed | `AndroidJUnit4`, exact strings |

Verification: detekt, unit tests, Paparazzi (changed: the System colours golden; new: the pre-Android-12 preset row), `lintRelease` (no new errors; one baseline entry updated for the added `error` parameter), compose stability (0), benchmark compile, 91 CI script tests. **Not verified (no device):** TalkBack reading of the new type labels and errors, a hardware keyboard Escape on a real sheet, the System colours on a real wallpaper, and the amount layouts on real devices at 200% font.

### PR-11 Backup v3: complete, scheduled, optionally encrypted
- **Status**: **Done** (`FIN-09`, `NEW-01`, `SEC-08` (A), `REL-03`; the status lines of the four findings above say exactly what and what not). The format is **4** (3 was taken by PR-05). Focused commits: (1) archive and AES-GCM container with vectors, (2) `BackupDataUseCase` (images, preferences, encryption, rollback), (3) automatic backups, (4) screens, (5) instrumented tests, (6) documentation and this plan, (7) a follow-up that releases the ZIP writer's deflater. Verified: unit tests of all modules, Paparazzi, detekt, `lintRelease` and its gate, module graph, Compose stability (0 unstable), release build with a throwaway key and the APK policy (permissions unchanged, no `INTERNET`), instrumented tests compile. **Not verified (no device):** the instrumented tests, a real folder provider (Drive, Nextcloud, SD card), the Keystore on hardware, TalkBack on the new screens, the memory cap on a small-heap emulator. Specification and threat model: `docs/BACKUP_FORMAT.md`.
- **Objective**: Backups contain everything, happen without the user remembering, and can be protected with a password.
- **Findings**: `FIN-09`, `NEW-01`, `SEC-08` (A), `REL-03`.
- **Modules and files**: `shared/data/core/backup/*`, `shared/data/core/media`, new backup worker, `feature/settings`, `feature/import-data`, test resources (backup corpus, crypto vectors).
- **Sequence**: (1) Format v3 writer and reader (UTF-8, streaming, media folder, manual rates, preferences); v1 and v2 readers unchanged. (2) Encryption container with fixed test vectors. (3) Folder selection, schedule, retention, verification read-back, status in Settings. (4) Import UI for password prompt and new failure reasons.
- **Prerequisites**: PR-01, PR-02, PR-05 (rates metadata).
- **Benefits**: A lost phone no longer means lost data; backups restore everything and can be password protected.
- **Risks**: A backup bug is a data-loss bug. Keep the previous exporter selectable for one release ("export in previous format").
- **Tests**: Round-trip database comparison; rejection tests; byte-flip fuzzing; worker tests; large-file test on a small-heap emulator.
- **Acceptance**: Criteria of the listed findings.
- **Capability**: A, high effort.

### PR-11.1 Review fixes for PR-11
Greptile, HeyDeer and Vorflux left 21 comments on PR #85; they came down to 17 distinct findings (a second review of the fixes added 7 more, below), plus an independent audit and two CI failures. Every one is fixed or has a reason below. Tests are in `AutoBackupSafetyTest`, `BackupLimitsTest`, `BackupResilienceTest`, `BackupPasswordOwnershipTest`, `BackupV4UseCaseTest` and `BackupArchiveV4Test`.

| # | Finding | Result | Resolution |
|--:|---------|--------|------------|
| 1 | Password wiped before the export or the consent used it (dialogs, file picker) | Confirmed | Copy at every hand-over; owner wipes; picker cancel and `onCleared` wipe; `ATOMIC` launches |
| 2 | Settings race: a run in flight publishes plain after encryption is turned on | Confirmed | Store revision, `transaction`, publish only if unchanged, `Superseded` |
| 3 | Lock held while a provider without rename copies | Confirmed | Lock only around building and the publish step; no copy fallback; marker protocol instead |
| 4 | Provider without rename: an incomplete file can displace valid backups | Confirmed | `.incomplete` marker created first, deleted last; unfinished files never listed, counted or kept; removed next run |
| 5 | Manual export out of memory crashes the app | Confirmed | Caught; `backup_export_too_large`; the empty document is deleted |
| 6 | Partial pre-restore copy left behind on a non-I/O failure | Confirmed | `save` cleans up on any `Throwable` |
| 7 | KDoc says switching off releases the grant | Documentation wrong | The behaviour is deliberate (re-enabling needs no new choice); KDoc and spec corrected |
| 8 | `keepAccess` result ignored | Confirmed | Returns a Boolean; a refused folder saves nothing and shows an error |
| 9 | Legacy backups over 128 MiB refused | Confirmed | 256 MiB kept for UTF-16 files; 128 MiB for format 4 |
| 10 | Writer can exceed reader limits (unrestorable "success") | Confirmed | Writer limits equal the reader's; `TOO_LARGE`; omitted images counted |
| 11 | "Previous format" with a password is misdescribed | Confirmed | Note in the dialog; spec says only a newer Fern opens it |
| 12 | Undo loses its copy when preferences fail | Confirmed | Order changed; DataStore rolled back; copy kept on any failure |
| 13 | Exported image count overstated | Confirmed | Counts are those of the file; omitted count shown |
| 14 | 512-image limit never enforced by the reader | Confirmed | Enforced (`NOT_A_BACKUP`) |
| 15 | Configuration errors not shown | Confirmed | Error dialog in the ViewModel |
| 16 | Restore leaves new image files after out of memory or cancellation | Confirmed | `finally` removes them unless committed |
| 17 | Password length differs between UI and crypto | Confirmed | One bound (8 to 1,024) in all three layers |

Second review round on the fixes (HeyDeer, 7 findings), all confirmed and fixed:

| # | Finding | Resolution |
|--:|---------|------------|
| 18 | A marker is deleted although its file couldn't be (cleanup and next run), so the truncated file takes a retention slot | The marker is deleted only after its file; kept otherwise (`AutoBackupSafetyTest`) |
| 19 | The provider may rename the marker, so recovery can't pair it with its file (and the SAF folder took the requested name when the new document wasn't in a cached listing yet) | The marker's actual name is checked before the file is created; a mismatch fails the run (`AutoBackupSafetyTest`); the SAF `create` reads the name from the document itself, not a listing (no test: needs a real provider) |
| 20 | Previous-format size check left out the 2 bytes of the UTF-16 byte-order mark | Counted (`BackupLimitsTest`) |
| 21 | Format 4's 128 MiB applied to the JSON only, not to all non-image entries | One cumulative budget, whatever the order of entries (`BackupLimitsTest`) |
| 22 | A manual export cancelled mid-write leaves an empty or partial document | Deleted on cancellation unless the export had finished; no test (system file picker) |
| 23 | Two quick settings changes could be applied in reverse order | Mutex taken on the calling thread before dispatching to IO; no test (needs a view model harness) |
| 24 | Any other failure of a change said "password not saved" | New `NOT_CHANGED` error and message |
| 25 | When the provider made a file and the cleanup can't be confirmed, the marker was still deleted | `BackupFolderCleanupException`: the marker stays until the file can be removed (`AutoBackupSafetyTest`) |
| 26 | A stale SAF listing made recovery delete a marker whose file only wasn't listed yet | A journal of document ids written to disk before each step; a marker goes only after its file is confirmed gone by id, never because a listing lacks the file (`AutoBackupRecoveryTest`) |
| 27 | Unfinished files tracked by name only: a provider-renamed file, a name collision, a failed lookup, an interrupted creation or a failed deletion could let an incomplete file count toward retention or a valid one be deleted | Ids from `BackupFolder.create(onCreated)` are journaled at once; retention excludes journaled files; a published `.part` is recognised and not deleted; failed lookups and deletes keep the entry (`AutoBackupRecoveryTest`) |
| 28 | A plain backup in flight when encryption is turned on had already exposed plaintext (a `.part` in a synced folder) and was deleted afterwards | `PlainWriteGate`: encryption is acknowledged only after any plain write has ended, and no plain write starts meanwhile; a timeout changes nothing and says so (`BACKUP_RUNNING`) (`AutoBackupRecoveryTest`) |
| 29 | Recovery could delete a valid backup by name when ownership of a file wasn't established (a name clash, a stale listing, a kill inside the provider's `create`) | Only journaled document ids are deleted; an ambiguous file and its marker are kept, and kept out of retention, also under the provider's " (1)" name (`AutoBackupRecoveryTest`) |
| 30 | The encryption setting and the wrapped password were two `apply()` writes, so a kill could lose the acknowledged setting (plain files again) or save one without the other | One `commit()` for both and the revision (`saveConfigWithCredential`); failures change nothing; a saved password with encryption off fails the run instead of writing plain (`SharedPrefsAutoBackupStoreTest`, `AutoBackupSafetyTest`) |

Audit items with no separate row above: low-memory handling and fewer full-buffer copies (`BackupBuffer`, `encryptTo`, in-memory verification), and an encrypted container limit equal to the reader's.

**CI.** Gitleaks (full history) reported 5 findings in commit `4488447194db`. Each is a public test vector (a NIST GCM key, three published PBKDF2-HMAC-SHA256 outputs, and one derived from the committed test password by `generate_vectors.py`). They are exempted **by exact fingerprint** in `.gitleaksignore`, with the evidence in `docs/SECURITY.md`; no path or regex allowlist, no history rewrite, scanning is not weakened (removing the five lines gives exactly those five detections). The instrumented test `BackupV4AndroidTest` used a two character temporary file prefix, which `File.createTempFile` rejects; the prefix is now `backup-v4-`, the DataStore test file uses the required `.preferences_pb` extension, and the 100,000 transaction test is seeded in chunks.

**Not verified (no device):** the four previously failing instrumented tests and the rest of `BackupV4AndroidTest` can only run in the emulator job; a real folder provider; the Keystore on hardware.

### PR-12 Insights and tools
- **Objective**: The new features users would notice most.
- **Findings**: `NEW-03`, `NEW-04`, `NEW-06` with `INT-08`, `NEW-08` (period and history), `MOT-06`.
- **Modules and files**: `feature/reports`, `feature/balance` (replaced), `feature/search`, `feature/budgets`, `feature/home`, `shared/domain/ledger`, `shared/ui/core` (chart and filter components).
- **Sequence**: (1) Filter model and SQL builder shared by Search and Reports. (2) Trend queries and the net-worth view. (3) Selection mode and bulk actions. (4) Budget period, history and calculator. One feature per commit so each can be reverted alone.
- **Prerequisites**: PR-06 (done) and PR-10 (the filter, chart and row components; was PR-06, PR-11 and PR-12).
- **Benefits**: Users can see trends, find any transaction, fix many at once and budget by period.
- **Risks**: Scope growth. Each feature has its own acceptance list; anything not finished is cut, not half-shipped.
- **Tests**: Calculator tests; ViewModel tests; goldens; benchmark for trend queries.
- **Acceptance**: Per-feature criteria in section 14.
- **Capability**: B, high effort.
- **Status**: **Implemented** (branch `pr-12-insights-and-tools`; four commits, one per part, so each can be reverted alone). Part A: shared filter and SQL builder, chips, recent and saved filters (`NEW-04`). Part B: trends, charts, Reports card (`NEW-03`, `MOT-06`). Part C: selection and bulk edit (`NEW-06`, `INT-08`). Part D: budget periods, history, calculator (`NEW-08`). Database version 134 (additive). Verification and limits are in the PR description and in `docs/PERFORMANCE.md` (PR-12). Not done: Home's list selection, rollover, a stored running balance, a device run of anything.

### PR-13 Localization, accessibility, FOSS flavor, release readiness
- **Status**: **Implemented, localization deferred** (branch `pr-13-release-readiness`; focused commits). Scope as decided by the owner: no new translations, no right-to-left work, no coverage thresholds; existing translations preserved. Done: `play` and `foss` flavors with one ID, signed here by one key (F-Droid signs with its own), and no `INTERNET` (`SUP-02`, with the review code deleted rather than moved); **a release-blocking defect found and fixed**: the resource shrinker removed 523 of 543 saved-icon drawables, now kept and checked by CI; the legacy CSV importer no longer invents a date and keeps its failed rows; small status text meets AA on light themes; assets and dependencies trimmed and measured (`PERF-08`); the smoke test extended (`TST-07`); the security, privacy, financial, backup, migration, concurrency and reliability audits, and the PR-10 and PR-12 review, in `docs/RELEASE_READINESS.md`; store, F-Droid (draft recipe), release, CI and privacy documents. Not done: `DSN-09`, the automated accessibility checks (`TST-05`), runtime benchmarks, every device test, the F-Droid submission and the Iconsax licence decision. The 23.3 checklist is answered in `docs/RELEASE_READINESS.md` section 9.
- **Objective**: Ship.
- **Findings**: `DSN-09`, `TST-05`, `TST-07`, `SUP-02`, `SEC-09` if not done, `ICO-02`, `ICO-06`, `PERF-08`, documentation updates.
- **Modules and files**: resources, `app/build.gradle.kts` (flavors), workflows, `docs/*`, `PRIVACY.md`, `fastlane/metadata`, `fdroid/`.
- **Sequence**: (1) Locale decision and translation import; RTL pass or removal of Arabic. (2) Accessibility checks and fixes. (3) `play` and `foss` flavors; update APK policy per flavor. (4) Smoke-test extensions. (5) Asset clean-up and size report. (6) Final benchmark run, changelog, privacy document review, release candidate.
- **Prerequisites**: everything above that is going into the release.
- **Benefits**: A release that non-English, TalkBack and F-Droid users can use.
- **Risks**: Flavor split touching CI and signing.
- **Tests**: Whole suite on both flavors; manual TalkBack script; release checklist.
- **Acceptance**: Section 23.3.
- **Capability**: C to B, medium effort, with human review for translations and legal text.

---

## 22. Dependencies between implementation phases

```
PR-01 ──┬─> PR-02 ──┬─> PR-07 ───────────────┐
        │           └─> PR-11                │
        ├─> PR-05 ──┬─> PR-06 ──┬─> PR-10 ──> PR-12 ──> PR-13
        │           └─> PR-11   │      ▲
PR-03 ──┴──────────> PR-07      │      │
PR-04 ──> PR-05 (numbers)       │      │
PR-04 ──> PR-08 ──> PR-09 ──────┴──────┘
```

Reading the graph (PR-10 to PR-13 are the 2026-12-12 consolidation of the old PR-10 to PR-15):

- PR-01, PR-03 and PR-04 have no prerequisites and can start in parallel.
- PR-02 follows PR-01 because both touch transaction writes.
- PR-05 follows PR-01 (the dangling-transfer handling must exist before schema work) and uses PR-04's benchmarks.
- PR-06 needs PR-01's arithmetic and PR-05's indexes and rate metadata.
- PR-07 needs atomic writes (PR-02) and the notification permission (PR-03).
- PR-08 should land when no large UI PR is open, and before any design work, so goldens are recorded once.
- PR-09 follows PR-08. PR-10 (UI/UX refinement, the old PR-10 to PR-12) needs PR-06, PR-08 and PR-09.
- PR-11 (encrypted local backups, the old PR-13) needs PR-01, PR-02 and PR-05 and is otherwise independent of the design track.
- PR-12 (offline financial insights, the old PR-14) needs the ledger and the new components of PR-10. PR-13 (accessibility, localization, performance and release, the old PR-15) is last.

Hard ordering rules:

1. No visual redesign of a screen before its numbers come from the ledger, or the screen is tested twice.
2. No foreign keys on `accountId` or `toAccountId`: users may postpone the dangling-transfer question, so such rows can exist in any release.
3. No deletion of a legacy path before its replacement has run in a beta with the comparison logging.
4. One database migration per release, however many PRs contribute to it.
5. The Compose upgrade and the target SDK change are never combined with feature work.

Suggested release cut points: after PR-01 (patch release), after PR-02 and PR-03 (trust release), after PR-04 to PR-07 (performance and correctness release), after PR-08 and PR-09 (platform release, the first that could go to Google Play; the `play` flavor from PR-13 can be pulled forward to here if the owner wants the first Play release at this point), after PR-10 to PR-10 (the redesign), after PR-11 to PR-13 (features).

---

## 23. Acceptance criteria and verification strategy

### 23.1 Per change

Every PR is accepted only if:

1. The acceptance criteria of each finding it lists are met and each has a test or a recorded manual check.
2. `./gradlew testDebugUnitTest verifyPaparazziDebug detekt lintRelease` and the emulator job pass.
3. Golden changes are reviewed image by image; unexplained pixel changes block the merge.
4. The PR description lists: what was verified on which device and API level, what could not be verified, and how to roll back.
5. No new permission, exported component, network host or dependency appears without an entry in the APK policy, `PRIVACY.md` or section 18 respectively.
6. For money-affecting PRs: the property tests in `TST-01` pass, and the old-versus-new comparison (where one exists) reports zero differences on the backup corpus.

### 23.2 Verification methods by kind of claim

| Claim | Method |
|---|---|
| Arithmetic is right | Property tests against exact rational arithmetic; fixed examples from `FIN-01` |
| Balances agree across screens | Cross-screen invariant tests on generated ledgers and real backups |
| Writes are atomic | Failure injection after the first write; database unchanged |
| Backups restore | Export, wipe, import, compare database dumps; corpus of old formats |
| Migration is safe | Full-chain migration tests with seeded data; row counts and sums |
| Lock holds | `LockPolicy` unit tests; manual checklist with process kill and credential removal |
| Notifications appear | Instrumented worker test with granted and denied permission |
| It is faster | Macrobenchmark and microbenchmark, same device and data set, before and after, medians of at least 10 iterations |
| It looks right | Goldens (light, dark, AMOLED, large font, wide); human review |
| It moves right | Frame-sequence tests for transitions; device review at 0.5x animation scale; reduced-motion run |
| It is accessible | Automated checks on core screens; TalkBack script |
| Nothing leaks | APK policy check; host allowlist test; offline-mode test; directory listing after wipe |

### 23.3 Release checklist (for the final release of this plan)

- All P0 and P1 findings closed, or explicitly deferred with a written reason.
- Benchmarks meet the budgets in 11.1 on the low-end reference device, or the budget was revised with a stated reason.
- Upgrade test: install the last public release, load the reference data set, upgrade, verify balances, planned payments and card statements are unchanged except for documented corrections.
- Backup from the previous release imports into the new one; a backup from the new one is refused cleanly by the previous one.
- Smoke test passes on API 28, 31, 34 and 36, phone and tablet profiles.
- Lock, notification and privacy checklists done on a physical device.
- `PRIVACY.md`, `docs/SECURITY.md` (finding table updated), `CHANGELOG.md` and store metadata updated.
- Translation coverage meets the threshold for every shipped locale.
- SBOM scan clean; release signed and attested by the existing workflow.

---

## 24. Risks, compatibility concerns and rollback considerations

### 24.1 Main risks

| Risk | Where | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| A fix changes numbers users have seen for years | PR-01, PR-06 | Certain for affected users | Confusion, loss of trust | Release notes; one-time in-app explanation naming the affected accounts; comparison logging in beta |
| The user picks the wrong answer for a deleted account's transfers, or does not understand the question | PR-01 | Low to medium | Wrong history or balances for a few rows | No preselected answer; each answer states its effect on every other account's balance before anything is deleted; operation-specific Undo for the one-time prompt; wording tested at large font sizes |
| Users postpone the one-time prompt and keep inconsistent balances | PR-01 | Medium for affected users | Screens keep disagreeing | Settings notice until answered; read paths treat dangling transfers the same way everywhere (`FIN-06`) |
| Migration fails or is slow on a large database | PR-05 | Low | App cannot start | Additive SQL only; `IF NOT EXISTS`; full-chain test; progress UI; no destructive fallback |
| Ledger disagrees with legacy in a case tests missed | PR-06 | Medium | Wrong totals | Shadow comparison in debug and beta builds before the old path is removed; old path removed only in PR-10 |
| Compose upgrade causes scattered UI regressions | PR-08 | High, shallow | Visual glitches | Isolated PR; golden review; beta |
| Target SDK 36 exposes inset or orientation problems | PR-09 | Medium | Broken layouts on some devices | Emulator matrix; width caps; staged rollout on Play |
| Sheet migration changes the feel of the fastest flow | PR-10 | Medium | Slower entry | Port three modals first and compare on device; keep the custom engine if Material sheets are worse |
| Lock changes lock someone out | PR-03 | Low | Cannot open the app | Fail closed with clear guidance; data is untouched; backups remain exportable after unlocking |
| Scheduled backups fill storage or leak through a synced folder | PR-11 | Low | Storage, privacy | Retention; clear wording; encryption recommended for synced folders. Mitigated in PR-11: retention after a verified write, optional password, a hint while files are plain; residual: plain files in a synced folder if the user leaves it off |
| Scope creep in design and feature PRs | PR-10, PR-12 | High | Delay | Per-screen and per-feature acceptance lists; cut rather than half-ship |

### 24.2 Compatibility

- **Android versions**: `minSdk` stays 28. Every platform API used above has a fallback noted where it needs one (`setRecentsScreenshotEnabled` at 33, dynamic colour at 31, notification permission at 33, haptic constants already handled in `FernHaptics`).
- **Database**: version 133 is additive. Downgrade is not supported by Room without a destructive fallback, and the app does not enable one; installing an older APK over a newer database will fail to open. State this in release notes, and rely on backups for going back.
- **Backups**: v3 files are refused by older versions with the "newer version" message. Old files keep importing. The "export in previous format" option covers one release of overlap.
- **Preferences**: persisted enum names (`ColorToken`, `AppearancePreset`, `Theme`, feature keys) must not be renamed.
- **Icons**: stored icon names must keep resolving (`ICO-01`, `ICO-02`).
- **Ivy Wallet users**: importing Ivy backups must keep working; the corpus in `TST-02` includes one.
- **Distribution**: GitHub releases today. Google Play is a planned future channel: not before PR-09, with the `play` flavor (`SUP-02`), and at whatever target level Play requires at that time (`PLAT-02`). F-Droid only after the `foss` flavor in PR-13.
- **Open compatibility questions** (to resolve at the start of the PR named): Paparazzi against Compose 1.13 (PR-08); Baseline Profile and benchmark plugins against AGP 9.5 (PR-04); status of `PredictiveBackHandler` in the chosen `activity-compose` (PR-08); Iconsax licence (PR-10); whether Dependabot can now maintain Gradle verification metadata (`SUP-01`).

### 24.3 Rollback

| Change | Rollback |
|---|---|
| Arithmetic fix (PR-01) | Revert the commit; no data was changed by it |
| Account deletion with the transfer question (PR-01) | Code revert is safe: both answers leave ordinary rows. A deletion itself is not reversible, as today |
| One-time prompt for dangling transfers (PR-01) | "Undo" on the result restores exactly the changed rows while it is shown; rewritten rows are ordinary income and expense rows |
| Atomic-write refactors (PR-02) | Revert; data model unchanged |
| Lock and privacy (PR-03) | Revert; preferences are compatible in both directions |
| Indexes and `updatedAt` (PR-05) | Code revert is safe only with a build that still declares schema 133. Ship a follow-up fix instead of going back to 132 |
| Ledger (PR-06) | A debug or hidden setting switches surfaces back to the legacy path until PR-10 removes it |
| Recurrence top-up (PR-07) | Generated future rows are ordinary planned rows; reverting the code leaves them harmlessly in place. Skipped ones stay as hidden (`isDeleted`) rows, which older versions ignore |
| Compose and SDK upgrades (PR-08, PR-09) | Revert the PR; goldens revert with it |
| Design PRs (PR-10) | Revert per screen; this is why legacy components stay until the end of PR-10 |
| Backup format 4 (PR-11) | "Use the previous format" (writes 2 or 3) remains for one release; importers for all versions stay; a version that only knows 3 refuses a 4 cleanly |

### 24.4 Owner decisions

Decided on 2026-12-05:

1. **Is Google Play a release channel?** Yes, in future. `PLAT-02` is P1 and a gate for the first Play release, not P0. PR-08 and PR-09 keep their place in phase 4. The Play route stays open in the meantime: the publish workflow, the `play` flavor and a target-level check at submission time (`PLAT-02`, `SUP-02`, section 24.2).
2. **Deleted-account transfers**: ask the user when the account is being deleted. The dialog offers "keep them in the other accounts" or "delete them too", with the effect on each other account's balance, and no preselected answer (`FIN-02`, `INT-02`, PR-01).

Assumptions made while applying decision 2, to confirm or correct before PR-01 starts (PR-01 implemented all three as written):

- The same question is asked once for transfers left dangling by earlier deletions, and during import of a backup that contains such transfers. There is no automatic repair.
- The question is asked every time and the answer is not remembered as a setting.
- Card deletion keeps its current rule (bill payments stay in the paying account) and does not ask.

Decided on 2026-12-09:

3. **Fern Wallet is permanently and completely offline.** No offline-mode toggle, no optional networking, no automatic synchronisation and no feature that needs the internet. It supersedes `NEW-07`, `SEC-06` and `PERF-10`, revises `FIN-08` (manual, dated rates only) and replaces the Releases and Contributors screens with bundled content (PR-05). Links may open the user's browser on a tap; Fern never fetches their content. Later items, reviewed for conflicts and not implemented:
   - `NEW-01` scheduled backups: compatible. Fern writes to a folder the user picks; any syncing is done by another app.
   - `NEW-03` trends and `NEW-18` historical rates: past rates can only come from the user (or from explicit transfer amounts); "a source for past rates" means manual entry.
   - `FIN-03` missing rates: unchanged plan; the notice links to Exchange rates, where the user adds the rate.
   - `SUP-02` Play flavor: the in-app review dialog is shown by the Google Play app, not by Fern; if it stays, it must not add `INTERNET` to Fern's manifest (the policy check enforces it).
   - Section 19 already rejects cloud sync, bank connections and AI services.

Decided on 2026-12-25:

9. **`INTERNET` for the one-time logo import: allowed**, and for nothing else. `PRIVACY.md` is the wording of record. It narrows decision 3, so `SEC-06` and `NEW-07` are superseded by decision 3, then narrowed by decision 9. The permission policy is `.github/apk-policy.json`.

Still needed before the phases that depend on them:

4. **Design direction**: accept "Calm ledger" (section 6), in particular the move away from full-colour account cards (`DSN-05`) and the denser transaction rows (`DSN-03`), or ask for a "comfortable" option to remain.
5. **Locales to support** (`DSN-09`).
6. **Device-to-device transfer**: exclude app data or allow it (`SEC-07`).
7. **Scheduled encrypted backups**: store the password under a Keystore key, or keep encrypted backups manual (`NEW-01`). **Decided for the Keystore, with explicit consent, in PR-11** (never a silent fall back to plain text; the trade-off is written in the consent dialog and `docs/BACKUP_FORMAT.md`).
8. **Savings goal**: rename the buffer, or commit to real goals later (section 13).

---

## 25. Research references and investigation limitations

### 25.1 What was examined

Read in full or nearly so: `app/*` (all 11 Kotlin files, manifest, build file, ProGuard rules, baseline profile); `shared/ui/navigation/*`; `shared/ui/core` theme, appearance, motion, scroll and base ViewModel files; `shared/data/core` database class, schema 132, type converters, `TransactionDao`, write DAOs for transactions and accounts, `TransactionRepository`, `TransactionMapper`, `RepositoryMemo`, `DataObserver`, backup package, media store, network modules; `shared/domain` balance, stats and exchange use cases, CSV export, credit-card calculator; in `temp/legacy-code`: exchange, fold and value functions, account and wallet actions, date dividers, exchange-rate logic, planned-payment generator and logic, wallet account logic, logout, context singleton, notification workers; `temp/old-design` theme and design files; `HomeViewModel`, `MainViewModel`, `SearchViewModel`, parts of `EditTransactionViewModel`, `EditPlannedViewModel`, `TransactionsViewModel`, `SettingsViewModel`, `LoanDetailsViewModel`, balance widget; version catalogue, root and convention build files; the main workflows by structure; all existing plan and audit documents.

Sampled by search rather than read in full: most composable screen files, the legacy modal and component library, onboarding, loans, budgets, reports, pie chart, categories, the CSV importers, credit-card ViewModels and screens, CI scripts, the remaining workflows.

Viewed as images: 36 of the 80 Paparazzi goldens (Home, hub, add menu, period picker, Accounts, account screen, Reports, Search, Balance, credit-card screens, Appearance, Categories, Loans, Exchange rates, Help, Disclaimer, icon picker, Support, Contributors), light and some dark variants. Five of the 36 turned out to be among the 10 orphaned goldens described in section 15 (older Accounts, Balance, Categories and Loans images), so those show how the screens looked when the image was last recorded, not necessarily today.

### 25.2 Limitations

- **Nothing was built or run.** The machine had no Android SDK; the project was not compiled, no test suite was executed, and no APK was inspected. Statements about the merged manifest, APK contents and sizes are inferences from sources.
- **No device or emulator.** Animation feel, gesture conflicts, haptics, frame timing, startup time, TalkBack behaviour, lock-screen and recents behaviour, and notification delivery were not observed. Every performance statement is a mechanism, not a measurement.
- **One behaviour was reproduced outside the app**: the `BigDecimal` scale arithmetic in `FIN-01`, on a standalone JDK 17 using the same `BigDecimal(Double.toString(x))` and `divide(y, HALF_EVEN)` operations. It was not reproduced through the app's UI.
- **`FIN-02` is a code trace**, not an executed scenario. The three code paths are cited; a failing test should be the first commit of PR-01.
- **Screens without goldens** (Edit transaction, Settings, Budgets, Planned payments, Onboarding, Import, lock screen) were assessed from code only. Their verdicts in section 7 are less certain than those marked G.
- **Visual judgement** is based on static images at one size (461 x 1000 px), one font scale and sample data.
- **Other finance apps** were not installed. Statements about them are limited to what their public pages and repositories say.
- **External facts** (library versions, platform policies, licences) come from the sources below as retrieved on 5 December 2026 and should be re-checked when acted on. Licence statements are a reading of the published licence names, not legal advice; trademark use of bank and network marks needs the owner's own review, as `LOGO_LICENSES.md` already says.
- **Line numbers** refer to commit `954c1f0e` and will drift.
- **Not reviewed in depth**: the Python CI scripts' logic, Fastlane configuration, the card catalogue data, individual translations, and the full contents of `lint-baseline.xml`.

These limitations describe the original audit. PR-01 was built and its JVM, Paparazzi, detekt, lint and compose-stability checks were run; see its status note in section 21.

### 25.3 References

Android platform and policy
- Target API level requirements for Google Play: https://support.google.com/googleplay/android-developer/answer/11926878 and https://developer.android.com/google/play/requirements/target-sdk
- Behaviour changes for apps targeting Android 16: https://developer.android.com/about/versions/16/behavior-changes-16
- App orientation, aspect ratio and resizability: https://developer.android.com/develop/adaptive-apps/guides/app-orientation-aspect-ratio-resizability
- Edge-to-edge: https://developer.android.com/develop/ui/views/layout/edge-to-edge
- Window size classes: https://developer.android.com/develop/adaptive-apps/guides/use-window-size-classes
- Adaptive navigation: https://developer.android.com/develop/adaptive-apps/guides/build-adaptive-navigation
- Notification runtime permission: https://developer.android.com/develop/ui/compose/notifications/notification-permission
- Notification lock-screen visibility: https://developer.android.com/develop/ui/views/notifications/build-notification
- Auto Backup and data extraction rules: https://developer.android.com/identity/data/autobackup and https://developer.android.com/about/versions/12/behavior-changes-12
- Secure sensitive activities (`FLAG_SECURE`): https://developer.android.com/security/fraud-prevention/activities
- Android Keystore: https://developer.android.com/privacy-and-security/keystore
- App Startup: https://developer.android.com/topic/libraries/app-startup

AndroidX and Compose
- Compose Animation releases (1.13.1 stable; shared and deferred transitions): https://developer.android.com/jetpack/androidx/releases/compose-animation
- Compose Material 3 releases (1.5.0 stable): https://developer.android.com/jetpack/androidx/releases/compose-material3
- Compose December 2025 release notes (1.10, shared elements): https://developer.android.com/blog/posts/whats-new-in-the-jetpack-compose-december-release
- `MotionScheme`: https://developer.android.com/reference/kotlin/androidx/compose/material3/MotionScheme
- Predictive back animations: https://developer.android.com/guide/navigation/custom-back/support-animations
- `PredictiveBackHandler`: https://developer.android.com/reference/kotlin/androidx/activity/compose/PredictiveBackHandler.composable
- Navigation Event back handling: https://developer.android.com/guide/navigation/navigation-event/handle-back
- Navigation 3 releases: https://developer.android.com/jetpack/androidx/releases/navigation3
- `SaveableStateHolder`: https://developer.android.com/reference/kotlin/androidx/compose/runtime/saveable/SaveableStateHolder
- Lifecycle-aware flow collection: https://developer.android.com/topic/libraries/architecture/coroutines
- Strong skipping and stability: https://developer.android.com/develop/ui/compose/performance/stability/strongskipping and https://developer.android.com/develop/ui/compose/performance/stability
- ProfileInstaller: https://developer.android.com/jetpack/androidx/releases/profileinstaller and https://developer.android.com/reference/androidx/profileinstaller/ProfileInstallerInitializer
- Baseline Profiles: https://developer.android.com/topic/performance/baselineprofiles/create-baselineprofile and https://developer.android.com/topic/performance/baselineprofiles/configure-baselineprofiles
- JankStats: https://developer.android.com/topic/performance/jankstats
- Biometric releases (1.4.0): https://developer.android.com/jetpack/androidx/releases/biometric
- Room: indexes https://developer.android.com/training/data-storage/room/defining-data ; releases https://developer.android.com/jetpack/androidx/releases/room ; Room 3 migration https://developer.android.com/training/data-storage/room/migration-2-to-3

Kotlin
- `BigDecimal.div` (result scale equals the dividend's scale): https://kotlinlang.org/api/core/kotlin-stdlib/kotlin/div.html

Security standards
- OWASP MASVS: https://mas.owasp.org/MASVS/
- OWASP Password Storage Cheat Sheet (PBKDF2 and Argon2id parameters): https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html
- SQLCipher for Android and its performance notes: https://github.com/sqlcipher/sqlcipher-android and https://www.zetetic.net/sqlcipher/performance/

Design
- Compose Material 3 1.5.0 announcement: https://m3.material.io/blog/compose-material-3-is-stable
- Motion physics in Material 3 Expressive: https://m3.material.io/blog/m3-expressive-motion-theming
- Expressive design research: https://design.google/library/expressive-material-design-google-research
- Material 3 for Compose: https://m3.material.io/develop/android/jetpack-compose

Libraries and assets
- Vico: https://github.com/patrykandpatrick/vico/releases
- Haze (allowed for glass on navigation and controls, section 6.4): https://github.com/chrisbanes/haze and https://chrisbanes.github.io/haze/latest/blur/platforms/
- Lucide licence: https://lucide.dev/license
- Simple Icons licence: https://github.com/simple-icons/simple-icons/blob/develop/LICENSE.md
- Cashew: https://github.com/jameskokoska/Cashew
- Actual Budget: https://github.com/actualbudget/actual

Repository documents consulted
- `CHANGELOG.md`, `PLAN.md`, `README.md`, `PRIVACY.md`, `SECURITY.md`, `LOGO_LICENSES.md`
- `docs/SECURITY.md`, `docs/UI_UX_AUDIT.md`, `docs/CI_CD.md`, `docs/Credit-Cards.md`, `docs/STORE_DISTRIBUTION.md`, `docs/Package-Identity.md`, `docs/guidelines/*`
