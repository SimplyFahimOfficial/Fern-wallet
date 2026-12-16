# Privacy

Fern Wallet is an offline money manager: it never connects to the internet. This page describes what the app does with your data as
of the current source code in this repository.

## Data stored on your device

Accounts (including credit-card details: only the last four digits, never the full card number, CVV or expiry), transactions, categories, budgets, planned payments, loans, tags and settings are stored locally
in an app-private SQLite database and preferences. Your last searches and the report filters you save are kept in the preferences only: they are not in backups and "Delete all data" removes them. Android backup is disabled (`allowBackup="false"`), so
this data is not copied to Google Drive by the system. Backups are only created when you choose
**Settings → Backup data** (saved wherever you pick) or when you turn on **Settings → Automatic backups**
(saved in the folder you pick, on the schedule you pick). They include your accounts, transactions, exchange rates, settings
and account images. Fern never sends a backup anywhere: it has no network access; if another app syncs your folder, that app does.

> CSV exports are **not encrypted**. Backups are plain ZIP files unless you protect them with a password (optional, AES-256).
> A forgotten password cannot be recovered. For automatic encrypted backups the password is kept on this device, protected by
> the Android Keystore, only if you agree. Store and share backup files carefully; turn the password on if the folder is synced.
> Details: [docs/BACKUP_FORMAT.md](docs/BACKUP_FORMAT.md).

## No network access

Fern Wallet makes no network requests. It does not request Android's `INTERNET` permission, so the system
blocks any connection it might try to open; the release checks fail a build that requests it.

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
app: same package name, same data format, no network permission. Neither contains a Google Play Services,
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
and foreground service (scheduling reminders and widget updates via WorkManager), biometric/fingerprint (optional app lock), vibrate.
Fern Wallet does not request internet, network state, location, contacts, or storage permissions.

## Contact

Questions: open an issue at https://github.com/SimplyFahimOfficial/Fern-wallet/issues.
