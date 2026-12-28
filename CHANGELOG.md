# Changelog

Release notes for published builds are generated on the
[Releases page](https://github.com/SimplyFahimOfficial/Fern-wallet/releases). This file summarizes notable changes.

## Unreleased

### Before you update (release notes)
- **A restore merges.** It adds to your wallet; items with the same ID and the settings in the backup replace yours. A
  copy is saved first when the wallet has data, so you can undo.
- **Loan totals can change.** A record in a currency with no exchange rate is now left out and named, instead of being
  counted one for one.
- **Downgrading is not supported.** Once this version has opened your data, an older build can't.
- **The internet is used for one thing:** importing a logo from a website, when you tap Fetch. Nothing from your wallet
  is sent; the website you name, and any host you allow, see your IP address and a request from "FernWallet".
- **A new look:** a floating bar, glass lens controls, redesigned sheets, dialogs, cards and charts, and one place for
  messages. Details below.

### Release gate: accessibility, hygiene and clearer wording
- **The compact "add transaction" widget's buttons are now spoken by TalkBack**, and so are the switches on the
  experimental features screen, which had no name.
- **TalkBack names the area around a dialog "Close"** instead of landing on a silent button.
- **Messages that were system toasts** (a logo that failed to import, the support QR, a link with no app to open it) now
  show in the same place as every other message.
- **"Hide balance" and "Hide income" say what they cover** and what stays visible.
- **The application ID is now `dev.fern.wallet`.** Android treats it as a new app: a source or CI build installed
  earlier stays next to it and keeps its own data. Back up there and import the file into the new one.
- **Test builds installed before this one** (from CI) lose their home-screen widgets, the Quick Settings tile and a
  chosen app icon once; add them again. No released version is affected, because there is none.
- Developers: the emulator job runs Android's accessibility checks over the main controls and screens; the app's lint
  baseline was regenerated; unused strings, colours and five unused files are gone.

### Search, background work and backups: less work, same results
- **Search lists about 500 matches (up to 1,000 when one day is crowded) and says how many more there are.** A
  one-letter search in a large wallet used to build every match and read every tag in the wallet on each keystroke. Now the list is cut after the text rule and
  only those rows are built ("1,204 more transactions match. Narrow the search to see them."). The list does not end
  half-way through a day (unless one day holds more than 500 matches), so a date's totals are whole. Reports still use every row, because its totals need them.
- **The balance widget is only updated when one is on your home screen**, and a burst of changes (an import, a bulk
  edit) is one update shortly after the last. Before, every change started a background job whether or not you had a
  widget.
- **Planned payment reminders write their list of sent reminders only when it changed.** A change while they are off
  still takes back anything left on screen.
- **The import step says what a restore does:** it adds to what is already in Fern, replaces items that have the same
  ID and your settings, and, if the wallet has data, saves a copy first so you can undo it.
- Developers: committed backup files of formats 2, 3, 4 and a password protected 4 (`generate_fixtures.py`) are opened
  by `BackupFixtureCompatibilityTest`, so a change cannot quietly stop old backups from opening.

### Loans, category totals and CSV import: no silent wrong numbers (money-path completion)
- **A loan record in another currency is never counted at its face value.** Saving a payment or an increase in a
  currency that has no exchange rate to the loan's currency is now refused ("No exchange rate between EUR and USD.
  Add the rate in Exchange rates, then save again. Nothing was changed."). Before, it was saved without a conversion
  and then added 1:1. The same message appears when editing a loan's account would need a missing rate, or when a
  loan-linked transaction is edited. Records that were already saved without a conversion are left out of the loan
  figures and named in a notice; add the rate, then open each record and save it again. Insights leaves out a loan
  that has such a record and names the currency.
- **Changing a loan's account to another currency now converts its records again.** Stored conversions were into the
  old currency and stayed that way for records in a third currency.
- **Editing a record's amount no longer divides by an old amount of zero** (it converts again instead).
- **Categories and Pie chart say which currencies have no exchange rate**, like Home, Accounts and Reports. Their
  totals already left such amounts out; now the screen says so and links to Exchange rates.
- **The CSV import for other apps (and Fern's own file) is all-or-nothing.** Accounts, categories and transactions are
  written in one database transaction, so an error or an interrupted import leaves the wallet exactly as it was.
  Before, rows were saved one by one and a stop left part of the file and the accounts created for it.

### Sheets, dialogs, editor type, cards, search, charts and lists (redesign PR 3)
- **One bottom sheet.** The legacy modals and the former Material sheets (add account, bank picker, import from a
  website, card background, icon colour, appearance reset) share one drag, spring and scrim. A back swipe shrinks the
  sheet and the scrim as you swipe; cancelling it springs the sheet back and closes nothing. Pull the sheet itself
  (the grab handle or content that does not scroll) or scrolling content that is at its top; a sheet the app keeps
  after a dismissal comes back instead of staying invisible.
- **One dialog.** Dialogs scale and fade in over a fading scrim. Tapping outside, Escape, back and the cancel buttons
  play the exit and then report the dismissal (also if the screen is left while it plays). A button that carries out
  a choice (a confirmation, a filter, a bulk action, undo import, orphan transfers) acts at the tap: it never waits
  for an animation, so it cannot be lost to one being cut short, and a second tap does nothing, so it runs once. A
  dialog the caller removes in that action simply disappears; one it keeps plays the exit and comes back. A body
  taller than the screen (a long message, a large font) scrolls above its buttons.
- **Transaction type is inline.** Income, Expense and Transfer (Income and Expense for planned payments) are a segmented
  control under the toolbar instead of a sheet. Switching keeps what you typed; choosing the type that is already selected does nothing, by touch, keyboard or
  TalkBack; the "To" account row opens and closes.
- **Shared elements.** Category cards grow into their transaction list and loan cards into the loan, like account,
  credit card and transaction cards.
- **Cards.** Account and credit cards give a soft sheen under the finger that follows a quick tap at once, and a small press; a long press opens a
  menu with actions the screen already had (Open, Reorder, Edit card).
- **Search.** The search field grows out of its icon; the clear button fades in with the first letter.
- **Pie chart** is drawn with Compose: wedges sweep in, reshape with the data and lift when selected. The wedges tile
  the circle at every frame of a change (none overlap, none leave a gap), and a tap lands on the wedge as painted,
  lifted or mid-animation. Zero, negative and missing amounts draw nothing. Every category is its own screen-reader
  node with its name and percentage, however many there are; amounts are never described, so hidden amounts stay hidden.
- **Lists.** Accounts, credit cards, categories, loans, budgets and recent searches animate insertions, removals and
  reordering, and only those (not scrolling).
- **Removed** unused `FernLineChart`, `MonthPickerModal`, `FernSwitch` and the transaction type sheet.

### Floating glass bar and lens controls (redesign PR 2)
- **The bottom bar floats.** A rounded capsule with a sliding glass lens under the selected tab: drag it across the
  tabs or tap; it swells while held, stretches with its speed and settles with a small bounce. Home keeps hiding it
  while you scroll down, and TalkBack still gets two tabs. On Android 12 and later it blurs the screen behind it
  (refraction on 13 and later); on Android 11 and lower, with battery saver, a low-RAM or hot device, or "High contrast
  text" on, it is a plain solid bar. Nothing else is glass: amounts, cards, forms and notices stay opaque.
- **The + button** is a drawn glass lens (sheen, rim, neutral shadow instead of a coloured glow) that is pressed in
  with a slight squash. The add menu opens one action after another and closes the same way in reverse; swipe
  shortcuts and the circular More menu are unchanged.
- **New controls:** a segmented control (Insights span), a switch (all settings, features and backup switches), a day
  picker (a credit card's statement day: tap, or long-press and slide) and slide-to-confirm (the final "delete all
  data" step). With a screen reader each is an ordinary button, radio button or switch.
- **Home and Accounts behave the same:** the bar and the + hide while you read down either list and come back on a
  scroll up or at the top (Accounts used to keep them always); a tab you switch to starts with them shown. The last
  row of both lists now scrolls clear of the +.
- **Fixed: an empty gap instead of the card after Undo.** A swipe-deleted transaction came back in its swiped-away
  position because the list remembered the swipe by the transaction's id. It now returns whole, in its place, and a
  delete that fails (or is asked for twice) no longer leaves a gap or deletes twice.
- **Slide to confirm** only confirms when the finger is lifted past the end; a gesture the system cancels never
  deletes anything. The tabs, segmented control, day picker, switches and the slide can be reached and activated with
  a keyboard or D-pad again, and the empty cells of the day grid pick nothing.
- Developers: Haze 2.3.0 added (Apache-2.0, Maven Central), +299 KB on the release APK. Tests: tier rule, contrast of
  the bar in every theme, lens behaviour (tap, drag, right-to-left, 200 % font, reduced motion), screenshots.

### Hidden amounts, notices and inline errors (redesign PR 1)
- **"Hide balance" and "Hide income" now apply everywhere, with one mask (••••).** Before, "Hide income" only blocked
  tapping the income card, and "Hide balance" covered Home, Insights and the widget but not the Accounts tab, an
  account's page, credit card screens, the More menu or Reports. Now a hidden balance is masked on all of those, and
  so is anything that gives it away: what is left to spend (and its battery and the goal confetti), a card's limit and
  utilisation bar, the Reports net and projection. Hidden income is masked on Home, an account's page, Reports,
  Insights and the widget, and so is income minus expenses. Tap a hidden amount to show it for 5 seconds. TalkBack
  says "Amount hidden", never the digits or the dots. Ordinary transactions stay visible.
- **One place for messages.** What used to be a system toast is now a pill at the bottom of the screen: a failure
  ("Save failed", "Delete failed", a failed export) stays until dismissed, shakes once and can be closed with its ×,
  other messages leave after four seconds, and the same message again counts ("3 times"). "Transaction deleted · Undo"
  is the same pill: tap Undo and it turns into "Undone" in place. Undo behaves as before (runs once, refused after
  "Delete all data"). "Undone" now appears only when everything was restored: if an Undo restores nothing, only part,
  or fails, the pill goes (or says "Undo failed"). While the app is locked or in the background messages are still
  system toasts.
- **Hidden amounts, completed.** A hidden balance also hides what all cards owe (Accounts), the Pay screen's
  prefilled amount, its quick amounts and the overpayment excess, and the savings goal's battery while it is edited.
  Due dates stay readable. One tap shows every protected figure on every screen, and the eye on Home and Insights
  follows the same state.
- **Cash flow is green when positive and red when negative** on Home and in the Insights bars (it was grey).
- **A transfer with a missing account says so before "same account"** (a missing account is never "the same").
- **Save says what is missing under the amount** (and under the schedule for a planned payment) instead of in a
  toast that is gone before it is read.
- The master plan allows selective glass on navigation and controls (`DSN-10`, section 6.4); nothing of it is built yet.
- New motion springs `enter`, `morph` and `shake` in `FernMotion`, and `velocityStretch`.

### Final legacy-branding cleanup
- README no longer claims that the Kotlin sources keep their old package names, and stale upstream wording in the
  architecture guide, audit notes and a code comment is gone. A CI test (`scripts/ci/tests/test_legacy_branding.py`)
  fails on any legacy-brand reference that is not one of its pinned exceptions (compatibility identities,
  attribution, third-party names, history). No app change.

### Storage identity and icon licensing (PR-16)
- **The wallet's files move to Fern names on the first start after the update** (`fernwallet.db`,
  `fern_wallet_datastore_v1`, `fern_wallet_prefs`). Each file is renamed once, after the database's pending writes
  are saved into it; nothing is copied, and only the old database's cache files (and an unfinished preferences write
  that its backup replaces, as Android does) are removed. If a file can't be moved it stays where it is and is used
  there, so no update shows an empty wallet; the files are tried again at every start, except a database that failed
  three starts in a row, which is then tried at most once a day. Accounts, transactions,
  settings, the app lock, backup passwords, widgets and scheduled backups are unchanged
  (`docs/Package-Identity.md`).
- **"Delete all data" erases every copy of the wallet.** If an older build was installed over this one, or a move
  could not finish, both the Fern-named and the legacy-named wallet can be on disk; the wipe now deletes the one the
  app doesn't have open too (database and its log files, DataStore, preferences and their backups), and stays
  unfinished, to be retried at the next start, while any of it remains.
- **New icon artwork in the icon picker.** The 305 picker icons were Iconsax files whose terms don't allow
  redistribution in an open-source repository. They now show [Tabler Icons](https://tabler.io/icons) (MIT) outlines
  (and one coin logo). A brand or coin logo is bundled only where its owner licenses or expressly permits it (Android,
  CSS, HTML5, JavaScript and Ethereum Classic); a missing licence is not permission, so where the owner requires the official asset or permission, forbids
  recolouring, or its terms could not be found or read, a pictogram that says what the product does stands in (a kanban board for Trello, a basketball for
  Dribbble). No icon is a generated letter or ticker. Every category and account keeps its icon: the stored names did
  not change (`ICON_LICENSES.md`, before and after in `docs/icon-picker/`).
- **111 new picker icons in 19 categories, and a search.** Banking and payments, income and expenses, savings and
  investments, loans and insurance, food, shopping, transport, travel, home, health, education, entertainment,
  subscriptions, business, family and pets, gifts, brands, cryptocurrency and others. The round search button at the
  bottom of the picker grows into a bar above the keyboard; it finds icons offline by name, category, brand or coin
  name and common synonyms ("food" finds pizza and burger, "money" finds wallet and cash), best match nearest the
  bar, in any script (a Russian or Hindi word finds the same icon as the English one where the app has a translation).
  Picking a result closes the search, hides the keyboard and shows Save. Back hides the keyboard, then closes the search
  and returns to where you were scrolled. A new search always starts at its best matches.
- **The search button works in the category, loan and account editors.** The picker was drawn under the editor that
  opened it and forgot its state whenever that editor redrew, so the button and the bar did not respond there.
- **Account and credit card editors redesigned.** The account editor has three boxes (icon, icon background, card
  background) instead of a Background row and a colour strip; the credit card editor has a compact bank field with a
  searchable list of 507 banks and financial services worldwide, a currency list instead of typed codes, "Credit limit"
  (still optional), icon and card background boxes, and Cancel. The + on Accounts opens "Add account" and "Add credit
  card". 59 card backgrounds in 15 categories are shared by both editors. The 32 brands that showed initials show a
  pictogram of their kind. 16 entries have a bundled single-colour glyph; no owner-granted logo is bundled, and the audit of what was checked is in `LOGO_LICENSES.md`. A bank picked from the list is tied to the card catalogue by an explicit link, never by a shared abbreviation (Thailand's SCB is not Standard Chartered). New nullable column
  `accounts.backgroundDesign` (database version 135); existing accounts, cards and backups are unchanged.
- **One picker for icons and logos.** The account editor had an icon row and a separate logo sheet; it now has one
  entry (the bubble next to the name) with the account's own image and initials first, then every category with its
  icons and bank, wallet, card and crypto logos, all searchable together. Choosing an icon, a logo, the initials or an
  image replaces the others; stored icons, logos and images are unchanged. The generic logos (wallet, bank, card ...)
  are no longer listed twice, since the picker has those icons.
- **Custom account images keep their shape.** An image picked for an account (also when restored from a backup) is no
  longer cropped to a square: it keeps its proportions, colours and transparency (still at most 256 px, stored
  privately, nothing uploaded). Images saved before stay as they were.

### Import an account logo from a website (one time)
- **Account logo and card background → Custom image → Import from URL.** Type or paste a website or a direct image
  address and tap Fetch. Fern looks for Apple Touch icons, web app manifest icons, favicons, structured-data logos, logo
  images and (last) Open Graph images on that site, shows up to 8, and saves only the one you confirm, like an image
  picked from the device (works offline, in backups, replace and remove as before). It is offered in the account
  editor's picker (under Custom image), in the credit card editor's picker and in the account's card background.
  The picker says "Choose from device" and "Replace from device" for its image buttons.
- **Consent is for one exact host.** The address you enter is contacted; another host, a sub-domain or a redirect to
  another domain is shown first and contacted only after you allow that host. The image loader of the app refuses
  every connection, so no image is ever shown from an address. If a host you allowed doesn't answer, "Try again"
  contacts only that host once more (three attempts per image at most; the button goes away with an error when they
  are used up); a failed or cancelled extension keeps the images, previews and selection you already had.
- **The `INTERNET` permission is back, for this feature only.** It runs only after you tap Fetch, over https to public
  addresses, with no cookies, referrer, cache, background refresh or telemetry. Addresses are never stored. Details and
  limits are in PRIVACY.md.

### Rebranding of the source (no behaviour change)
- All `com.ivy.*` packages are now `com.fernwallet.*`, `Ivy*` classes, resources, Gradle convention plugins and CI
  tools are `Fern*` / `fern.*`, and the "Ivy Classic" appearance preset is shown as "Violet". The application ID,
  database, preference keys, saved launcher icon, appearance setting and backup formats are unchanged
  (`docs/Package-Identity.md`; their rename belongs to the storage migration, PR-16).
- Scheduled jobs, placed widgets and the Quick Settings tile of an installed older build keep working after the
  update (the old worker, widget and tile class names are still understood). The theme colour `@color/fern` is the
  brand green; it was resolved from a second, unused violet definition in the old design module.
- Fern import: the source row no longer links to a Play listing that does not exist; backup instructions say that
  Ivy Wallet backups are read too. The note about password-protected previous-format backups no longer says Fern
  Wallet cannot open them.

### Production-readiness fixes (PR-14)
- **Credit card amounts keep their value in every language.** With a phone language that groups thousands with a dot
  (German, Spanish, Italian, Dutch, Brazilian Portuguese, Turkish, Indonesian and others), the pre-filled amount of Pay
  card, Edit card and the statement form was read without its decimal point: paying a suggested 1234.56 recorded
  123,456, and saving a card unchanged multiplied a limit or opening balance with decimals by 10, 100 or 1,000. Fields
  are now pre-filled in the phone's own format ("1234,56") and read back exactly, three or more decimals included.
  Typed amounts read as before ("1.500,50" and "1500.50" are 1500.50, "1.500" is 1500); a typo such as "1.500.50",
  "12,3,4" or "1e5" is refused instead of being saved as another number. Arabic and other digits, and a leading "+" or
  "-", are accepted.
- **CSV import reads decimal commas.** "12,50" was imported as 1250, "1.234,56" as 1.23456 and "1 234.56" as 1.234; files
  separated by semicolons lost every comma in their text. All keep their value now. The file's other amounts decide a
  value like "1.250" (1250 if a row shows "1.234.567" or "12,50", 1.25 if a row shows "3.75"); when no row decides it,
  the row is refused with the reason, never guessed (the mapping screen marks such values and still lets the file's
  other rows import). Malformed amounts ("1.500.50", "1e5", "12a34") are refused, in
  the transaction amount and the receiving amount alike, the mapping preview reads amounts exactly as the import does,
  and the ÷10 to ×10,000 multiplier no longer adds rounding errors (115 ÷ 100 is 1.15). A date that starts with the year
  ("2026-05-01") is read year, month, day with the default "Date first" setting (it was 5 January).
- **Restoring an older backup keeps account currencies.** An account saved without a currency took the phone's currency
  instead of the backup's base currency, so its amounts were converted as if they were in another currency.
- **Deleting a category leaves no hidden spending.** Its transactions and planned payments become "Unspecified" (before,
  they kept counting in totals but appeared in no pie-chart slice or report category), and budgets stop listing it. A
  budget that covered only that category is deleted with it: emptied, it would have counted every category. The dialog
  says so. If the deletion fails, nothing changes and a message says so (it used to crash the app).
- **A deleted category can't come back through a late save.** A screen or reminder that still held the category (an
  open editor, a budget list, a planned payment being regenerated) could save it again after it was deleted, and the
  transaction, planned payment or budget then pointed at nothing again. Every save now checks the category against the
  database, in the same database transaction as the write: a transaction or planned payment with a deleted category is
  saved as "Unspecified"; a budget drops it from its list. A budget that would be left with no category is not saved
  (and is never turned into a budget for every category): you are told a category was deleted, and can pick another or
  delete the budget. Restoring a backup or importing a CSV is unaffected, since their categories are saved first.
- **A restore says which budgets lost their categories.** A backup made after an older version deleted a category can
  hold a budget that lists only categories that don't exist. It is restored as it is (never turned into a budget for
  every category, never dropped, and the restore doesn't fail), and the result screen names it, along with budgets that
  were restored without some of their categories. Undo names such budgets too. Editing one lets you pick a category.
- **Loans:** a loan paid off in several small payments (ten of 0.10 on a loan of 1.00) is completed instead of staying
  pending at 100%, and "You owe" and "You are owed" add loans in different currencies in the base currency instead of
  adding their numbers as they are. A loan in a currency with no exchange rate is left out of them and the screen names
  that currency, so a partial total is never shown as complete.
- A planned payment's edit screen that comes back (rotation, return to the app) after the payment was paid or deleted
  closes instead of crashing.
- **An amount typed while a new transaction is still opening is kept.** On a slow phone, typing in the amount keypad
  before the editor finished loading could reset the amount to 0 when loading completed.

### Settings and Home polish
- **Settings is organised into topics.** The long list is now a profile header, a Notifications section and rows that open
  Appearance & personalisation, Financial preferences, Security & privacy, Backup & data, Features and Help & about. Every
  setting that was there is still there, in the topic it belongs to; nothing was added. The app icon and language moved
  into Appearance; the second theme switch was removed (Appearance has the same four choices). "Delete all user data" is
  at the bottom of Backup & data with both confirmations unchanged, and a failing automatic backup is flagged on the
  Backup & data row of the main screen. Help & Support is always under Help & about, whatever the Home menu shows.
- **Transaction cards are shorter.** The time of day is at the top right of the card, on the same line as the account chip
  and ending where the amount ends; the icon, title and amount share one line. Compact rows are unchanged.
- **Expenses are red.** Expense amounts, the expense icon, negative daily totals and the Home Expenses badge use a red
  (before, they used the text colour, so they looked white or black). Income stays green; transfers keep their colour.
  The arrow on the badges is white where it reads, and dark on the default income green. Buttons and charts that mention
  expenses (add expense, Pay, swipe to delete, Net worth and trend charts) keep their colour. A colour you choose for
  Expenses in Appearance still applies everywhere, as before.
- **Amounts are never cut on a card.** A very large amount moves under the title and, if it is still too wide,
  continues on a second line. A transfer's two account names share the width and wrap to two lines, and the route takes
  two lines (each on its own account's colour) when it must; only a name longer than two lines ends in an ellipsis. The
  time drops under the chips on a narrow screen or a large font.

### Release readiness (PR-13)
- **Your saved icons now appear in release builds.** The icon you pick for a category or account is saved by name, and the
  release build had been removing 523 of the 543 icon files, so a saved icon showed as the default one. All are kept
  (the app is 420 KB larger for it). A release check now fails if any is missing.
- **CSV import no longer makes up dates.** A row whose date could not be read, or does not exist (31 April, 24:00), used
  to be imported with a date one year before the import or moved to a nearby day. It is now left out and counted as
  failed, and the failed rows are kept (they were lost before). A row is checked completely before any account or
  category is created for it, only transactions that were saved are counted, and a Financisto transfer's two rows are
  accepted or refused together, never paired with an unrelated transaction, and a transfer that cannot be read no longer takes
  the first row of a valid transfer that follows it. Nothing from the file is written to the log.
- **Two builds, one app.** The APK (GitHub, F-Droid) and the Google Play bundle have the same app ID and contain no
  Google Play library; neither asks for the internet. An app only updates in place when the same key signed it, and
  F-Droid signs with its own key, so moving between stores means a backup, a reinstall and an import. A backup leaves out
  some images (beyond 512 or 64 MiB), scheduled-backup settings, some security settings, the launcher icon and widgets:
  check the confirmation and set those up again (docs/STORE_DISTRIBUTION.md). The rate-us code that could never be reached was removed.
- **Readable status text on light themes.** Income, expense, overdue and upcoming text in field errors, the backup
  password prompt, budget history and Net worth now reaches the contrast that WCAG AA asks for. Dark themes are unchanged.
- **Smaller assets.** Five bitmaps are lossless WebP (354 KB less in the app, same pixels). Unused fonts, images and code
  were deleted from the source.
- The release checks, smoke test (landscape on a tablet-sized window where Android 36 allows it, largest font, animations
  off; the device's own settings are put back) and documents are
  updated; the final audit is in `docs/RELEASE_READINESS.md`.
- Not done, on purpose: translations, right-to-left layout and translation coverage (deferred); nothing was run on a device.

### Insights and tools (PR-12)
- **Search with filters.** Search has chips for type, date, account, category, tags and amount (exact or a range), keeps your
  last searches on the device, and can keep a search as a report filter. Reports opens on this month with every account,
  shows its filter as chips and has Saved filters. Search and Reports now use one filter and one parameterized query. Fixed:
  Reports left out a transaction at exactly the first instant of a period, and compared keywords with the device's language
  rules (Turkish `I`); after applying a filter Reports no longer lists only the selected accounts.
- **Net worth and cash flow.** The Balance screen is now "Net worth and cash flow": assets, liabilities and net worth at each
  month end for 6 months, 12 months or all history, income against expenses per month, spending per category against the
  average of the previous three months, and your balance after the planned payments of the next 30 days. A card with the
  trend is the first thing in Reports. Credit cards, loans, transfers and several currencies are handled; past months use
  today's exchange rates and the screen says so; a currency without a rate is named and left out. Charts can be explored by
  touch or with TalkBack, move between data sets calmly, and follow "Remove animations" and "Hide balance".
- **Select many transactions.** Long-press a transaction in Search, Reports or an account or category screen to select; the
  bar shows the count and the total and can change the category, account or tags, or delete, in one step with one Undo.
  Every skipped transaction is counted and named. Planned payments that are not paid yet are left alone by every action.
  Changing the category leaves transfers alone. Moving to another account leaves transfers, loan transactions, credit
  card accounts and accounts in another currency alone (an account without a currency is in your base currency). Delete
  leaves only loan transactions alone (transfers and credit card transactions can be deleted), and removes their tags
  with them. Tags can be added or removed on everything that has happened. Undo is offered at once, also when you leave
  the screen, and it is not offered, and does nothing, after a backup was restored or all data was erased.
- **Budget periods and history.** A budget can be monthly (following your start day), weekly or yearly, and shows how its
  earlier periods ended. Existing budgets stay monthly. A currency without an exchange rate is now named instead of
  counting as zero spent. Database version 134 (additive); backups carry the two new fields only when they are used.

First Fern Wallet changes on top of Ivy Wallet `2025.07.17 (206)`.

### Backups: complete, automatic, optionally encrypted (PR-11)
- **Complete backups (format 4).** A backup now also holds your account logos and card backgrounds, the appearance and
  switches you set, the start day of the month and the other supported preferences. Older backups (Ivy Wallet and
  earlier Fern versions) still restore, and "Use the previous format" makes a file older versions can open. Images are checked
  (type, size, dimensions) and re-encoded on restore; restoring and Undo behave as before.
- **Password protection.** Back up data can encrypt the file with a password (AES-256-GCM, key from PBKDF2-HMAC-SHA256).
  A wrong password or any changed byte is refused before anything is restored. A forgotten password can't be recovered.
- **Automatic backups.** Settings has a new Automatic backups screen: pick a folder, daily or weekly, how many to keep, and an
  optional saved password (protected by the Android Keystore, only if you agree). Each file is read back and checked before older ones
  are deleted; if anything fails the last good backup stays. Revoked folder, full storage and other failures are explained.
  Nothing uses the network.
- Importing a protected backup asks for the password (and again, with an explanation, if it was wrong). "Delete all data" also
  switches automatic backups off and removes the saved password.
- Large backups are written and read as UTF-8 streams; a backup too big for the phone's memory shows "too large" instead of crashing.
- Review fixes: a password is wiped as soon as it is no longer needed (also when you cancel the file picker); changing the
  password, the folder or encryption while a backup is being written can no longer leave a backup that doesn't match; a
  backup that was cut short is never kept in place of a good one; a backup Fern wrote is one it can restore, and it says when
  images were left out; Undo keeps its copy if it fails.
- Automatic backups: a file a crash left half written is remembered by the folder's own file ids, so a cached folder listing
  can't make Fern forget it or count it as a backup. Turning on a password waits for a backup that is being written, so no
  readable file is made after the password is set.

### Review fixes (PR-10.1)
- **Keyboard.** Escape closes a sheet also when a button at its bottom has the focus.
- **Amounts never get cut.** A compact row shrinks a long amount, then puts the currency on its own line, instead of
  clipping digits; it also says "Income", "Expense" or "Transfer" to a screen reader.
- **Search** keeps unpaid transactions as full cards with their due date and Pay or Skip.
- **Reports** amount limits (and the CSV export) compare what arrived for a transfer from an account outside the
  selection.
- **System colours** use the wallpaper's outline and container roles correctly; if you restore a backup that chose
  System colours on a phone older than Android 12, the choice stays visible with a note.
- **Screens** tell "still loading", "nothing yet" and "nothing matches your search" apart (Categories, Exchange Rates);
  field errors are read on the field; the Disclaimer's title and button are translatable.

### Secondary screens and cleanup, Part C (master plan PR-10, in progress)
- **Reports match Home.** The balance, income and expenses at the top of Reports, its history list and the pie chart now
  count only transactions that happened, like Home and Accounts. Planned payments that were also counted there stay in
  Upcoming and Overdue, and a new line under the balance, "Net with planned payments", shows the net if they were all
  paid. A caption says the figure is the net of the filtered transactions, not your wallet balance (credit card opening
  balances are not in it). Amounts use the same currency formatting as everywhere else, crypto included. Upcoming and overdue are now told apart correctly in any time zone.
- **Screen readers and empty screens.** Icon buttons, pickers, cards and the Import review have real names and roles
  (no more "icon"); Categories, Exchange Rates and the Pie chart explain themselves when empty, and Budgets, Loans and
  Planned payments no longer flash "nothing here" while loading. The Import review screen is translatable.
- **Reports and transfers.** A transfer that arrives with a different amount than left (a fee, or a custom rate), or one
  that comes from an account outside the Reports filter, is now counted by what arrived, in the receiving account's
  currency. Before, Reports used the amount that left. A test now checks that Home's balance, the sum of the accounts and
  Reports' all-time net figure are the same number for generated ledgers.
- **Colours you saved.** A custom colour that cannot be read on the theme you are using is kept in your settings but not
  used (the theme's own colour shows, and the editor says "Custom, not used: hard to read here"), on every preset, not
  only System colours.
- **Icons.** The icon IDs your categories and accounts store are pinned in a permanent list with a test, so no later
  change can drop one.
- **Exchange rates and Balance screens** start fresh on every visit.
- **Housekeeping.** The two add-transaction widgets share one implementation (both stay, so widgets you placed keep
  working). The old `PLAN.md` moved to `docs/archive/`.

### UI/UX refinement, Part B, core screens (master plan PR-10, in progress)
- **Compact transaction rows (optional).** Settings > Appearance > "Compact transaction rows" turns each history item
  into one line: type icon, title, account and category, and the amount. Off by default; planned payments keep their
  cards. A compact row does not show the description or the tags, the category and account chips (a dot of the account
  colour stays) or their taps to open the category or the account, or the transfer gradient; search highlights only the
  title.
- **Say what is missing.** In the budget, loan and loan-record editors Save no longer sits greyed out: tapping it names
  what is missing under each field, moves to the first one and saves nothing until it is fixed. An amount must be a
  finite number above zero.
- **A card's tile grows into its details** (credit cards), reversing with back.
- **Readable account cards.** On a solid account card the name and balance keep their colour unless it is hard to read
  (white on orange now becomes black); small text such as "excluded" and the converted balance is always readable
  (black or white where the old colour was not). Other cards look as before.
- **Row swipes and the back gesture.** A mostly sideways swipe that starts in the strip the system keeps for back no
  longer edits or deletes a transaction; scrolling from there, straight or at an angle, still scrolls. Escape closes a
  sheet on a hardware keyboard. The keyboard space in Search and the currency picker follows the keyboard instead of
  chasing it.
- **Icons.** The 12 remaining outline icons in Settings, Help and Support, the Home menu and the theme switcher are
  Material Symbols Rounded. The icon picker for categories and accounts is unchanged.

### UI/UX refinement, Part A, design system (master plan PR-10, in progress)
- **Readable secondary text and tabs.** Grey secondary text (labels under amounts, hints) and the selected tab now reach
  the WCAG AA contrast on every theme: in the light themes the grey is darker (Fern and Ivy `#939199` to `#6D6B71`),
  the dark ones and the selected tab changed by a few percent, and nothing else moved. Custom colours you chose are
  not touched; the colour picker now asks for the same contrast.
- **Large text.** A transaction row puts its amount under the text from 150% font size, so a long title is no longer
  cut to a few letters. The shared components have golden and measured tests at 150% and 200%.
- **Same numbers on the widget and in notifications.** The balance widget and the reminders use the app's amount
  formatter; what they show does not change. The credit-card reminder formats its amount without going through a
  floating-point number.
- **One type scale and radius scale for Material components too.** Pickers, fields and dialogs that used Roboto now use
  Raleway and the same corner radii as the rest of the app. Fern's own text did not change.
- **One motion vocabulary.** Every animation outside the legacy screens uses `IvyMotion`; Material components move with
  the same springs and fades and never overshoot. With "Remove animations" settling springs have no bounce.
- **Icons.** Back, search, check, copy and the generic account logos are Material Symbols Rounded drawables, and the
  `material-icons-extended` library is gone. The generic "Card" account logo now uses the contactless symbol.
  `ICON_LICENSES.md` records where the 305 Iconsax icons came from; whether their licence fits this repository is an open
  question for the owner.
- **Accessibility.** Typed-in English content descriptions are now translatable strings or decorative (a CI check keeps
  it so). The Disclaimer's accept button is now at least 48 dp tall.
- **Shared components.** `FernTopBar` (Attributions, Features, Releases; Features' title is no longer centred),
  `FernBottomAction`, `FernEmptyState` (replaces six copies; titles are a step darker than the sentence and follow your
  colours), `FernErrorState`, `FernLoading` and `FernAmount` (the old `AmountCurrency*` functions use it; no amount
  looks different). One amount formatter now serves them all (tested against the code it replaced; `-0.0` now shows
  `0.00`). The CSV import review lists amounts before currency codes.
- **Build.** A module-graph check in CI keeps migrated modules from depending on `temp/` again; a detekt rule keeps new
  animation specs inside `IvyMotion`.

### UI/UX refinement, first step (master plan PR-10, in progress)
- **"System colours" appearance preset (`DSN-06`)** on Android 12 and newer (hidden below it). Surfaces, text, accent, FAB and
  navigation follow the wallpaper's Material You scheme; income, expense, transfer, upcoming, overdue and progress colours
  stay Fern's. Each wallpaper colour is applied only if it passes the existing readability rules against what is already
  in place, otherwise that token keeps Fern's colour. True black stays black; your own colour overrides still win while they read: an override that is unreadable on the current wallpaper
  is not applied (Fern's colour is used for money colours) and stays stored, so it applies again when it reads. Not
  tried on a device (no emulator here); the wallpaper scheme is read when the screen is composed, so a wallpaper change
  shows after the app is reopened.

### Platform and lifecycle reliability (master plan PR-09)
- **Targets Android 16.** `targetSdk` goes from 34 to 36 (`minSdk` 28 and `compileSdk` 37.1 are unchanged), which Google Play
  requires. Not yet tried on an Android 15 or 16 device: the changes were reviewed in code and the release APK and bundle
  pass the permission policy (same 8 permissions, still no `INTERNET`, native libraries aligned for 16 KB pages).
- **Rotation and a killed app keep your place.** The screens you had open come back after the system recreated or killed
  Fern Wallet (it still asks for your lock first), and a new transaction, a new planned payment and the credit-card form
  keep what you typed (the title field shows it again, and tags chosen for a new transaction stay attached), amounts exactly as typed. While the app is locked the drafts stay saved; after "Delete all data" none is kept. A saved item never comes back as a draft, and nothing runs twice (a
  widget, shortcut or notification action that opened the app earlier is not repeated). Lists picked on Reports are not
  restored: you land back on Reports. Scroll positions are kept per visit of a screen instead of being shared.
- **Tablets, foldables and landscape.** The app is a column of at most 600 dp in the middle of wider windows (Android 16
  ignores the portrait lock from 600 dp up); phones look the same. Keyboard and system-bar spacing now follow
  rotation and split screen at once.
- **Back.** Onboarding and import no longer block the back preview on their first step, and an open dialog still gets back before a step does.
- **Under the hood.** The repository cache is safe for several coroutines at once and never waits on the database (it could
  fail or serve stale data when Home, the widget and a worker overlapped, and rolled-back writes could stay in it), navigation arguments no longer carry lists of transactions, and the roadmap
  after this release was consolidated (see the master plan).
- **Not checked on a device.** No emulator or phone was available: the smoke test on API 28 to 36, a tablet, a real
  process kill and the benchmarks have not been run.

### Newer Compose, Material 3 and AndroidX libraries (master plan PR-08)
- **No feature or design change is intended.** Fern Wallet now builds on Compose 1.13.1 and Material 3 1.5.0
  (through the Compose BOM `2026.12.00`), Activity 1.13.0, Lifecycle 2.11.1 and Glance 1.2.0, up from
  Compose 1.7.8, Material 3 1.2.1, Activity 1.9.1, Lifecycle 2.8.4 and Glance 1.1.0. Compose versions now
  come from the BOM in one place, test builds included.
- **Build.** `compileSdk` goes from 37 to 37.1, which Compose 1.13 requires. `targetSdk` (34) and `minSdk` (28)
  are unchanged. The release APK grows by 0.6 MB (+5.2 %), the bundle by 0.9 MB.
- **Look.** Material 3 changed two defaults. The "Fern Wallet is open-source" card keeps its old colour (pinned).
  A disabled button's fill sits slightly closer to the background (10 % instead of 12 % opacity): a little lighter in the light theme and a little darker in the dark theme. The Disclaimer screen's
  "I accept and agree" button, and any other disabled button, shows this.
- **Code.** Shared-transition opt-ins are gone; the corner morph, predictive back and the container transform
  code are otherwise untouched. Focus requesters in 13 places are now remembered, one locale read (Settings) and the
  activity lookup use the observable APIs (fixes for new Compose lint errors).
- **Not checked on a device.** No emulator or phone was available: predictive back, the container
  transform, the widget on a launcher and the PR-04 benchmarks have not been run (see `docs/PERFORMANCE.md`).

### Planned payments that keep going, with reminders (master plan PR-07)
- **Recurring payments no longer run out.** Rules made rows once, up to 72 or three years ahead. Fern now
  keeps every recurring rule supplied with a year of upcoming payments (at least 12 occurrences), when the
  app starts, after restoring a backup, and twice a day in the background. Running it again adds nothing.
  A daily rule used to stop after 72 days.
- **Dates are right.** A rule starting on the 31st is due on 31 Jan, 28 (or 29) Feb, 31 Mar. Before, it
  drifted to the 28th for good. Dates follow your local time zone and keep their time of day across
  daylight-saving changes (they used to be added in UTC, so a payment could move by a day).
- **Skipped and paid payments stay that way.** A skipped payment is kept as a hidden row, so it is never
  made again, also after editing the rule, restoring a backup (backups now carry these rows) or deleting an
  upcoming payment from a list. Rows an older version made are matched by date, not counted, so nothing
  doubles; a gap an older version left (a skipped or deleted payment) stays a gap.
- **Skip has Undo.** Skipping a planned payment from Home, Reports or an account or category list happens
  at once and shows "Planned payment skipped" with Undo, which restores the exact row (and, for a one-time
  payment, its rule).
- **Reminders for planned payments.** A notification on the due day of every planned payment, and optionally
  1, 3 or 7 days before (Settings → Planned payment reminders; default: on the due day; a backup carrying
  another value is ignored). One notification per
  payment, shown once, and removed when you pay or skip it, change its date or delete it. It follows the card
  reminders' privacy: nothing on the lock screen but "A planned payment is due", and nothing readable while
  the app lock is on. **Mark paid** and **Skip** open Fern Wallet; with the app lock on they act only after
  you unlock, and a cancelled unlock drops them.
- **Recurring commitments.** The top of Planned payments shows what recurring expenses cost per month and
  per year (exact decimals, converted at your rates), by category, and the next three due dates. Rules whose
  currency has no exchange rate are left out and counted, not converted 1:1.
- **Changes in behaviour.** (1) A rule with a start date in the past gets at most its last 12 overdue
  payments (it used to get all of them, up to 72). (2) Intervals above 1,000 or below 1 make no payments.
  (3) Editing a rule updates the rows due today and later in place (same row, so a reminder you dismissed
  stays dismissed), and never touches overdue rows: they keep their amount and date, however many there are.
  (4) Swiping away an upcoming recurring payment now skips it for good instead of coming back when the rule
  is saved again.
- **Limits.** Reminders come from Android's background scheduler (WorkManager, no exact alarms): they can
  arrive hours late in battery saver or Doze, a missed day is not repeated, and one is posted only while
  notifications are allowed (it is retried until the day has passed). The top-up runs at least twice a day
  and at every app start, so the schedule is complete even if reminders are late. Catching up on the past is
  bounded on purpose: a rule with no rows (new, or restored without rows) gets its last 12 overdue payments,
  and a rule that stopped getting rows (the app wasn't opened for a long time) gets the last 12 overdue ones
  before today. Older missing payments are not made, and a gap between existing rows is never refilled, so a
  wallet unopened for over a year has missing payments for the time before those 12.
- Developers: `RecurrenceCalculator` and `TopUpPlannedPaymentsUseCase` (`shared/data/core`, `planned/`)
  replace `PlannedPaymentsGenerator`; a payment is identified by the rule's occurrence number nearest to its
  due date (or paid-for date), a skip is `isDeleted = 1` on the transaction row, so no migration is needed.
  `PlannedPaymentReminders`, `PlannedPaymentActions` and the planner live next to the card reminders and share
  `CreditCardNotifications` (locking, redaction, cancellation). No new permission, table, schema change or
  network use.

### One ledger for Home, Accounts and the widget (master plan PR-06)
- **The same numbers everywhere.** Home, Accounts, the Balance screen and the balance widget now get
  their balances, month income and expense from one calculation, loaded once per screen. The account
  screen uses the same rules.
- **No more guessed conversions.** A currency without a usable exchange rate (none, zero or negative)
  is never counted as 0 or converted 1:1 any more. It's left out of the total, and the screen says
  which currency is missing. Before, the card total on Accounts, planned payments, the Balance screen's
  planned amount, category totals and their day totals converted such amounts 1:1. The notice now also
  shows on the Balance, Planned payments, Reports, account and category screens.
- **Transfers between currencies need a rate.** Without a saved rate, the transfer's exchange rate
  shows "?" and saving asks you to enter it; it used to fill in 1:1. A card payment from an account in
  another currency leaves the amount for you to enter when there is no rate. Reports' amount filter no
  longer treats such transactions as 0.
- **The balance widget follows every change**, from any screen: loans, card payments, balance
  adjustments, planned payments, imports. It updates once a change is saved, never from data that could
  still be rolled back.
- **Faster with long histories.** The balance used to be recalculated with a step that slowed down with
  the square of an account's history, once per account and up to three times per Accounts reload. It's
  one pass now: on a 20,000-transaction test wallet, about 102 ms became 2 ms on a desktop JVM (no phone
  measurement yet). On a wallet with 10 accounts, Home's balance and month totals need 6 database
  queries instead of about 60, and the Accounts screen the same 6 (plus one per credit card for its statement overrides) instead of
  about 100. The queries are one
  read transaction, so a save that lands meanwhile can't make the balance and the month disagree, and
  the sums run off the main thread. Accounts without a currency of their own follow the base currency
  you chose right away.
- A rare fix: an income or expense row that still named a destination account (possible in old or
  imported data) no longer adds its amount to that other account too.
- Amounts are summed exactly (`BigDecimal`); conversions keep 34 significant digits and only the display
  rounds. Stored amounts, the database and backups are unchanged.
- Developers: `temp/legacy-code/.../domain/ledger/Ledger.kt` is the ledger. It reads the base currency from the committed settings (its parameter is only a fallback). `ExchangeRatesLogic` is a thin
  adapter over the one conversion function and returns null without a rate. The unfinished domain use
  cases (`ExchangeUseCase`, `AccountBalanceUseCase`, `WalletBalanceUseCase`, `WalletStatsUseCase`,
  `CategoryStatsUseCase` and `@UnfinishedDomainApi`) are removed; nothing called them.
  `CalcIncomeExpenseAct` and `AccountDataAct` are removed. Compose screens collect flows with
  `collectAsStateWithLifecycle`.

### Fully offline, faster database (master plan PR-05)
- **Fern Wallet never connects to the internet.** The app no longer has Android's internet permission,
  so the system blocks any connection. It no longer downloads exchange rates, release notes, the
  contributor list or contributor photos. Links you tap still open in your browser.
- **Exchange rates are yours.** Add or edit them in Settings → Exchange rates. Each rate shows when
  you last changed it, and says *may be outdated* after 30 days. Rates that earlier versions
  downloaded are kept, under *Saved earlier*, with an unknown date, until you edit or delete them.
  New rates must use a currency Fern knows and a rate above zero. If you change your base currency,
  add rates for the new one: Fern no longer fetches them.
- **Totals say when a rate is missing.** If an account's currency has no exchange rate, Home, Accounts
  and the balance widget say which currencies the totals can't include; on Home and Accounts the
  notice opens Exchange rates. Before, such totals silently counted those accounts as zero or converted them 1:1.
- **Backups now include exchange rates** (with your own rates and their dates), and *Undo import* puts
  them back too. Backups from older versions, which have no rates, leave your rates as they are.
- **What's new** (Settings → Releases) shows the changelog built into the app. Contributors are
  credited on the Attributions screen, which links to the full list on GitHub.
- **Faster lists and reports with years of history.** The database gets indexes for account,
  transfer, category, date, due date, planned payment, loan and tag lookups (database version 133; the
  upgrade only adds indexes and an empty "updated" date for exchange rates; no data changes).
- **Search waits for a pause in typing and only reads matching transactions**, instead of loading
  every transaction on each keystroke. Matching is unchanged (any case, any language), `%` and `_`
  are searched literally, and an older search can no longer replace the result of a newer one.
- **Reminders and the balance widget work again.** Their background jobs couldn't be created (a
  missing build step), so daily and card reminders never ran. The widget's numbers are now
  calculated by such a job, which finishes even if Android closes the app, merges several updates
  into one, retries after an error, uses this month and your month start day, updates after a backup
  import or its undo, and does nothing when no balance widget is placed. Turning on the app lock or
  *Hide balance* hides the widget's amounts at once.
- The release APK is about 355 KiB smaller (-3.1 %).
- Developers: CI fails a release APK or app bundle that requests `INTERNET`. Ktor, the remote
  exchange-rate source, the sync use case and the contributors module are removed.

### Startup and performance tooling (master plan PR-04)
- **Start-up screen.** Fern now starts behind the system splash screen, which stays until the lock
  screen, the "finish deleting" screen or Home is ready to replace it, so there is no blank frame
  while the lock state and theme load. If start-up ever stalls, the splash is released after
  3 seconds instead of hanging.
- **Baseline profile installs on every kind of install.** The manifest no longer removes Android's
  start-up provider, only WorkManager's own initializer (the app still starts WorkManager itself, so
  reminders keep their injected dependencies). Without the provider, installs that don't come from
  Google Play (GitHub releases, sideloads) never installed the profile that makes the first launches
  faster. Emoji, lifecycle and OkHttp's start-up hooks run again as a side effect.
- Compose treats `UUID`, `Instant`, `LocalDate`, `LocalTime` and `LocalDateTime` as stable (they are
  immutable); 66 composables are no longer in the unstable baseline of the CI stability check.
- The release APK is about 65 KiB larger (+0.56 %) because of the added libraries.
- Developers: `docs/PERFORMANCE.md` explains how to measure. New modules `benchmark/seed` (a
  deterministic wallet of 20,000 transactions, 10 accounts, 30 categories, 3 currencies and 20
  planned payment rules), `benchmark/macro` (startup, Home scroll, open account, search, save
  transaction, baseline profile generator) and `benchmark/micro` (database and balance hot paths).
  The benchmark build types and the seed entry point exist only in `benchmarkRelease` and
  `nonMinifiedRelease` (own application ID, debug key); debug builds log janky frames; trace
  sections name Home reload, search and save. A manual **Baseline profile** workflow generates a
  profile on an emulator and uploads it; CI reports the release APK size in its summary and the APK
  policy check now requires the profile installer and forbids WorkManager's initializer. No numbers
  were measured on a device yet; the handwritten profile stays until a generated one is adopted.

### App lock, notifications and privacy (master plan PR-03)
- **The app lock can't be skipped.** It no longer opens without authentication on a device that
  has no screen lock: Fern stays locked and explains how to set one. Turning the lock on or off
  asks for your fingerprint, face or screen lock first.
- **Lock after** in Settings: immediately, after 1 minute (as before) or after 5 minutes in the
  background. The time is measured with the system clock, so the app also locks when it was
  frozen or closed by Android in the meantime. Rotating or switching dark mode doesn't lock it.
- **Hide in recent apps** (on by default while the app lock is on) shows a blank card in the app
  switcher; on Android 12 and older this also blocks screenshots. **Block screenshots** blocks
  screenshots and screen recordings.
- **Notifications on Android 13 and later.** Fern asks for permission when you turn on
  notifications or card reminders, never at start. If notifications are off, Settings and the card
  editor say so, and tapping the notice opens the system prompt or the notification settings.
- Card payment reminders show only "A card payment is due" on the lock screen, and everywhere
  while the app lock is on.
- The balance widget hides amounts while the app lock or *Hide balance* is on; its add buttons
  keep working.
- Widgets, shortcuts and the quick-settings tile reuse the open app instead of restarting it; the
  tile now opens *Add expense*. Malformed requests from other apps are ignored instead of crashing.
- Android's automatic backup and device-to-device transfer no longer copy Fern's data (use
  Settings > Backup). Backups are offered as ZIP files and exports as CSV in the file picker.
- Developers: debug logging and the Compose preview tooling are left out of release builds;
  two unused libraries were removed.

### Atomic writes, visible failures, complete wipe (master plan PR-02)
- **Saves either happen completely or not at all.** Saving a transaction with its loan changes,
  duplicating one with its tags, saving or deleting a planned payment with its scheduled
  transactions, paying or skipping a planned payment, and deleting a loan with its records and
  transactions each run as one database transaction. Paying uses the planned payment as currently
  stored, so an edit made meanwhile isn't overwritten.
- **A failed save says so.** The form stays as it was so you can try again, and the screen closes
  only after the save went through. A missing amount or schedule is pointed out instead of the
  save being silently ignored. Repeated taps on Save, Pay or Skip no longer save or pay twice.
- **Delete all data erases the wallet and what Fern keeps about it on the device**: all tables in
  one transaction, then the copies kept for *Undo import*, account images, cached files, pending
  reminders and notifications, and all settings. The home-screen widget shows zeros afterwards.
  The erase waits for a running backup import (up to 30 seconds), and an import that was still
  reading its file is refused afterwards. If the database part fails, nothing is erased and Settings
  says so. If a later part fails, or the app is closed part-way, the wallet is already gone and Fern
  shows only a *Deleting all data didn't finish* screen with **Try again** until the rest is done
  (also at the next start); nothing can be added or imported meanwhile. Backup and CSV files you
  exported elsewhere are not touched.
- Settings lists stored transactions that the app can't show (amount not above zero, no date,
  account missing, transfer to the same account) under *Data needs attention*.
  They are kept unchanged.
- An account with an empty name shows as *Unnamed account* (not yet translated) and keeps its
  transactions in lists and totals, and it can be edited again (before, Home could fail, its
  transactions were left out and edits were silently dropped). Backups with such an account
  restore again, with the name left as it was.
- **CSV export** keeps backslashes, adds a *Tags* column, keeps every decimal of an amount, and
  stops spreadsheets from running cells that start with `=`, `+`, `-` or `@` as formulas (it adds
  one leading `'`, which Fern's CSV import removes again; older exports import as before). A failed
  export is reported instead of sharing an empty file.

### Money and backup integrity (master plan PR-01)
- **Currency conversion is exact enough for every currency.** Converted amounts used to be rounded
  to the decimals the original amount happened to have, so 25,000,000 VND in a USD wallet counted as
  0 and 100 EUR became 195.6 BGN instead of 195.58. Conversions now keep 34 significant digits and
  round only when shown. **Balances, income, expenses and day totals converted this way change for
  multi-currency wallets: they become correct.** Rates that are zero, negative, NaN or infinite are
  ignored there. (Planned-payment, category and account-list amounts still use the older converter,
  which treats a missing rate as 1:1; that is a separate fix.)
- Editing a transfer between currencies no longer rounds its exchange rate (1.956 showed as 2.0).
- **Deleting an account asks what to do with its transfers** with other accounts: keep them in those
  accounts (balances stay the same, and the amounts count as their expenses and income) or delete
  them too (the dialog lists how each balance changes). Nothing is preselected and cancelling
  changes nothing. The delete dialog also counts the transactions and planned payments it removes,
  and can't be confirmed before those numbers have loaded. If loading fails, it says so and offers
  Try again; closing the dialog changes nothing. Credit cards keep their own rule and are never
  asked about transfers. The deletion runs as one database transaction (tags of removed
  transactions go too, the account's images only once it committed) and refuses to run if the
  data changed meanwhile.
- **Backups with transfers to a deleted account import again.** Older versions refused them as
  corrupted. The import now asks the same question before writing anything; cancelling imports
  nothing, and so does a change to your data while you decide. The result says how many transfers
  were kept and how many were left out. Backups whose transactions have no account of their own, or
  transfers with no destination at all, are still refused. Imports run one at a time.
- **Existing data:** if earlier deletions left transfers pointing at a deleted account, Fern asks at
  start-up (**Later** waits a day or until the next start) and keeps a *Data needs attention*
  notice in Settings until you answer. The notice refreshes after relevant changes. Transfers
  with no account left at all are listed and removed with either answer. **Undo** puts back
  exactly the transactions and tags that were changed, and refuses (changing nothing) if you
  edited them since; nothing else in your wallet is touched.
- Developers: unfinished domain use cases (`TODO()` bodies) are marked `@UnfinishedDomainApi`, so
  calling one is a compile error instead of a crash.

### Help & Support
- **Settings → Help & Support** replaces the separate Support entry and the About section's
  "Report a bug" and "Request a feature" rows. It groups the Telegram community, bug reports
  (GitHub issues), the project website, **Support My Work** and the developer's contact page.
  External links show an external-link icon; Support My Work opens in the app.
- **Support My Work** keeps the on-device UPI QR code, Copy UPI ID, Pay with UPI and Share/Save QR,
  and adds **More Ways to Pay** (`simplyfahim.pages.dev/pay-options`). Ko-fi and the personal
  Instagram, email and GitHub links are gone from the app; the contact page lists them.
- The UPI buttons wrap their labels at large font sizes instead of cutting them off.
- **Highlights:** the Settings entry and the Support My Work row get an accent-tinted fill and
  border; **More Ways to Pay** gets an outlined accent border of its own. They follow the accent
  colour you pick in Appearance.
- **Tap the QR code** on Support My Work to see it enlarged (up to 420dp) with a **Close** button
  below it, plus the UPI ID and payee name so you can check who you are paying. Back and tapping
  outside also close it. Save, Share and Copy are unchanged.
- **Support My Work** fits on one screen on most phones: the title sits beside the back button,
  the QR code shares a row with the UPI heading, and spacing is tighter. Nothing was removed, and
  the screen still scrolls on small phones or with large fonts.

### Home menu cards
- The "Fern Wallet is open-source" card is gone from the Home menu.
- After a fresh install and after every app update, the menu shows two short cards you can dismiss
  with the ✕: **Help & Support** (opens the Help & Support page) and **Support My Work**. Both are
  accent-tinted with a round icon badge. They stay until you dismiss them. Each is remembered
  separately for the current install, so dismissing one never hides the other, and both come back
  after the next install or update, even one that keeps the same version number.
- **Settings → Appearance → Home menu → Show Support My Work card** keeps or removes the permanent
  Support My Work card. It doesn't affect the one-time cards. While the one-time Support My Work
  card is showing, the permanent one steps aside, so you never see two.
- Cards fade and collapse in and out (instantly with reduced motion).

### Fixes, connected motion, account logos and backgrounds
Root causes are in `docs/archive/PLAN-pr46-bug-fixes-motion-logos.md`.

- **Hub chevron:** taps work again; it was under Home's root, which took every touch. The
  chevron now sits above the tabs, and a tap or a drag opens and closes the hub. On Accounts it
  fades out and ignores touches.
- **System back:** it no longer stops working after using the transaction editor or an account.
  A modal that closed out of order left its back handler behind, and that handler swallowed
  back everywhere.
- **Nav bar:** now opaque, with a taller scrim, so list text no longer shows through the labels.
- **Screen motion:**
  - A screen enters in 300 ms and leaves in 200 ms. The screen behind scales down and dims
    instead of vanishing.
  - A card opening into a screen is driven only by the shared bounds, and its corners morph.
  - Predictive back scrubs all of it.
- **Opening an account:** the first frame already has the account's colour. The data arrives in
  one update, and the history list appears once the screen has landed (placeholders until then).
- **Account logos:**
  - 48 brands and 8 generic icons, with search and categories, plus your own image (Photo
    Picker, no permission needed).
  - 16 brand glyphs come from Simple Icons. The rest are initials (see `LOGO_LICENSES.md`).
    This replaces the earlier note that no bank or network logos are bundled.
- **Account backgrounds:** None, Solid, Gradient (presets or custom colours, plus an angle) or
  Image (with a dim slider), with a live preview. Text always reaches 4.5:1 contrast.
- **Settings > Appearance > Use account colours on transactions** (off by default): account
  chips take the account's colour and logo, and transfers blend From to To. The setting is read
  once for the whole app.
- **Database 131 to 132:** an additive migration with nullable columns, so existing accounts
  look the same. Old backups still import. Uploaded images aren't part of backups.

### UI polish, motion and micro-interactions
All motion uses the shared `IvyMotion` tokens (150/250/300 ms, M3 easings, springs). With
"Remove animations" on, every animation finishes at once or is skipped: Compose follows the
animator scale, and the stagger, count-up, pulse and confetti effects check `MotionPreferences`.
See `docs/archive/PLAN-pr46-bug-fixes-motion-logos.md` for the decisions behind each item.

- **Foundations.** New tokens: stagger and a bouncy spring. `MotionPreferences` is observable
  state. Haptics gain success and error. New `AnimatedAmountText` and tabular figures for all
  amount styles. `pressScale` now presses to 0.97 and can lower an elevation while pressed.
- **Home layout.**
  - The bottom bar used to be painted over by the list. It now sits above it, with a gradient
    scrim and bottom padding so the last row clears the bar and the + button.
  - The bar and + hide while scrolling down and come back on scroll-up. They never hide with
    TalkBack on.
  - The + shows "Add" during the first session only.
  - Days with no income or expense collapse to one line. Day totals are signed and tinted
    (income, expense or grey).
  - Untitled rows show the category, or else the time.
  - Amounts are right-aligned with a smaller currency.
  - Cashflow is a chip that opens Reports. The month pill has its own caret.
- **Home motion.**
  - The balance counts to new values. Tap switches compact/exact. Long-press, or the TalkBack
    action, opens Balance details. An eye button toggles the saved hide-balance setting.
  - Income and expense count up.
  - On month change, rows slide in from the side you moved to.
  - On first load, rows enter in a stagger.
  - Swipe a row right to edit or left to delete with Undo. Both are also TalkBack actions.
  - Nav icons bounce when selected.
- **Transitions.** After you edit a transaction, its row glows once when you return to the list.
- **Add/Edit.**
  - The converted-amount line shows only when the currencies differ.
  - One style for the selected account chip: colour fill plus a check.
  - The sheet has a drag handle.
  - Transfers keep category and tags under "More". A From/To swap button turns half a turn,
    and "To" is highlighted when it's the next thing to pick.
  - Save gives a haptic and a progress state.
- **Quick access.**
  - Tiles press, tick and enter in a diagonal wave.
  - A due-count badge on Planned Payments.
  - The savings bar fills in. Confetti plays once when a goal is reached.
  - A "most frequent category this month" insight.
  - The GitHub card shows an open arrow, with the URL on one line.
  - The Support heart beats once.
  - Search highlights the query in results.
- **Appearance.**
  - The preview stays pinned while the controls scroll.
  - Colour changes sweep through the preview in a wave.
  - The theme switch has a sliding thumb, an icon per mode, and an AMOLED hint.
  - The preset row shows a peek of the next preset with an edge fade, and a fixed label height.
  - Section Reset fades in and out.
  - "Due soon" in the preview has a warning icon, so it isn't shown by colour alone.
  - Reset all asks for confirmation in a summary sheet.
  - A "Saved on this device" indicator.
- **Performance.**
  - Keys and contentType on every Home list item.
  - Every new composable is skippable (checked in the Compose compiler reports).
  - Animated values are read in the layout or draw phase.
  - A baseline profile is compiled into release builds (R8 and resource shrinking unchanged).
- **Skipped, and why.**
  - Pull-to-refresh: pulling down on Home opens Quick access, and data reloads after every change.
  - FAB morphing into a sheet: the radial add menu and its swipe shortcuts stay.
  - Amount as the hero of the edit screen, and a segmented type switch: both are redesigns of
    the legacy sheet.
  - Sparkline, circular-reveal sweep, transfer-icon flip, Macrobenchmark module: low value for
    their cost.
  - A save checkmark: it would mean delaying navigation in the ViewModel.
  - Not profiled on a device: there was no emulator, so frame-time targets are unmeasured and
    the baseline profile is hand-written, not generated.

### Support my work
- New **Settings → Support my work** screen: Ko-fi, UPI (`SimplyFahim@sbi`) with a QR code
  generated on the device, Copy UPI ID, Open UPI app (chooser when several are installed, clear
  message when none is), and Share/Save QR. No amount is pre-filled and no payment is ever
  reported as made.
- Project links are kept separate from payment options: Fern Wallet's own GitHub repository,
  the developer's website and GitHub profile. The old QuantumMPV links are gone.

### Backups
- Importing a backup is now all-or-nothing: the file is checked first, then every row is saved in
  one database transaction, so a failure part-way can no longer leave a half-imported wallet.
- Before an import, a copy of the current wallet is saved; **Undo import** on the result screen
  puts everything back exactly as it was.
- Clear messages when a file isn't a backup, is damaged, is too large, or comes from a newer app
  version, instead of "0 imported".
- Backups are read in memory with size limits and never extracted to disk (no path traversal or
  zip bombs). Backup files now carry a format version; older backups still import.
- Exporting a backup no longer wipes the app's whole cache folder, and is a consistent snapshot.
- A backup without settings no longer deletes the current settings (e.g. base currency).
- Accounts, categories and tags no longer show stale cached data right after an import.
- Restoring keeps account and category identity: records with the same id are the same record, and
  a same-name account or category is merged only when it is the one-and-only match (same type and
  currency for accounts). Two "Savings" accounts in a backup stay two accounts. Ids are remapped
  only in the fields that reference them, so a UUID typed in a note is left alone. A backup whose
  transactions point at an account that can't be restored is refused before anything is changed.

### Identity
- Renamed to **Fern Wallet** with the wallet-and-leaf logo, a GitHub wordmark, and four selectable
  app icons (Settings → App icon: Fern, Mono, Graphite, Midnight) with Material You themed-icon support.
- New application ID `dev.fern.wallet`; installs alongside Ivy Wallet (see `docs/Package-Identity.md`).
- Project links (GitHub, issues, releases, contributors, privacy, license) point to this repository.
  Ivy Wallet is credited under **Settings → Attributions**.

### Credit cards
- New **Cards** section in Accounts. A card is an account of type credit card: purchases are expenses on it,
  refunds are income, and bill payments are transfers (not expenses). The card's balance is −outstanding.
- Card details screen with outstanding, available credit and limit used, the current and past statements
  (calculated from your transactions; you can enter the bank's own figures), a pay-bill flow, and the option
  to close a card without losing its history.
- Due-date reminders (a few days before and on the due date), which are cleared once the bill is paid.
- Entering a bank due date earlier than the statement date is refused: the form stays open and the due-date
  field shows the error. If only one date is entered, the other is derived from the card's rules first. A
  saved override that is already invalid can still be edited or cleared.
- The statement screen compares the bank's total due with Fern Wallet's calculated balance at closing and says
  **Matched** or how much higher or lower the bank figure is. Later payments don't change it; correcting a
  transaction in the period does. It is information only and never adds a transaction.
- `docs/Credit-Cards.md`: the reminder section now describes how unpaid statements are checked.
- Bank and card picker built from official RBI and issuer sources (`docs/Card-Catalogue.md`). Cards use a
  generic Fern illustration; no bank or network logos are bundled.
- Database 130 → 131 is an additive migration; backups include card data, and older backups still import.

### CSV import
- **Review before importing:** the manual CSV import now shows what it found before saving anything.
  You see how many rows are accepted and rejected (with the CSV line and the reason), which accounts
  and categories would be created, and both amounts and currencies for transfers. Untick rows to
  leave them out, go back to change the column mapping (the preview is rebuilt), or cancel without
  touching your wallet. Rows that look like an existing transaction, or like another row of the file,
  are flagged but still your call.
- **Transfers:** the debit now comes from the Amount column and the credit from To Amount. A blank To
  Amount reuses the amount only when both accounts have the same currency; otherwise the row is rejected.
  Transfers to the same account, or with an invalid To Amount, are rejected too.
- **All or nothing:** the selected rows and the accounts and categories they need are saved in one
  database transaction. If saving fails, nothing is kept and you can try again. The result screen
  reports what was actually saved.

### Fixes
- Amount shortening: `999,999` showed `1000.00k` (now `1m`), small amounts showed `500.0`/scientific notation,
  the decimal separator ignored the locale.
- Monthly period with a start day of 29–31 picked the wrong month in shorter months (e.g. start day 31 on Feb 28),
  and "today" used UTC instead of local time around midnight. The last second of custom periods is now included.
- Accounts: the right-hand total was labelled "Total Balance (excluded)" but shows the total **including**
  excluded accounts; relabelled "Total incl. excluded".
- Importing a backup no longer silently turns off an enabled app lock.
- Opening links no longer crashes when no browser is installed.

### Privacy & security
- Removed Firebase Crashlytics and the Firestore poll (they sent data to upstream's Firebase project).
- Removed unused permissions: location, storage, `SET_ALARM`, `DISABLE_KEYGUARD`. Cleartext HTTP disabled.
- Release builds are signed only from CI secrets; the release workflow refuses debug-signed builds.

### Design
- Calmer, higher-contrast summary cards (no gradients or colored glow), compact transaction cards,
  dedicated transfer color, accessible income-green for text, one primary color for the FAB on every tab.
- Less spring overshoot, and animations become near-instant when "Remove animations" is enabled.
- Settings: new **About Fern Wallet** and **Support the developer** sections; removed Ivy's Telegram,
  Google Play rating and community links.

### CI / releases
- New `ci.yml` (wrapper validation, build, unit + screenshot tests, detekt, lint) with read-only permissions
  and actions pinned to commit SHAs. New tag-driven `release.yml` producing signed, verified draft releases
  with checksums; manual `prepare_release.yml` replaces the weekly auto-release and Google Play/Telegram uploads.
