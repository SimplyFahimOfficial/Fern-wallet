<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/branding/wordmark-dark.png">
  <img src="docs/branding/wordmark-light.png" width="380" alt="Fern Wallet">
</picture>

**A calm, open-source money manager for Android.**<br>
Accounts, budgets, credit cards and reports. No ads, no account, your data stays on your phone.

[![Platform: Android 9.0+](https://img.shields.io/badge/Android-9.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#-download)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/SimplyFahimOfficial/Fern-wallet?include_prereleases&style=for-the-badge&logo=github&label=Release)](https://github.com/SimplyFahimOfficial/Fern-wallet/releases)
[![GitHub stars](https://img.shields.io/github/stars/SimplyFahimOfficial/Fern-wallet?style=for-the-badge&logo=github)](https://github.com/SimplyFahimOfficial/Fern-wallet/stargazers)
[![Website](https://img.shields.io/badge/Website-Fern_Wallet-13876A?style=for-the-badge&logo=googlechrome&logoColor=white)](https://simplyfahim.pages.dev/fernwallet)
[![Report a bug](https://img.shields.io/badge/Report-a_bug-C62828?style=for-the-badge&logo=github&logoColor=white)](https://github.com/SimplyFahimOfficial/Fern-wallet/issues/new/choose)
[![Join the Fern Wallet Telegram group](https://img.shields.io/badge/Join_the-Telegram_group-26A5E4?style=for-the-badge&logo=telegram&logoColor=white)](https://t.me/Fernwallet)

[Features](#-features) · [Links](#-links) · [Download](#-download) · [Build](#-build-from-source) · [Credits](#-credits) · [Contact](#-contact) · [Support](#-support-the-project)

</div>

---

## ✨ Features

- 💼 **Accounts and transactions.** Multiple accounts with their own currency, color and icon. Income, expenses and transfers with categories, tags and notes.
- 📅 **Flexible periods.** Monthly overview with a custom month start day, custom ranges, "last N days/weeks/months" and all time.
- 💳 **Credit cards.** Limits and available credit, calculated statements and due dates, bill payments as transfers, due-date reminders and a catalogue of Indian banks and cards ([docs](docs/Credit-Cards.md)).
- 🎯 **Plan ahead.** One-time and recurring planned payments, budgets, loans and a savings goal.
- 📊 **Insights.** Reports, pie-chart statistics and search.
- 💱 **Multi-currency.** Exchange rates you set yourself, with the date you last changed each one.
- ✈️ **Offline by design.** No sync, accounts, analytics or background network access. The only network feature is an optional one-time logo import you start yourself; your data never leaves the device unless you export it.
- 🔄 **Your data, portable.** Backup and restore to a ZIP file with account images and settings, optionally password protected (AES-256), automatic backups to a folder you choose, plus CSV import from Ivy Wallet, Money Manager, Wallet by BudgetBakers, Spendee, Monefy, 1Money, BlueCoins, KTW Money Manager, Fortune City and Financisto.
- 🧩 **Quick access.** Home-screen widgets, app shortcuts and a Quick Settings tile.
- 🔒 **Privacy.** App lock with biometrics or device credential, hide balances, and no analytics or crash reporting.
- 🎨 **Appearance.** System, light, dark and AMOLED themes, color presets or your own colors for light and dark, and four app icons (Fern, Mono, Graphite, Midnight).

## 📸 Screenshots

<div align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="32%" alt="Fern Wallet: your money, made simple">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="32%" alt="What came in, what went out: balance, income, expenses and cashflow">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="32%" alt="All your accounts in one clear picture">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="32%" alt="Quick actions: add income, expense, transfer or planned payment">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="32%" alt="Track every rupee: the expense editor">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="32%" alt="Money in, money out: one account's transactions">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="32%" alt="Make it yours: themes and colour presets">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="32%" alt="Your timeline: choose a month or any date range">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/9.png" width="32%" alt="Open source: the Help and Support screen">
</div>

## 🔗 Links

<div align="center">

<a href="https://t.me/Fernwallet"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/support/telegram-card-dark.svg"><img src="docs/assets/support/telegram-card-light.svg" width="100%" alt="Join the Fern Wallet Telegram group: get updates, ask for help and share feedback. Opens t.me/Fernwallet"></picture></a>

<a href="https://simplyfahim.pages.dev/pay-options"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/support/support-card-dark.svg"><img src="docs/assets/support/support-card-light.svg" width="100%" alt="Support my work: see all the ways to send a tip. Opens simplyfahim.pages.dev/pay-options"></picture></a>

<a href="https://simplyfahim.pages.dev/contactme"><picture><source media="(prefers-color-scheme: dark)" srcset="docs/assets/support/contact-card-dark.svg"><img src="docs/assets/support/contact-card-light.svg" width="100%" alt="Contact me: email and social links. Opens simplyfahim.pages.dev/contactme"></picture></a>

</div>

## 📥 Download

Signed builds are published on [GitHub Releases](https://github.com/SimplyFahimOfficial/Fern-wallet/releases) with an APK, an AAB and a build-provenance attestation. Install `FernWallet-v<version>-foss.apk`; the AAB is only for Google Play. Fern Wallet needs Android 9.0 (API 28) or newer and is not on Google Play or F-Droid yet.

Verify a download:

```bash
sha256sum FernWallet-v<version>-foss.apk   # compare with the SHA-256 shown on the release page
gh attestation verify FernWallet-v<version>-foss.apk --repo SimplyFahimOfficial/Fern-wallet
```

> [!NOTE]
> **Coming from Ivy Wallet?** Fern Wallet uses its own app ID (`dev.fern.wallet`), so it installs next to Ivy Wallet and starts empty. Export with **Settings → Backup data** in Ivy Wallet, then use **Settings → Import data** in Fern Wallet. See [docs/Package-Identity.md](docs/Package-Identity.md).

## 🔨 Build from source

**Requirements:** JDK 21 (the build targets Java 17 bytecode) and Android SDK platform 37. The Gradle wrapper downloads Gradle 9.9.4.

```bash
git clone https://github.com/SimplyFahimOfficial/Fern-wallet.git
cd Fern-wallet

./gradlew :app:assembleFossDebug # app/build/outputs/apk/foss/debug/app-foss-debug.apk
./gradlew testDebugUnitTest      # unit tests and Paparazzi rendering
./gradlew detekt lintRelease     # static analysis and Android lint
```

| Build type | App ID | Signing | Use |
|---|---|---|---|
| `debug` | `dev.fern.wallet.debug` | public debug key | development |
| `demo` | `dev.fern.wallet.demo` | public debug key | minified test build, never distribute |
| `release` | `dev.fern.wallet` | `SIGNING_*` environment variables; unsigned when they are not set | published builds |
| `benchmarkRelease`, `nonMinifiedRelease` | `dev.fern.wallet.benchmark` | public debug key | benchmarks and baseline profile generation ([docs/PERFORMANCE.md](docs/PERFORMANCE.md)); they contain a data-seeding entry point, never distribute |

Every build type comes in two distribution flavors that share the application ID and all code (and the key that signs them here): `foss` (the APK of GitHub and F-Droid, `:app:assembleFossRelease`) and `play` (the bundle for Google Play, `:app:bundlePlayRelease`). Neither contains a proprietary Google library, and the build fails if one gets in. Both request the `INTERNET` permission for one thing only, the user-started one-time logo import ([PRIVACY.md](PRIVACY.md)); the APK policy check fails any other permission. Details: [docs/STORE_DISTRIBUTION.md](docs/STORE_DISTRIBUTION.md).

Releases, CI and troubleshooting: [docs/RELEASE.md](docs/RELEASE.md), [docs/CI_CD.md](docs/CI_CD.md) and [docs/CI-Troubleshooting.md](docs/CI-Troubleshooting.md). Contributions are welcome; start with [CONTRIBUTING.md](CONTRIBUTING.md) and [docs/Guidelines.md](docs/Guidelines.md).

## 🧰 Tech stack

| Area | Technology |
|---|---|
| Language | Kotlin 2.4, Coroutines and Flow |
| UI | Jetpack Compose, Material 3, Glance widgets, a legacy in-house design system |
| Architecture | Multi-module (`feature/*`, `shared/*`, `widget/*`), Hilt, ArrowKt |
| Data | Room, DataStore, kotlinx.serialization |
| Background | WorkManager |
| Testing | JUnit, Kotest, MockK, Paparazzi |
| Tooling | Gradle 9.9 with convention plugins, AGP 9.5, Detekt, ktlint, compose-lints |

## 🙏 Credits

Fern Wallet is a fork of [**Ivy Wallet**](https://github.com/Ivy-Apps/ivy-wallet) by Ivy Apps Ltd and the [Ivy Wallet contributors](https://github.com/Ivy-Apps/ivy-wallet/graphs/contributors), which is no longer maintained upstream. Most of the code is theirs. The original design system is by Stefan Ilijev. Kotlin packages are `com.fernwallet.*` ([docs/Package-Identity.md](docs/Package-Identity.md)). Third-party libraries, fonts and icons are listed in the app under **Settings → Attributions**.

## 📄 License

Fern Wallet is free software under the [GNU General Public License v3.0](LICENSE), without any warranty. Security issues: [SECURITY.md](SECURITY.md). Privacy: [PRIVACY.md](PRIVACY.md).

## 📬 Contact

<div align="center">

<a href="https://instagram.com/SimplyFahimofficial"><img src="https://img.shields.io/badge/Instagram-@SimplyFahimofficial-E4405F?style=for-the-badge&logo=instagram&logoColor=white" alt="Instagram: @SimplyFahimofficial"></a>
<a href="mailto:SimplyFahim@tuta.io"><img src="https://img.shields.io/badge/Tuta_Mail-SimplyFahim@tuta.io-850122?style=for-the-badge&logo=tuta&logoColor=white" alt="Tuta Mail: SimplyFahim@tuta.io"></a>
<a href="mailto:simplyfahimofficial@gmail.com"><img src="https://img.shields.io/badge/Gmail-simplyfahimofficial@gmail.com-EA4335?style=for-the-badge&logo=gmail&logoColor=white" alt="Gmail: simplyfahimofficial@gmail.com"></a>
<br>
<a href="https://SimplyFahim.pages.dev"><img src="https://img.shields.io/badge/Website-SimplyFahim.pages.dev-111827?style=for-the-badge&logo=googlechrome&logoColor=white" alt="Website: SimplyFahim.pages.dev"></a>
<a href="https://github.com/SimplyFahimOfficial"><img src="https://img.shields.io/badge/GitHub-SimplyFahimOfficial-24292F?style=for-the-badge&logo=github&logoColor=white" alt="GitHub: SimplyFahimOfficial"></a>

</div>

---

<div align="center">

## 💚 Support the Project

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/support/banner-dark.svg">
  <img src="docs/assets/support/banner-light.svg" width="100%" alt="Support the Project: Fern Wallet">
</picture>

Fern Wallet is free and ad-free. If it helps you keep your money in order, a small donation keeps development going.

<table>
<tr>
<td align="center" valign="top">

<a href="https://simplyfahim.pages.dev/pay/"><img src="docs/assets/support/upi-qr.png" width="220" alt="UPI QR code to pay Md Fahim, UPI ID SimplyFahim@sbi. Tap to open UPI payment options."></a>

### 👆 **Tap the QR to open UPI payment options**

**Payee:** Md Fahim<br>
**UPI ID**

```
SimplyFahim@sbi
```

<a href="https://simplyfahim.pages.dev/pay/"><img src="https://img.shields.io/badge/Pay_with-UPI-009E3B?style=for-the-badge&logo=googlepay&logoColor=white" height="44" alt="Pay with UPI"></a>

<sub>You choose the amount. Check that your UPI app shows <b>Md Fahim</b> before you pay.</sub>

</td>
</tr>
</table>

**[More ways to pay → simplyfahim.pages.dev/pay-options](https://simplyfahim.pages.dev/pay-options)**

In the app, all of this is under **Settings → Help & Support**. Project page:
[simplyfahim.pages.dev/fernwallet](https://simplyfahim.pages.dev/fernwallet) ·
Contact the developer: [simplyfahim.pages.dev/contactme](https://simplyfahim.pages.dev/contactme)

</div>
