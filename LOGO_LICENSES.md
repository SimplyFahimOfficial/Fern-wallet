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

## Bundled brand glyphs

| Brand | File | From | Upstream source | Licence |
|---|---|---|---|---|
| HDFC Bank | `shared/ui/core/src/main/res/drawable/logo_hdfcbank.xml` | Simple Icons 16.36.0, `hdfcbank.svg` | <https://www.hdfcsales.com> | CC0 1.0 (icon data); trademark of its owner |
| ICICI Bank | `shared/ui/core/src/main/res/drawable/logo_icicibank.xml` | Simple Icons 16.36.0, `icicibank.svg` | <https://www.icicibank.com/ms/aboutus/annual-reports/2022-23/icici/assets/images/home-page/logo.svg> | CC0 1.0 (icon data); trademark of its owner |
| Axis Bank | `shared/ui/core/src/main/res/drawable/logo_axisbank.xml` | Simple Icons 16.36.0, `axisbank.svg` | <https://www.axisbank.com/shareholders-corner/shareholders-information/annual-reports> | CC0 1.0 (icon data); trademark of its owner |
| Fi | `shared/ui/core/src/main/res/drawable/logo_fi.xml` | Simple Icons 16.36.0, `fi.svg` | <https://fi.money> | CC0 1.0 (icon data); trademark of its owner |
| Google Pay | `shared/ui/core/src/main/res/drawable/logo_googlepay.xml` | Simple Icons 16.36.0, `googlepay.svg` | <https://pay.google.com/intl/en_us/about/> | CC0 1.0 (icon data); trademark of its owner |
| PhonePe | `shared/ui/core/src/main/res/drawable/logo_phonepe.xml` | Simple Icons 16.36.0, `phonepe.svg` | <https://www.phonepe.com/press/> | CC0 1.0 (icon data); trademark of its owner |
| Paytm | `shared/ui/core/src/main/res/drawable/logo_paytm.xml` | Simple Icons 16.36.0, `paytm.svg` | <https://paytm.com> | CC0 1.0 (icon data); trademark of its owner |
| Zerodha | `shared/ui/core/src/main/res/drawable/logo_zerodha.xml` | Simple Icons 16.36.0, `zerodha.svg` | <https://zerodha.com> | CC0 1.0 (icon data); trademark of its owner |
| Visa | `shared/ui/core/src/main/res/drawable/logo_visa.xml` | Simple Icons 16.36.0, `visa.svg` | <https://merchantsignageeu.visa.com/product.asp?dptID=696> | CC0 1.0 (icon data); trademark of its owner |
| American Express | `shared/ui/core/src/main/res/drawable/logo_americanexpress.xml` | Simple Icons 16.36.0, `americanexpress.svg` | <https://commons.wikimedia.org/wiki/File:American_Express_logo_(2018).svg> | CC0 1.0 (icon data); trademark of its owner |
| Diners Club | `shared/ui/core/src/main/res/drawable/logo_dinersclub.xml` | Simple Icons 16.36.0, `dinersclub.svg` | <https://www.dinersclub.com/about-us/press> | CC0 1.0 (icon data); trademark of its owner |
| Chase | `shared/ui/core/src/main/res/drawable/logo_chase.xml` | Simple Icons 16.36.0, `chase.svg` | <https://commons.wikimedia.org/wiki/File:Chase_logo_2007.svg> | CC0 1.0 (icon data); trademark of its owner |
| Bank of America | `shared/ui/core/src/main/res/drawable/logo_bankofamerica.xml` | Simple Icons 16.36.0, `bankofamerica.svg` | <https://www.bankofamerica.com> | CC0 1.0 (icon data); trademark of its owner |
| Cash App | `shared/ui/core/src/main/res/drawable/logo_cashapp.xml` | Simple Icons 16.36.0, `cashapp.svg` | <https://cash.app/press> | CC0 1.0 (icon data); trademark of its owner |
| Bitcoin | `shared/ui/core/src/main/res/drawable/logo_bitcoin.xml` | Simple Icons 16.36.0, `bitcoin.svg` | <https://bitcoin.org> | CC0 1.0 (icon data); trademark of its owner |
| Ethereum | `shared/ui/core/src/main/res/drawable/logo_ethereum.xml` | Simple Icons 16.36.0, `ethereum.svg` | <https://ethereum.org/en/assets/> | CC0 1.0 (icon data); trademark of its owner |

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

## The worldwide bank catalogue (no artwork bundled)

`shared/ui/core/src/main/java/com/fernwallet/ui/logo/BankTable.kt` lists 445 more banks, digital banks, wallets and
payment services, card issuers and networks, pay-later services, brokers and crypto exchanges in 61 countries, with
abbreviations and aliases for the search. **None of them has bundled artwork.** Each is its kind's Material Symbols
pictogram (Apache 2.0, as the generic icons) on a badge colour. Reasons, checked for the whole table:

- No bank in it publishes its logo under an open licence, and an owner's permission to show its logo is not a licence to
  redistribute, recolour or redraw it. The picker tints every glyph with one colour, so a brand's own multi-colour logo
  could not be shown as its owner draws it either way.
- A missing guideline is not permission (the Apple lesson above), so Simple Icons' silence about a brand is not used.
- The badge colours are approximate: taken from Simple Icons' colour data where the brand is listed and otherwise from
  the brand's public look. They were **not verified against each owner's brand guidelines**. A colour is a fact, not
  artwork, but the table does not claim to reproduce any brand's palette exactly.
- No remote logo service is used: nothing is fetched at run time and nothing tracks which bank is chosen.

To bundle a bank's real logo later, add it to the table above with the owner's licence or written permission recorded
here (page, date, what it allows), and check that it allows a one-colour tinted rendering.

## Generic icons

Cash (`Payments`), Wallet (`AccountBalanceWallet`), Bank (`AccountBalance`), Card (`Payment`),
Credit card (`CreditCard`), Piggy bank (`Savings`), Savings (`Toll`) and Investment (`ShowChart`)
come from Material Icons, Apache License 2.0.

Before a store release, the app's owner should review this list and each brand's current
rules. The import script re-checks the Simple Icons data each time it runs.
