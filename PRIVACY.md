# Privacy

Fern Wallet is an offline money manager. It connects to the internet only when you ask it to import an account logo from a
website (see "One network feature" below); nothing else in the app uses the network. This page describes what the app does
with your data as of the current source code in this repository.

## Data stored on your device

Accounts (including credit-card details: only the last four digits, never the full card number, CVV or expiry), transactions, categories, budgets, planned payments, loans, tags and settings are stored locally
in an app-private SQLite database and preferences. Your last searches and the report filters you save are kept in the preferences only: they are not in backups and "Delete all data" removes them. Android backup is disabled (`allowBackup="false"`), so
this data is not copied to Google Drive by the system. Backups are only created when you choose
**Settings → Backup data** (saved wherever you pick) or when you turn on **Settings → Automatic backups**
(saved in the folder you pick, on the schedule you pick). They include your accounts, transactions, exchange rates, settings
and account images. Fern never sends a backup anywhere; if another app syncs your folder, that app does.

> CSV exports are **not encrypted**. Backups are plain ZIP files unless you protect them with a password (optional, AES-256).
> A forgotten password cannot be recovered. For automatic encrypted backups the password is kept on this device, protected by
> the Android Keystore, only if you agree. Store and share backup files carefully; turn the password on if the folder is synced.
> Details: [docs/BACKUP_FORMAT.md](docs/BACKUP_FORMAT.md).

## One network feature: importing a logo from a website

Fern requests Android's `INTERNET` permission for one thing: **Account logo (or card background) → Import from URL**.

- It runs only after you type or paste an address and tap **Fetch**. Never while typing, browsing the bank list, opening an
  account or starting the app. There is no refresh, schedule, background job, analytics or telemetry.
- It looks at the website you named (a domain, an https page or a direct image address): its icons, web app manifest,
  structured-data logo and a few images, over https on the standard port with a valid certificate, no cookies and no
  referrer. **Consent is for one exact host name**: the address you entered is contacted; any other host (an image on
  a CDN, a sibling or sub-domain, another tenant of a shared domain such as `github.io`, or a redirect to another
  domain) is listed first and contacted only after you tap Allow for that host. The one equivalence is a leading
  `www.` (`example.com` and `www.example.com` are the same host). Addresses that are not public (localhost, private,
  link-local or reserved ranges) and redirects to them are refused, redirects are limited to 3, and every redirect,
  manifest and image address is checked again. Pages are limited to 1 MB, each image to 3 MB, one import to 15 MB,
  and one import to 60 seconds: if time runs out while images load, the ones already found are shown.
- **The website you name, and any host you allow, see your IP address** and a request from "FernWallet", as with any
  browser visit. Use another network or a VPN if that matters to you. A proxy configured on the phone is not used for
  this feature (it would resolve names itself and skip the address check).
- No other part of the app uses the network. Account images, logos and backgrounds load from files only: the app's
  image loader refuses every connection, and a test fails the build if other code uses a network API.
- Only the single image you confirm is saved, decoded and re-encoded (metadata removed) in the app's private storage, like an
  image picked from your device. It then works offline, survives restarts and updates, and is part of backups.
  Two different things are held while the sheet is open, and neither is ever written to storage:
  - **What you typed.** The address stays in the text field of the open sheet, so you can correct or reuse it after an
    error, a cancel or "Search again". It is plain text in memory, and it goes when the sheet closes. It is not saved
    with the account, in backups or in the app's settings.
  - **What came from the network** (the importer's copy of the address, the pages and the candidate images). It is
    discarded at once when a search fails, finds nothing or is cancelled before it found anything, and when you tap
    **Search again** or **Fetch** again, or close the sheet (Back, a tap outside it, or using an image). While you are
    already looking at results and then allow another host or try one again, **cancelling or a failure keeps the
    earlier results, what was downloaded for them and the host's unfinished downloads in memory**, so you can still
    choose among them and the same button resumes where it stopped. Trying a host again asks only that host (for an
    image that was redirected, the host it was sent to), a few times at most, with the same size and time limits and
    only after you tap; a retry that has used up its attempts disappears from the sheet. If the app is closed or killed, memory is gone.
- Removing or replacing the logo works as for any custom image.

- **Exchange rates** are the ones you enter (Settings → Exchange rates). Rates that versions before
  2026-12 downloaded stay on your device, marked "Update date unknown", until you edit or delete them.
- **What's new** (Settings → Releases) shows the changelog built into the app.
- **Contributors** are credited on the Attributions screen; the full list is on GitHub, which opens in
  your browser only if you tap it.

Links you tap (GitHub, Telegram, the developer's website, UPI) open in other apps you choose, such as your
browser; Fern Wallet itself doesn't load them and does not see what happens there.
The Support My Work screen's UPI QR code is generated on the device; nothing about it is sent anywhere.
Fern Wallet has no "rate us" card and no Google Play library, so it never opens Google's in-app review dialog.

## Two builds, one app

The APK from GitHub or F-Droid (the `foss` build) and the bundle on Google Play (the `play` build) are the same
app: same package name, same data format, the same single network feature. Neither contains a Google Play Services,
Play Core or Firebase library; the build fails if one is added to the `foss` build. They can be signed by different
keys depending on where you get them, and Android only updates an app in place when the key is the same. To move
between stores, back up, check the confirmation (images can be left out, and some settings are never in a backup), then
uninstall, install the other build and import; see
[docs/STORE_DISTRIBUTION.md](docs/STORE_DISTRIBUTION.md#updating-between-channels) before you uninstall.

## No analytics, ads or tracking

Fern Wallet contains no analytics, advertising, crash-reporting or tracking SDKs. (The upstream Ivy Wallet
Firebase Crashlytics and Firestore integrations were removed.)

## What can be visible outside the app

- **Notifications:** credit-card and planned-payment reminders include the card or payment name and the amount due.
  On the lock screen they show only "A card payment is due" or "A planned payment is due", and while the app lock is
  on, everywhere. The "Mark paid" and "Skip" buttons open Fern Wallet, so the app lock applies before they act.
- **Balance widget:** shows your balance, income and expense on the home screen unless the app lock is on.
- Screenshots and screen recording of the app are allowed unless you turn on **Block screenshots** in Settings.

## Permissions

Notifications (optional reminders), boot completed and wake lock
and foreground service (scheduling reminders and widget updates via WorkManager), biometric/fingerprint (optional app lock), vibrate,
and internet (only the one-time logo import above).
Fern Wallet does not request network state, location, contacts, or storage permissions.

## Contact

Questions: open an issue at https://github.com/SimplyFahimOfficial/Fern-wallet/issues.
