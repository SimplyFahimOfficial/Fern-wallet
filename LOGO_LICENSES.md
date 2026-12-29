# Logo licences

Account logos come from two sources. Nothing was drawn or recreated by hand.

- **Brand glyphs:** [Simple Icons](https://simpleicons.org) 16.36.0. The icon data is released under
  CC0 1.0. Each mark is a trademark of its owner and is shown only to identify the user's own
  account (nominative use), with no endorsement implied.
- **Generic icons:** [Material Symbols](https://fonts.google.com/icons) (Rounded, filled, weight 500), Apache License 2.0,
  checked in as vector drawables (`ic_logo_*`, see `ICON_LICENSES.md`). Before PR-10 they were Material Icons from
  the `material-icons-extended` dependency, which the app no longer has.

A Simple Icons glyph is used only if its entry in `simple-icons.json` has no `guidelines` and
no `license` field, and its `source` isn't a brand-guidelines or marketing page.
Every other brand is shown as a pictogram of its kind (a bank, a wallet, a card ...) on its brand colour, and no artwork is bundled for it. Initials are no longer generated for a brand (the account's own initials stay an option of the picker).

## Builds without brand logos (F-Droid)

The artwork below, the Revolut account icon and the other apps' logos on the import screen are trademarks. They live in
`app/src/brandLogos/res`. The F-Droid recipe deletes that folder, and those builds show the neutral drawables of the
same names in `shared/ui/core`. Every other build includes the logos.

## Bundled brand glyphs

| Brand | File | From | Upstream source | Licence |
|---|---|---|---|---|
| HDFC Bank | `app/src/brandLogos/res/drawable/logo_hdfcbank.xml` | Simple Icons 16.36.0, `hdfcbank.svg` | <https://www.hdfcsales.com> | CC0 1.0 (icon data); trademark of its owner |
| ICICI Bank | `app/src/brandLogos/res/drawable/logo_icicibank.xml` | Simple Icons 16.36.0, `icicibank.svg` | <https://www.icicibank.com/ms/aboutus/annual-reports/2022-23/icici/assets/images/home-page/logo.svg> | CC0 1.0 (icon data); trademark of its owner |
| Axis Bank | `app/src/brandLogos/res/drawable/logo_axisbank.xml` | Simple Icons 16.36.0, `axisbank.svg` | <https://www.axisbank.com/shareholders-corner/shareholders-information/annual-reports> | CC0 1.0 (icon data); trademark of its owner |
| Fi | `app/src/brandLogos/res/drawable/logo_fi.xml` | Simple Icons 16.36.0, `fi.svg` | <https://fi.money> | CC0 1.0 (icon data); trademark of its owner |
| Google Pay | `app/src/brandLogos/res/drawable/logo_googlepay.xml` | Simple Icons 16.36.0, `googlepay.svg` | <https://pay.google.com/intl/en_us/about/> | CC0 1.0 (icon data); trademark of its owner |
| PhonePe | `app/src/brandLogos/res/drawable/logo_phonepe.xml` | Simple Icons 16.36.0, `phonepe.svg` | <https://www.phonepe.com/press/> | CC0 1.0 (icon data); trademark of its owner |
| Paytm | `app/src/brandLogos/res/drawable/logo_paytm.xml` | Simple Icons 16.36.0, `paytm.svg` | <https://paytm.com> | CC0 1.0 (icon data); trademark of its owner |
| Zerodha | `app/src/brandLogos/res/drawable/logo_zerodha.xml` | Simple Icons 16.36.0, `zerodha.svg` | <https://zerodha.com> | CC0 1.0 (icon data); trademark of its owner |
| Visa | `app/src/brandLogos/res/drawable/logo_visa.xml` | Simple Icons 16.36.0, `visa.svg` | <https://merchantsignageeu.visa.com/product.asp?dptID=696> | CC0 1.0 (icon data); trademark of its owner |
| American Express | `app/src/brandLogos/res/drawable/logo_americanexpress.xml` | Simple Icons 16.36.0, `americanexpress.svg` | <https://commons.wikimedia.org/wiki/File:American_Express_logo_(2018).svg> | CC0 1.0 (icon data); trademark of its owner |
| Diners Club | `app/src/brandLogos/res/drawable/logo_dinersclub.xml` | Simple Icons 16.36.0, `dinersclub.svg` | <https://www.dinersclub.com/about-us/press> | CC0 1.0 (icon data); trademark of its owner |
| Chase | `app/src/brandLogos/res/drawable/logo_chase.xml` | Simple Icons 16.36.0, `chase.svg` | <https://commons.wikimedia.org/wiki/File:Chase_logo_2007.svg> | CC0 1.0 (icon data); trademark of its owner |
| Bank of America | `app/src/brandLogos/res/drawable/logo_bankofamerica.xml` | Simple Icons 16.36.0, `bankofamerica.svg` | <https://www.bankofamerica.com> | CC0 1.0 (icon data); trademark of its owner |
| Cash App | `app/src/brandLogos/res/drawable/logo_cashapp.xml` | Simple Icons 16.36.0, `cashapp.svg` | <https://cash.app/press> | CC0 1.0 (icon data); trademark of its owner |
| Bitcoin | `app/src/brandLogos/res/drawable/logo_bitcoin.xml` | Simple Icons 16.36.0, `bitcoin.svg` | <https://bitcoin.org> | CC0 1.0 (icon data); trademark of its owner |
| Ethereum | `app/src/brandLogos/res/drawable/logo_ethereum.xml` | Simple Icons 16.36.0, `ethereum.svg` | <https://ethereum.org/en/assets/> | CC0 1.0 (icon data); trademark of its owner |

## Shown as a pictogram of its kind (no artwork bundled)

| Brand | Why |
|---|---|
| SBI | not in Simple Icons |
| Kotak Mahindra Bank | not in Simple Icons |
| IDFC FIRST Bank | not in Simple Icons |
| IndusInd Bank | not in Simple Icons |
| Yes Bank | not in Simple Icons |
| Canara Bank | not in Simple Icons |
| Punjab National Bank | not in Simple Icons |
| Bank of Baroda | not in Simple Icons |
| Union Bank of India | not in Simple Icons |
| Bank of India | not in Simple Icons |
| IDBI Bank | not in Simple Icons |
| Federal Bank | not in Simple Icons |
| AU Small Finance Bank | not in Simple Icons |
| slice | not in Simple Icons |
| Jupiter | not in Simple Icons |
| UPI | not in Simple Icons |
| BHIM | not in Simple Icons |
| Amazon Pay | not in Simple Icons |
| CRED | not in Simple Icons |
| MobiKwik | not in Simple Icons |
| Freecharge | not in Simple Icons |
| Groww | not in Simple Icons |
| Upstox | not in Simple Icons |
| Mastercard | brand guidelines restrict use: <https://www.mastercard.com/brandcenter/us/en/brand-requirements/mastercard.html> |
| RuPay | not in Simple Icons |
| PayPal | brand guidelines restrict use: <https://newsroom.paypal-corp.com/media-resources> |
| Apple Pay | source is a brand/marketing page: <https://developer.apple.com/apple-pay/marketing> |
| Wise | brand guidelines restrict use: <https://wise.design/foundations/logo> |
| Revolut | source is a brand/marketing page: <https://developer.revolut.com/docs/resources/marketing-assets-guidelines/marketing-guidelines> |
| Citi | not in Simple Icons |
| HSBC | brand guidelines restrict use: <https://www.hsbc.com/terms-and-conditions> |
| Venmo | brand guidelines restrict use: <https://venmo.com/about/brand> |

## The worldwide bank catalogue and what artwork it has

Catalogue entries: 507. Real artwork: 16 single-colour glyphs, 0 original-colour logos. Pictograms: 491.

The catalogue (`BankTable.kt` and the first registry in `LogoCatalog.kt`) is a list of 507 banks, digital banks,
wallets and payment services, card issuers and networks, pay-later services, brokers and crypto exchanges in 61
countries. An entry in the list is not a logo: **491 of them show the pictogram of their kind** (Material Symbols,
Apache 2.0) on a badge colour. The 16 glyphs are the Simple Icons brand marks bundled before this audit (table above);
they are tinted to one colour, and their owners' grants are not verified. **No original-colour logo is bundled.**

`LogoArt.Original` draws an owner's artwork in its own colours, untinted, on white; the code and its test
(`OriginalLogoTest`) are in place, and a logo can use it as soon as a `licensed` row names the page that grants it.
`scripts/logos/bank_logo_audit.tsv` has one row per entry (generator `scripts/logos/bank_logo_audit.py`, checks in
`scripts/ci/tests/test_bank_logo_audit.py`, which also fail on any original-colour logo without such a row).

### What was checked, and what it found

A logo ships only where its owner grants that use. A drawing under an open licence (Simple Icons is CC0, Wikimedia
Commons marks many logos public domain) is not a grant: the trademark stays the owner's, and Commons says as much on
those pages. Silence in Simple Icons is not a grant either, as Apple's terms and Coinbase's below show.

| Verdict | Entries | What it means |
|---|---|---|
| `glyph-existing` | 16 | bundled before; Simple Icons records no guidelines; owner grant not verified; unchanged |
| `owner-forbids` | 6 | the owner's page was read and does not allow it (below) |
| `press-kit-no-grant` | 2 | the owner publishes the logo to the press and states no other terms (RBL Bank, slice) |
| `simple-icons-no-grant` | 33 | Simple Icons draws it; no owner grant was read |
| `no-brand-page-found` | 21 | the owner's homepage was scanned: no brand or logo-use page is linked (a scan of links, not a reading of its terms) |
| `owner-page-unreachable` | 7 | the owner's site refused or did not answer; unverified |
| `not-audited` | 422 | nothing was read for this owner; a pictogram because no grant is known |

The six findings, from the owners' own pages (read 2026-12-21):

- **UPI, BHIM, RuPay (NPCI).** The BHIM UPI brand guidelines (updated 2024-09-25) say no part of the mnemonics or
  artwork may be reproduced without written permission. The RuPay brand-mark PDF refused the download (403), so that row
  rests on NPCI's shared rule.
- **Pix (Banco Central do Brasil).** The brand manual v1.6 (2025-05-14) says the central bank may license the mark to
  Pix participants; an app that is not a participant has no licence.
- **Coinbase.** Its press page bars use of Coinbase marks for personal or commercial use.
- **Wise.** Its intellectual-property page says any use not specifically permitted is prohibited, and nothing permits an
  app to show its branding.

Open-licence logo repositories found on GitHub were not used: they are collections of other owners' trademarks under the
collector's licence (one is CC BY-NC, one covers Iranian banks, none is the owner's grant).

To add a logo: get the owner's permission for an app that identifies the user's own account at that institution (in
writing, or a public page that says so), put the page in the row, add the artwork as `LogoArt.Original`, and the test
here and `OriginalLogoTest` keep the rest honest.

## Generic icons

Cash (`Payments`), Wallet (`AccountBalanceWallet`), Bank (`AccountBalance`), Card (`Payment`),
Credit card (`CreditCard`), Piggy bank (`Savings`), Savings (`Toll`) and Investment (`ShowChart`)
come from Material Icons, Apache License 2.0.

Before a store release, the app's owner should review this list and each brand's current
rules. The import script re-checks the Simple Icons data each time it runs.
