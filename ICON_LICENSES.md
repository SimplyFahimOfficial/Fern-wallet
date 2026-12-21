# Icon licences

What the app's icons are, where they come from and under which terms. Logos are in [LOGO_LICENSES.md](LOGO_LICENSES.md).
This file records facts and open questions. It is not legal advice.

## Material Symbols (app chrome)

- Source: [Material Symbols](https://fonts.google.com/icons) (Google), Rounded style, weight 500, 24 dp.
- Licence: Apache License 2.0.
- Used as vector drawables (`ic_chrome_*` in `shared/ui/core/src/main/res/drawable`). See the ICO-01 notes in
  `docs/FERN_WALLET_MASTER_PLAN.md` for the list.

## Icon picker artwork (the `ic_vue_*` drawables)

**Status: resolved (ICO-02, ICO-04).** No Iconsax artwork is left in the app. The 305 original files keep their
names, because a category or account stores the name it was given (`docs/compat/icon-ids.txt`); only the vector data
changed. 111 icons were added, named `ic_vue_tabler_<Tabler name>` and added to that list.

- **History.** The files were Iconsax V1 icons ("vuesax"), added in the Ivy Wallet history (commit `a041a135e`).
  Iconsax's current terms forbid redistributing loose icon files and sublicensing
  ([licence](https://docs.iconsax.io/license-and-terms/license), read 2026-12-13), which a GPL-3.0 source
  repository does. They were replaced instead of being relicensed; Git history still holds the old files.
- **Sources** (one per file, listed below; regenerate with `scripts/icons/replace_picker_icons.py`, mapping,
  categories, search words and verdicts in `scripts/icons/picker_icons.tsv`). No file is generated text: there are
  no initials and no ticker placeholders. 416 files in total:
  - 414 [Tabler Icons](https://tabler.io/icons) 3.60.0 outline icons, MIT: 302 replace an original icon (the closest
    recognizable match, `docs/icon-picker/` shows each against the Iconsax original) and 111 are new. Tabler's own
    style is kept: strokes of width 2 with round caps and joins on a 24 grid, tinted like every picker icon.
  - 1 [Simple Icons](https://simpleicons.org) 16.36.0 glyph (CC0 1.0 data): the CSS logo, whose source is the
    CC0 CSS-Next `css.svg` (below).
  - 1 [cryptocurrency-icons](https://github.com/spothq/cryptocurrency-icons) 0.18.1 `svg/black` coin glyph (the
    package is CC0 1.0): Ethereum Classic, whose owner licenses its logo (below).
  - Considered and not needed: Font Awesome Free 7.3.1 and Devicon 2.18.0 (their licences cover the drawings, not the
    owners' trademark terms, which decide the logos below; Tabler has the pictograms and the licensed logos).
- **Per-asset check.** A logo is bundled only when both parts hold:
  1. *redistribution*: the artwork is under a licence that allows modified redistribution in a GPL-3.0 project
     (CC0, MIT, CC BY, or the owner's own grant), checked against the licence file or the owner's page; and
  2. *trademark*: the owner's published terms don't require the unmodified official asset, recolouring limits or
     permission. The picker tints every icon with a theme or category colour and draws it as an outline, so a logo
     whose owner allows only its official colours or files can't ship, even if the shape is offered on its own.
  Anything else is a *fallback*: a Tabler pictogram that says what the product does (a kanban board for Trello, a
  basketball for Dribbble, a video call camera for Zoom) stands in, and the row says why. A page that could not be
  retrieved (403, 404, 429, JavaScript-only) counts as unverified, so its logo is not bundled. The verdict of every
  row is in the table below and in `picker_icons.tsv`. The search still finds a fallback by its product name.
- **What was checked, 2026-12** (owner's pages read, quotes in the table). *Nothing is bundled because nothing was
  found to forbid it:* a missing licence, guideline or brand page is not permission, and the generator and
  `test_picker_icon_sources.py` refuse a logo whose evidence is not a grant.
  - *Licensed (5):* the Android robot ("can be reproduced and/or modified" with the line below), the HTML5 logo
    (CC BY 3.0), the CSS logo (CC0 1.0), the JavaScript logo (MIT) and the Ethereum Classic logo (CC BY 4.0, Media
    Kit licence file). Tabler's `brand-android`, `brand-html5` and `brand-javascript` are redrawings of the Android,
    HTML5 and JavaScript logos, which those licences allow. The CSS glyph is the CSS-Next logo itself (Simple Icons'
    `css` is that repository's `css.svg`; the old CSS3 shield that Tabler draws is a different logo and is not
    used); CSS-Next's guidelines allow changing its colours with enough contrast and scaling. The Ethereum Classic glyph
    is the cryptocurrency-icons single-colour version, credited as changed. These licences grant the artwork; the
    Ethereum Classic licence says it grants no trademark rights, and its owner does not ask for official files or
    colours.
  - *Fallback because the terms forbid it:* Apple (the logo needs a written licence, "no image of an apple"),
    Framer ("never outline the logo", "never apply color"), Augur ("don't recolor it", use the supplied files),
    The Graph (its brand page calls the images "free-to-use in community designs" but does not say a modified,
    single-colour, standalone logo may be redistributed), Sia (the foundation prohibits the logo in third-party projects), Avalanche (marks need written permission),
    Python ("ask first" for a derived version), Bootstrap, Dropbox, Facebook, Figma, Google, Google Drive, Google
    Play, Blogger, Messenger, Odnoklassniki, Polygon, WhatsApp, Snapchat (only the official ghost) and Twitch (official
    assets only), Cardano ("do not recolor the logo outside brand colors"), Trello, Spotify, Hedera, Chainlink, Slack.
  - *Fallback because no owner terms could be found or read* (each row names the page that was checked and what
    happened: 403, 404, 429, JavaScript-only, a redirect or a page without logo terms): Adobe (Behance, Illustrator,
    Photoshop, XD), Dribbble, PayPal, Windows, YouTube, Zoom, Xiaomi; Aave, Ankr, Civic, Dai and Maker, Dash, Decred
    (public domain for copyright only), Dent, Emercoin, Enjin, EOS, Ethereum (the diamond glyph is offered for
    download without terms), Harmony, ICON, IOST, Kyber, Nebulas, NEM, Ontology, Polkadot, Quant, Solana, Stacks,
    Stellar, TenX, Tether, Theta, TRON, VIBE, Wanchain, XRP, OKB, Binance Coin, USD Coin, Nexo; Monero (the press kit
    states no licence; the CC BY-SA 4.0 Simple Icons records for it could not be confirmed there).
  - *Fallback because no artwork exists* in an allowed source: UI8, Vuesax and 14 coins (Autonio, Binance USD,
    Celo, Celsius, Educare, FTX Token, HEX, Huobi Token, Ocean Protocol, PolySwarm, THORChain, Velas, Wing, Zel).
  - *A character, not a logo:* Bitcoin is the sign U+20BF, Litecoin the letter Ł, both as Tabler draws them; the
    Triangle is a plain triangle.
  - A fallback is a Tabler pictogram that says what the product does (a kanban board for Trello, a basketball for
    Dribbble, a selfie camera for Snapchat). The search still finds it by the product's name. Swapping one for the
    real logo needs only an owner's grant in the row's evidence and a generator run.
- **Required credits** (also on the Attributions screen):
  - Tabler Icons: MIT, Copyright (c) 2020-2026 Paweł Kuna, notice below.
  - Android robot: "The Android robot is reproduced or modified from work created and shared by Google and used
    according to terms described in the Creative Commons 3.0 Attribution License." (CC BY 3.0, <https://creativecommons.org/licenses/by/3.0/>)
  - HTML5 logo: by the W3C, [CC BY 3.0](https://www.w3.org/html/logo/).
  - JavaScript logo (<https://github.com/voodootikigod/logo.js>): MIT, notice below.
  - CSS logo: CC0 1.0 (<https://github.com/CSS-Next/logo.css>), no credit required; shown here as the licence evidence.
  - Ethereum Classic logo: Creative Commons Attribution 4.0 International
    (<https://github.com/ethereumclassic/Media_Kit/blob/master/LICENSE.md>), changed to a single colour and scaled.

  Tabler Icons' licence, as published with the package:

  ```text
  MIT License

  Copyright (c) 2020-2026 Paweł Kuna

  Permission is hereby granted, free of charge, to any person obtaining a copy
  of this software and associated documentation files (the "Software"), to deal
  in the Software without restriction, including without limitation the rights
  to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
  copies of the Software, and to permit persons to whom the Software is
  furnished to do so, subject to the following conditions:

  The above copyright notice and this permission notice shall be included in all
  copies or substantial portions of the Software.

  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
  IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
  FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
  AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
  LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
  OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
  SOFTWARE.
  ```

  The JavaScript logo's licence, as published with it:

  ```text
  The MIT License (MIT)

  Copyright (c) 2011 Christopher Williams <chris@iterativedesigns.com>

  Permission is hereby granted, free of charge, to any person obtaining a copy
  of this software and associated documentation files (the "Software"), to deal
  in the Software without restriction, including without limitation the rights
  to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
  copies of the Software, and to permit persons to whom the Software is
  furnished to do so, subject to the following conditions:

  The above copyright notice and this permission notice shall be included in
  all copies or substantial portions of the Software.

  THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
  IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
  FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
  AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
  LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
  OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
  THE SOFTWARE.
  ```
- **Brand and coin marks** are trademarks of their owners and are shown only where the owner has allowed it (above).
- **Categories and search.** The picker groups all 490 icons (the 416 above and the 74 first-section Fern icons) in
  the 19 categories of `picker_icons.tsv` and `picker_fern_icons.tsv`; each icon carries a label (what a screen
  reader says), aliases and, from Tabler, its tags. The generator writes them, normalized, to `IconCatalog.kt`,
  which the picker's offline search reads.
- **Guarded by** `scripts/ci/tests/test_icon_ids.py` (every stored ID still resolves and is offered),
  `scripts/ci/tests/test_picker_icon_sources.py` (one verdict, category and evidence per row, no generated text,
  every file byte for byte what the generator wrote per `scripts/icons/picker_icons.sha256`, the catalogue matching
  the table) and `IconSearchTest` (what a query finds and in which order).

## Other icons

| Source | Used for | Licence |
|---|---|---|
| coolicons | a few chrome icons (see Attributions) | not re-verified here; check the upstream repository before relying on it |
| Simple Icons | bank brand glyphs | CC0 1.0 (see LOGO_LICENSES.md) |
| Category, onboarding and logo artwork | category picker, onboarding | inherited from the Ivy Wallet project (GPL-3.0); provenance of individual files not audited |

Categories use their own artwork and are never replaced by chrome icons.

<!-- picker-icons:begin (generated by scripts/icons/replace_picker_icons.py) -->
| ID | Artwork | Licence | Trademark and redistribution check |
|---|---|---|---|
| `ic_vue_building_bank` | Tabler Icons 3.60.0 `building-bank` | MIT | not a logo |
| `ic_vue_money_card` | Tabler Icons 3.60.0 `credit-card` | MIT | not a logo |
| `ic_vue_money_card_coin` | Tabler Icons 3.60.0 `credit-card-refund` | MIT | not a logo |
| `ic_vue_money_card_receive` | Tabler Icons 3.60.0 `cash-move-back` | MIT | not a logo |
| `ic_vue_money_card_send` | Tabler Icons 3.60.0 `cash-move` | MIT | not a logo |
| `ic_vue_money_dollar` | Tabler Icons 3.60.0 `currency-dollar` | MIT | not a logo |
| `ic_vue_money_security_card` | Tabler Icons 3.60.0 `shield-dollar` | MIT | not a logo |
| `ic_vue_money_transfer` | Tabler Icons 3.60.0 `arrows-exchange` | MIT | not a logo |
| `ic_vue_money_wallet` | Tabler Icons 3.60.0 `wallet` | MIT | not a logo |
| `ic_vue_money_wallet_cards` | Tabler Icons 3.60.0 `credit-card-hand` | MIT | not a logo |
| `ic_vue_money_wallet_empty` | Tabler Icons 3.60.0 `wallet-off` | MIT | not a logo |
| `ic_vue_tabler_currency_euro` | Tabler Icons 3.60.0 `currency-euro` | MIT | not a logo |
| `ic_vue_tabler_currency_pound` | Tabler Icons 3.60.0 `currency-pound` | MIT | not a logo |
| `ic_vue_tabler_currency_yen` | Tabler Icons 3.60.0 `currency-yen` | MIT | not a logo |
| `ic_vue_tabler_currency_rupee` | Tabler Icons 3.60.0 `currency-rupee` | MIT | not a logo |
| `ic_vue_tabler_currency_renminbi` | Tabler Icons 3.60.0 `currency-renminbi` | MIT | not a logo |
| `ic_vue_tabler_currency_won` | Tabler Icons 3.60.0 `currency-won` | MIT | not a logo |
| `ic_vue_tabler_currency_lira` | Tabler Icons 3.60.0 `currency-lira` | MIT | not a logo |
| `ic_vue_tabler_currency_ruble` | Tabler Icons 3.60.0 `currency-ruble` | MIT | not a logo |
| `ic_vue_tabler_qrcode` | Tabler Icons 3.60.0 `qrcode` | MIT | not a logo |
| `ic_vue_tabler_cash_register` | Tabler Icons 3.60.0 `cash-register` | MIT | not a logo |
| `ic_vue_money_receipt_empty` | Tabler Icons 3.60.0 `receipt` | MIT | not a logo |
| `ic_vue_money_receipt_items` | Tabler Icons 3.60.0 `receipt-2` | MIT | not a logo |
| `ic_vue_money_recive` | Tabler Icons 3.60.0 `arrow-down-left` | MIT | not a logo |
| `ic_vue_money_send` | Tabler Icons 3.60.0 `arrow-up-right` | MIT | not a logo |
| `ic_vue_money_wallet_money` | Tabler Icons 3.60.0 `cash` | MIT | not a logo |
| `ic_vue_tabler_cash_minus` | Tabler Icons 3.60.0 `cash-minus` | MIT | not a logo |
| `ic_vue_tabler_trending_down` | Tabler Icons 3.60.0 `trending-down` | MIT | not a logo |
| `ic_vue_tabler_moneybag` | Tabler Icons 3.60.0 `moneybag` | MIT | not a logo |
| `ic_vue_tabler_report_money` | Tabler Icons 3.60.0 `report-money` | MIT | not a logo |
| `ic_vue_tabler_calendar_dollar` | Tabler Icons 3.60.0 `calendar-dollar` | MIT | not a logo |
| `ic_vue_chart_chart` | Tabler Icons 3.60.0 `chart-bar` | MIT | not a logo |
| `ic_vue_chart_diagram` | Tabler Icons 3.60.0 `chart-line` | MIT | not a logo |
| `ic_vue_chart_graph` | Tabler Icons 3.60.0 `chart-histogram` | MIT | not a logo |
| `ic_vue_chart_status_up` | Tabler Icons 3.60.0 `chart-area-line` | MIT | not a logo |
| `ic_vue_chart_trend_up` | Tabler Icons 3.60.0 `trending-up` | MIT | not a logo |
| `ic_vue_money_archive` | Tabler Icons 3.60.0 `stack-2` | MIT | not a logo |
| `ic_vue_money_coins` | Tabler Icons 3.60.0 `coins` | MIT | not a logo |
| `ic_vue_tabler_pig_money` | Tabler Icons 3.60.0 `pig-money` | MIT | not a logo |
| `ic_vue_tabler_pig` | Tabler Icons 3.60.0 `pig` | MIT | not a logo |
| `ic_vue_tabler_target_arrow` | Tabler Icons 3.60.0 `target-arrow` | MIT | not a logo |
| `ic_vue_tabler_chart_pie` | Tabler Icons 3.60.0 `chart-pie` | MIT | not a logo |
| `ic_vue_tabler_chart_donut_3` | Tabler Icons 3.60.0 `chart-donut-3` | MIT | not a logo |
| `ic_vue_tabler_seedling` | Tabler Icons 3.60.0 `seedling` | MIT | not a logo |
| `ic_vue_tabler_lock_dollar` | Tabler Icons 3.60.0 `lock-dollar` | MIT | not a logo |
| `ic_vue_tabler_home_dollar` | Tabler Icons 3.60.0 `home-dollar` | MIT | not a logo |
| `ic_vue_main_lifebuoy` | Tabler Icons 3.60.0 `lifebuoy` | MIT | not a logo |
| `ic_vue_money_percentage` | Tabler Icons 3.60.0 `percentage` | MIT | not a logo |
| `ic_vue_security_shield` | Tabler Icons 3.60.0 `shield` | MIT | not a logo |
| `ic_vue_security_shield_person` | Tabler Icons 3.60.0 `user-shield` | MIT | not a logo |
| `ic_vue_security_shield_security` | Tabler Icons 3.60.0 `shield-check` | MIT | not a logo |
| `ic_vue_tabler_contract` | Tabler Icons 3.60.0 `contract` | MIT | not a logo |
| `ic_vue_tabler_calendar_due` | Tabler Icons 3.60.0 `calendar-due` | MIT | not a logo |
| `ic_vue_tabler_clock_dollar` | Tabler Icons 3.60.0 `clock-dollar` | MIT | not a logo |
| `ic_vue_tabler_umbrella` | Tabler Icons 3.60.0 `umbrella` | MIT | not a logo |
| `ic_vue_tabler_shield_heart` | Tabler Icons 3.60.0 `shield-heart` | MIT | not a logo |
| `ic_vue_tabler_file_certificate` | Tabler Icons 3.60.0 `file-certificate` | MIT | not a logo |
| `ic_vue_tabler_credit_card_off` | Tabler Icons 3.60.0 `credit-card-off` | MIT | not a logo |
| `ic_vue_main_coffee` | Tabler Icons 3.60.0 `coffee` | MIT | not a logo |
| `ic_vue_main_milk` | Tabler Icons 3.60.0 `milk` | MIT | not a logo |
| `ic_vue_tabler_pizza` | Tabler Icons 3.60.0 `pizza` | MIT | not a logo |
| `ic_vue_tabler_burger` | Tabler Icons 3.60.0 `burger` | MIT | not a logo |
| `ic_vue_tabler_salad` | Tabler Icons 3.60.0 `salad` | MIT | not a logo |
| `ic_vue_tabler_apple` | Tabler Icons 3.60.0 `apple` | MIT | not a logo |
| `ic_vue_tabler_carrot` | Tabler Icons 3.60.0 `carrot` | MIT | not a logo |
| `ic_vue_tabler_cheese` | Tabler Icons 3.60.0 `cheese` | MIT | not a logo |
| `ic_vue_tabler_fish` | Tabler Icons 3.60.0 `fish` | MIT | not a logo |
| `ic_vue_tabler_meat` | Tabler Icons 3.60.0 `meat` | MIT | not a logo |
| `ic_vue_tabler_bread` | Tabler Icons 3.60.0 `bread` | MIT | not a logo |
| `ic_vue_tabler_ice_cream_2` | Tabler Icons 3.60.0 `ice-cream-2` | MIT | not a logo |
| `ic_vue_tabler_beer` | Tabler Icons 3.60.0 `beer` | MIT | not a logo |
| `ic_vue_tabler_glass_full` | Tabler Icons 3.60.0 `glass-full` | MIT | not a logo |
| `ic_vue_tabler_chef_hat` | Tabler Icons 3.60.0 `chef-hat` | MIT | not a logo |
| `ic_vue_tabler_tools_kitchen_2` | Tabler Icons 3.60.0 `tools-kitchen-2` | MIT | not a logo |
| `ic_vue_delivery_box` | Tabler Icons 3.60.0 `box` | MIT | not a logo |
| `ic_vue_delivery_box1` | Tabler Icons 3.60.0 `box-multiple` | MIT | not a logo |
| `ic_vue_delivery_package` | Tabler Icons 3.60.0 `package` | MIT | not a logo |
| `ic_vue_delivery_receive` | Tabler Icons 3.60.0 `package-import` | MIT | not a logo |
| `ic_vue_money_discount` | Tabler Icons 3.60.0 `discount` | MIT | not a logo |
| `ic_vue_money_receipt_discount` | Tabler Icons 3.60.0 `receipt-tax` | MIT | not a logo |
| `ic_vue_money_tag` | Tabler Icons 3.60.0 `tag` | MIT | not a logo |
| `ic_vue_money_ticket_discount` | Tabler Icons 3.60.0 `rosette-discount` | MIT | not a logo |
| `ic_vue_shop_bag` | Tabler Icons 3.60.0 `basket` | MIT | not a logo |
| `ic_vue_shop_bag1` | Tabler Icons 3.60.0 `shopping-bag` | MIT | not a logo |
| `ic_vue_shop_barcode` | Tabler Icons 3.60.0 `barcode` | MIT | not a logo |
| `ic_vue_shop_cart` | Tabler Icons 3.60.0 `shopping-cart` | MIT | not a logo |
| `ic_vue_shop_shop` | Tabler Icons 3.60.0 `building-store` | MIT | not a logo |
| `ic_vue_tabler_shirt` | Tabler Icons 3.60.0 `shirt` | MIT | not a logo |
| `ic_vue_tabler_hanger` | Tabler Icons 3.60.0 `hanger` | MIT | not a logo |
| `ic_vue_tabler_shoe` | Tabler Icons 3.60.0 `shoe` | MIT | not a logo |
| `ic_vue_tabler_sunglasses` | Tabler Icons 3.60.0 `sunglasses` | MIT | not a logo |
| `ic_vue_tabler_shopping_cart_discount` | Tabler Icons 3.60.0 `shopping-cart-discount` | MIT | not a logo |
| `ic_vue_delivery_truck` | Tabler Icons 3.60.0 `truck` | MIT | not a logo |
| `ic_vue_transport_bus` | Tabler Icons 3.60.0 `bus` | MIT | not a logo |
| `ic_vue_transport_car` | Tabler Icons 3.60.0 `car` | MIT | not a logo |
| `ic_vue_transport_car_wash` | Tabler Icons 3.60.0 `car-crane` | MIT | not a logo |
| `ic_vue_transport_gas` | Tabler Icons 3.60.0 `gas-station` | MIT | not a logo |
| `ic_vue_transport_train` | Tabler Icons 3.60.0 `train` | MIT | not a logo |
| `ic_vue_tabler_bike` | Tabler Icons 3.60.0 `bike` | MIT | not a logo |
| `ic_vue_tabler_motorbike` | Tabler Icons 3.60.0 `motorbike` | MIT | not a logo |
| `ic_vue_tabler_scooter` | Tabler Icons 3.60.0 `scooter` | MIT | not a logo |
| `ic_vue_tabler_car_garage` | Tabler Icons 3.60.0 `car-garage` | MIT | not a logo |
| `ic_vue_tabler_charging_pile` | Tabler Icons 3.60.0 `charging-pile` | MIT | not a logo |
| `ic_vue_tabler_road` | Tabler Icons 3.60.0 `road` | MIT | not a logo |
| `ic_vue_tabler_engine` | Tabler Icons 3.60.0 `engine` | MIT | not a logo |
| `ic_vue_location_discover` | Tabler Icons 3.60.0 `compass` | MIT | not a logo |
| `ic_vue_location_global` | Tabler Icons 3.60.0 `world` | MIT | not a logo |
| `ic_vue_location_global_edit` | Tabler Icons 3.60.0 `world-pin` | MIT | not a logo |
| `ic_vue_location_global_search` | Tabler Icons 3.60.0 `world-search` | MIT | not a logo |
| `ic_vue_location_location` | Tabler Icons 3.60.0 `map-pin` | MIT | not a logo |
| `ic_vue_location_map` | Tabler Icons 3.60.0 `map-2` | MIT | not a logo |
| `ic_vue_location_map1` | Tabler Icons 3.60.0 `map` | MIT | not a logo |
| `ic_vue_location_routing` | Tabler Icons 3.60.0 `route` | MIT | not a logo |
| `ic_vue_main_reserve` | Tabler Icons 3.60.0 `hotel-service` | MIT | not a logo |
| `ic_vue_main_signpost` | Tabler Icons 3.60.0 `direction-sign` | MIT | not a logo |
| `ic_vue_transport_airplane` | Tabler Icons 3.60.0 `plane` | MIT | not a logo |
| `ic_vue_transport_ship` | Tabler Icons 3.60.0 `ship` | MIT | not a logo |
| `ic_vue_tabler_luggage` | Tabler Icons 3.60.0 `luggage` | MIT | not a logo |
| `ic_vue_tabler_plane_departure` | Tabler Icons 3.60.0 `plane-departure` | MIT | not a logo |
| `ic_vue_tabler_beach` | Tabler Icons 3.60.0 `beach` | MIT | not a logo |
| `ic_vue_tabler_tent` | Tabler Icons 3.60.0 `tent` | MIT | not a logo |
| `ic_vue_tabler_bed` | Tabler Icons 3.60.0 `bed` | MIT | not a logo |
| `ic_vue_building_house` | Tabler Icons 3.60.0 `home-2` | MIT | not a logo |
| `ic_vue_design_roller` | Tabler Icons 3.60.0 `paint` | MIT | not a logo |
| `ic_vue_main_broom` | Tabler Icons 3.60.0 `brush-off` | MIT | not a logo |
| `ic_vue_main_flash` | Tabler Icons 3.60.0 `bolt` | MIT | not a logo |
| `ic_vue_main_home` | Tabler Icons 3.60.0 `home` | MIT | not a logo |
| `ic_vue_main_home_safe` | Tabler Icons 3.60.0 `home-shield` | MIT | not a logo |
| `ic_vue_main_home_wifi` | Tabler Icons 3.60.0 `home-signal` | MIT | not a logo |
| `ic_vue_main_lamp` | Tabler Icons 3.60.0 `lamp` | MIT | not a logo |
| `ic_vue_main_lamp_charge` | Tabler Icons 3.60.0 `bulb` | MIT | not a logo |
| `ic_vue_main_tree` | Tabler Icons 3.60.0 `tree` | MIT | not a logo |
| `ic_vue_pc_charging` | Tabler Icons 3.60.0 `plug` | MIT | not a logo |
| `ic_vue_security_alarm` | Tabler Icons 3.60.0 `urgent` | MIT | not a logo |
| `ic_vue_security_key` | Tabler Icons 3.60.0 `key` | MIT | not a logo |
| `ic_vue_weather_drop` | Tabler Icons 3.60.0 `droplet` | MIT | not a logo |
| `ic_vue_tabler_flame` | Tabler Icons 3.60.0 `flame` | MIT | not a logo |
| `ic_vue_tabler_bath` | Tabler Icons 3.60.0 `bath` | MIT | not a logo |
| `ic_vue_tabler_sofa` | Tabler Icons 3.60.0 `sofa` | MIT | not a logo |
| `ic_vue_tabler_fridge` | Tabler Icons 3.60.0 `fridge` | MIT | not a logo |
| `ic_vue_tabler_air_conditioning` | Tabler Icons 3.60.0 `air-conditioning` | MIT | not a logo |
| `ic_vue_tabler_solar_panel` | Tabler Icons 3.60.0 `solar-panel` | MIT | not a logo |
| `ic_vue_tabler_recycle` | Tabler Icons 3.60.0 `recycle` | MIT | not a logo |
| `ic_vue_tabler_tools` | Tabler Icons 3.60.0 `tools` | MIT | not a logo |
| `ic_vue_building_hospital` | Tabler Icons 3.60.0 `building-hospital` | MIT | not a logo |
| `ic_vue_main_glass` | Tabler Icons 3.60.0 `eyeglass` | MIT | not a logo |
| `ic_vue_main_sport` | Tabler Icons 3.60.0 `barbell` | MIT | not a logo |
| `ic_vue_tabler_pill` | Tabler Icons 3.60.0 `pill` | MIT | not a logo |
| `ic_vue_tabler_stethoscope` | Tabler Icons 3.60.0 `stethoscope` | MIT | not a logo |
| `ic_vue_tabler_heartbeat` | Tabler Icons 3.60.0 `heartbeat` | MIT | not a logo |
| `ic_vue_tabler_first_aid_kit` | Tabler Icons 3.60.0 `first-aid-kit` | MIT | not a logo |
| `ic_vue_tabler_ambulance` | Tabler Icons 3.60.0 `ambulance` | MIT | not a logo |
| `ic_vue_tabler_vaccine` | Tabler Icons 3.60.0 `vaccine` | MIT | not a logo |
| `ic_vue_tabler_dental` | Tabler Icons 3.60.0 `dental` | MIT | not a logo |
| `ic_vue_tabler_run` | Tabler Icons 3.60.0 `run` | MIT | not a logo |
| `ic_vue_tabler_yoga` | Tabler Icons 3.60.0 `yoga` | MIT | not a logo |
| `ic_vue_tabler_ball_football` | Tabler Icons 3.60.0 `ball-football` | MIT | not a logo |
| `ic_vue_edu_award` | Tabler Icons 3.60.0 `certificate` | MIT | not a logo |
| `ic_vue_edu_book` | Tabler Icons 3.60.0 `book` | MIT | not a logo |
| `ic_vue_edu_bookmark` | Tabler Icons 3.60.0 `bookmark` | MIT | not a logo |
| `ic_vue_edu_calculator` | Tabler Icons 3.60.0 `calculator` | MIT | not a logo |
| `ic_vue_edu_glass` | Tabler Icons 3.60.0 `flask` | MIT | not a logo |
| `ic_vue_edu_graduate_cap` | Tabler Icons 3.60.0 `school` | MIT | not a logo |
| `ic_vue_edu_note` | Tabler Icons 3.60.0 `notes` | MIT | not a logo |
| `ic_vue_edu_omega` | Tabler Icons 3.60.0 `omega` | MIT | not a logo |
| `ic_vue_edu_pen` | Tabler Icons 3.60.0 `pencil` | MIT | not a logo |
| `ic_vue_edu_planer` | Tabler Icons 3.60.0 `notebook` | MIT | not a logo |
| `ic_vue_edu_ruler_pen` | Tabler Icons 3.60.0 `ruler-2` | MIT | not a logo |
| `ic_vue_edu_telescope` | Tabler Icons 3.60.0 `telescope` | MIT | not a logo |
| `ic_vue_support_medal` | Tabler Icons 3.60.0 `medal` | MIT | not a logo |
| `ic_vue_type_translate` | Tabler Icons 3.60.0 `language` | MIT | not a logo |
| `ic_vue_tabler_backpack` | Tabler Icons 3.60.0 `backpack` | MIT | not a logo |
| `ic_vue_tabler_books` | Tabler Icons 3.60.0 `books` | MIT | not a logo |
| `ic_vue_tabler_library` | Tabler Icons 3.60.0 `library` | MIT | not a logo |
| `ic_vue_tabler_chalkboard` | Tabler Icons 3.60.0 `chalkboard` | MIT | not a logo |
| `ic_vue_tabler_microscope` | Tabler Icons 3.60.0 `microscope` | MIT | not a logo |
| `ic_vue_main_cup` | Tabler Icons 3.60.0 `trophy` | MIT | not a logo |
| `ic_vue_media_camera` | Tabler Icons 3.60.0 `video` | MIT | not a logo |
| `ic_vue_media_film` | Tabler Icons 3.60.0 `movie` | MIT | not a logo |
| `ic_vue_media_film_play` | Tabler Icons 3.60.0 `photo-video` | MIT | not a logo |
| `ic_vue_media_image` | Tabler Icons 3.60.0 `photo` | MIT | not a logo |
| `ic_vue_media_microphone` | Tabler Icons 3.60.0 `microphone` | MIT | not a logo |
| `ic_vue_media_mountains` | Tabler Icons 3.60.0 `mountain` | MIT | not a logo |
| `ic_vue_media_music` | Tabler Icons 3.60.0 `music` | MIT | not a logo |
| `ic_vue_media_photocamera` | Tabler Icons 3.60.0 `camera` | MIT | not a logo |
| `ic_vue_media_play` | Tabler Icons 3.60.0 `player-play` | MIT | not a logo |
| `ic_vue_media_screenmirroring` | Tabler Icons 3.60.0 `screen-share` | MIT | not a logo |
| `ic_vue_media_speaker` | Tabler Icons 3.60.0 `volume` | MIT | not a logo |
| `ic_vue_media_subtitle` | Tabler Icons 3.60.0 `badge-cc` | MIT | not a logo |
| `ic_vue_media_voice` | Tabler Icons 3.60.0 `wave-sine` | MIT | not a logo |
| `ic_vue_money_ticket` | Tabler Icons 3.60.0 `ticket` | MIT | not a logo |
| `ic_vue_money_ticket_star` | Tabler Icons 3.60.0 `stars` | MIT | not a logo |
| `ic_vue_pc_game` | Tabler Icons 3.60.0 `device-gamepad-2` | MIT | not a logo |
| `ic_vue_pc_gameboy` | Tabler Icons 3.60.0 `device-gamepad` | MIT | not a logo |
| `ic_vue_pc_headphone` | Tabler Icons 3.60.0 `headphones` | MIT | not a logo |
| `ic_vue_pc_speaker` | Tabler Icons 3.60.0 `device-speaker` | MIT | not a logo |
| `ic_vue_tabler_masks_theater` | Tabler Icons 3.60.0 `masks-theater` | MIT | not a logo |
| `ic_vue_tabler_dice` | Tabler Icons 3.60.0 `dice` | MIT | not a logo |
| `ic_vue_tabler_chess` | Tabler Icons 3.60.0 `chess` | MIT | not a logo |
| `ic_vue_edu_magazine` | Tabler Icons 3.60.0 `news` | MIT | not a logo |
| `ic_vue_main_calendar` | Tabler Icons 3.60.0 `calendar` | MIT | not a logo |
| `ic_vue_main_notification` | Tabler Icons 3.60.0 `bell` | MIT | not a logo |
| `ic_vue_messages_device_msg` | Tabler Icons 3.60.0 `message-chatbot` | MIT | not a logo |
| `ic_vue_messages_direct` | Tabler Icons 3.60.0 `inbox` | MIT | not a logo |
| `ic_vue_messages_edit` | Tabler Icons 3.60.0 `edit` | MIT | not a logo |
| `ic_vue_messages_letter` | Tabler Icons 3.60.0 `mail` | MIT | not a logo |
| `ic_vue_messages_msg` | Tabler Icons 3.60.0 `message-circle` | MIT | not a logo |
| `ic_vue_messages_msg_favorite` | Tabler Icons 3.60.0 `message-heart` | MIT | not a logo |
| `ic_vue_messages_msg_notification` | Tabler Icons 3.60.0 `message-exclamation` | MIT | not a logo |
| `ic_vue_messages_msg_search` | Tabler Icons 3.60.0 `message-search` | MIT | not a logo |
| `ic_vue_messages_msg_text` | Tabler Icons 3.60.0 `message` | MIT | not a logo |
| `ic_vue_messages_msgs` | Tabler Icons 3.60.0 `messages` | MIT | not a logo |
| `ic_vue_pc_phone` | Tabler Icons 3.60.0 `device-mobile` | MIT | not a logo |
| `ic_vue_pc_phone_call` | Tabler Icons 3.60.0 `phone-call` | MIT | not a logo |
| `ic_vue_pc_wifi` | Tabler Icons 3.60.0 `wifi` | MIT | not a logo |
| `ic_vue_tabler_repeat` | Tabler Icons 3.60.0 `repeat` | MIT | not a logo |
| `ic_vue_tabler_calendar_repeat` | Tabler Icons 3.60.0 `calendar-repeat` | MIT | not a logo |
| `ic_vue_tabler_headset` | Tabler Icons 3.60.0 `headset` | MIT | not a logo |
| `ic_vue_tabler_device_sim` | Tabler Icons 3.60.0 `device-sim` | MIT | not a logo |
| `ic_vue_tabler_file_invoice` | Tabler Icons 3.60.0 `file-invoice` | MIT | not a logo |
| `ic_vue_tabler_world_www` | Tabler Icons 3.60.0 `world-www` | MIT | not a logo |
| `ic_vue_building_building` | Tabler Icons 3.60.0 `building-skyscraper` | MIT | not a logo |
| `ic_vue_building_building1` | Tabler Icons 3.60.0 `building` | MIT | not a logo |
| `ic_vue_building_buildings` | Tabler Icons 3.60.0 `building-community` | MIT | not a logo |
| `ic_vue_building_courthouse` | Tabler Icons 3.60.0 `scale` | MIT | not a logo |
| `ic_vue_dev_arrow` | Tabler Icons 3.60.0 `arrows-split-2` | MIT | not a logo |
| `ic_vue_dev_code` | Tabler Icons 3.60.0 `code-circle-2` | MIT | not a logo |
| `ic_vue_dev_data` | Tabler Icons 3.60.0 `binary-tree` | MIT | not a logo |
| `ic_vue_dev_hashtag` | Tabler Icons 3.60.0 `hash` | MIT | not a logo |
| `ic_vue_dev_hierarchy` | Tabler Icons 3.60.0 `git-branch` | MIT | not a logo |
| `ic_vue_dev_relation` | Tabler Icons 3.60.0 `hierarchy-3` | MIT | not a logo |
| `ic_vue_edu_briefcase` | Tabler Icons 3.60.0 `briefcase` | MIT | not a logo |
| `ic_vue_edu_todo` | Tabler Icons 3.60.0 `list-check` | MIT | not a logo |
| `ic_vue_files_folder` | Tabler Icons 3.60.0 `folder` | MIT | not a logo |
| `ic_vue_files_folder_cloud` | Tabler Icons 3.60.0 `folder-share` | MIT | not a logo |
| `ic_vue_files_folder_favorite` | Tabler Icons 3.60.0 `folder-heart` | MIT | not a logo |
| `ic_vue_main_archive` | Tabler Icons 3.60.0 `archive` | MIT | not a logo |
| `ic_vue_main_battery_charging` | Tabler Icons 3.60.0 `battery-charging` | MIT | not a logo |
| `ic_vue_main_battery_half` | Tabler Icons 3.60.0 `battery-2` | MIT | not a logo |
| `ic_vue_main_judge` | Tabler Icons 3.60.0 `gavel` | MIT | not a logo |
| `ic_vue_money_math` | Tabler Icons 3.60.0 `math-symbols` | MIT | not a logo |
| `ic_vue_pc_bluetooth` | Tabler Icons 3.60.0 `bluetooth` | MIT | not a logo |
| `ic_vue_pc_cpu` | Tabler Icons 3.60.0 `cpu` | MIT | not a logo |
| `ic_vue_pc_monitor` | Tabler Icons 3.60.0 `device-desktop` | MIT | not a logo |
| `ic_vue_pc_printer` | Tabler Icons 3.60.0 `printer` | MIT | not a logo |
| `ic_vue_pc_watch` | Tabler Icons 3.60.0 `device-watch` | MIT | not a logo |
| `ic_vue_people_person_search` | Tabler Icons 3.60.0 `user-search` | MIT | not a logo |
| `ic_vue_people_person_tag` | Tabler Icons 3.60.0 `id-badge-2` | MIT | not a logo |
| `ic_vue_security_lock` | Tabler Icons 3.60.0 `lock` | MIT | not a logo |
| `ic_vue_security_password` | Tabler Icons 3.60.0 `password` | MIT | not a logo |
| `ic_vue_tabler_device_tablet` | Tabler Icons 3.60.0 `device-tablet` | MIT | not a logo |
| `ic_vue_tabler_presentation` | Tabler Icons 3.60.0 `presentation` | MIT | not a logo |
| `ic_vue_tabler_clipboard_list` | Tabler Icons 3.60.0 `clipboard-list` | MIT | not a logo |
| `ic_vue_tabler_signature` | Tabler Icons 3.60.0 `signature` | MIT | not a logo |
| `ic_vue_tabler_rubber_stamp` | Tabler Icons 3.60.0 `rubber-stamp` | MIT | not a logo |
| `ic_vue_tabler_building_warehouse` | Tabler Icons 3.60.0 `building-warehouse` | MIT | not a logo |
| `ic_vue_tabler_device_laptop` | Tabler Icons 3.60.0 `device-laptop` | MIT | not a logo |
| `ic_vue_main_pet` | Tabler Icons 3.60.0 `paw` | MIT | not a logo |
| `ic_vue_people_2persons` | Tabler Icons 3.60.0 `users` | MIT | not a logo |
| `ic_vue_people_people` | Tabler Icons 3.60.0 `users-group` | MIT | not a logo |
| `ic_vue_people_person` | Tabler Icons 3.60.0 `user` | MIT | not a logo |
| `ic_vue_tabler_baby_carriage` | Tabler Icons 3.60.0 `baby-carriage` | MIT | not a logo |
| `ic_vue_tabler_bone` | Tabler Icons 3.60.0 `bone` | MIT | not a logo |
| `ic_vue_tabler_cat` | Tabler Icons 3.60.0 `cat` | MIT | not a logo |
| `ic_vue_tabler_dog` | Tabler Icons 3.60.0 `dog` | MIT | not a logo |
| `ic_vue_tabler_mood_kid` | Tabler Icons 3.60.0 `mood-kid` | MIT | not a logo |
| `ic_vue_main_cake` | Tabler Icons 3.60.0 `cake` | MIT | not a logo |
| `ic_vue_main_gift` | Tabler Icons 3.60.0 `gift` | MIT | not a logo |
| `ic_vue_support_heart` | Tabler Icons 3.60.0 `heart` | MIT | not a logo |
| `ic_vue_tabler_heart_handshake` | Tabler Icons 3.60.0 `heart-handshake` | MIT | not a logo |
| `ic_vue_tabler_ribbon_health` | Tabler Icons 3.60.0 `ribbon-health` | MIT | not a logo |
| `ic_vue_tabler_balloon` | Tabler Icons 3.60.0 `balloon` | MIT | not a logo |
| `ic_vue_tabler_flower` | Tabler Icons 3.60.0 `flower` | MIT | not a logo |
| `ic_vue_tabler_confetti` | Tabler Icons 3.60.0 `confetti` | MIT | not a logo |
| `ic_vue_tabler_gift_card` | Tabler Icons 3.60.0 `gift-card` | MIT | not a logo |
| `ic_vue_brands_android` | Tabler Icons 3.60.0 `brand-android` | MIT | licensed: https://developer.android.com/distribute/marketing-tools/brand-guidelines (Android robot: "can be reproduced and/or modified" with the CC BY 3.0 attribution line; credited in ICON_LICENSES.md and the Attributions screen); drawn as Tabler `brand-android` |
| `ic_vue_brands_apple` | Tabler Icons 3.60.0 `device-ipad` | MIT | fallback, no logo bundled: https://www.apple.com/legal/intellectual-property/guidelinesfor3rdparties.html ("You may not use the Apple Logo or any other Apple-owned graphic symbol, logo, or icon ... except pursuant to an express written trademark license"; no image of an apple or variation of the logo either) |
| `ic_vue_brands_be` | Tabler Icons 3.60.0 `layout-collage` | MIT | fallback, no logo bundled: Adobe trademark terms (https://www.adobe.com/legal/permissions/trademarks.html) returned 403; no terms to check |
| `ic_vue_brands_blogger` | Tabler Icons 3.60.0 `article` | MIT | fallback, no logo bundled: https://about.google/brand-resource-center/brand-elements/ (Google logos must not be modified; no separate Blogger licence found) |
| `ic_vue_brands_bootsrap` | Tabler Icons 3.60.0 `layout-dashboard` | MIT | fallback, no logo bundled: https://getbootstrap.com/docs/5.3/about/brand/ ("Do not modify our logos in any way") |
| `ic_vue_brands_dribbble` | Tabler Icons 3.60.0 `ball-basketball` | MIT | fallback, no logo bundled: https://dribbble.com/branding returned 404; no terms to check |
| `ic_vue_brands_drive` | Tabler Icons 3.60.0 `cloud-upload` | MIT | fallback, no logo bundled: https://about.google/brand-resource-center/brand-elements/ (Google logos must not be modified; product icons need permission via the Partner Marketing Hub) |
| `ic_vue_brands_dropbox` | Tabler Icons 3.60.0 `files` | MIT | fallback, no logo bundled: https://www.dropbox.com/branding ("don't edit, change, distort, recolor ... or otherwise modify" the logos; check in before use on products) |
| `ic_vue_brands_facebook` | Tabler Icons 3.60.0 `social` | MIT | fallback, no logo bundled: https://about.meta.com/brand/resources/facebook/logo ("The logo must be complete and unaltered"; the "f" alone is not allowed) |
| `ic_vue_brands_figma` | Tabler Icons 3.60.0 `vector-triangle` | MIT | fallback, no logo bundled: https://www.figma.com/using-the-figma-brand/ ("Don't modify our marks in any way") |
| `ic_vue_brands_framer` | Tabler Icons 3.60.0 `hand-click` | MIT | fallback, no logo bundled: https://www.framer.com/brand/ ("Never outline the logo", "Never apply color to the logo"; the picker tints every icon) |
| `ic_vue_brands_google` | Tabler Icons 3.60.0 `search` | MIT | fallback, no logo bundled: https://about.google/brand-resource-center/brand-elements/ ("Don't ... modify the Google G in any way, including changing the color") |
| `ic_vue_brands_google_play` | Tabler Icons 3.60.0 `apps` | MIT | fallback, no logo bundled: https://developer.android.com/distribute/marketing-tools/brand-guidelines ("Google Play" name and icon allowed only with devices licensed to access Google Play) |
| `ic_vue_brands_html3` | Simple Icons 16.36.0 `css.svg` | CC0-1.0 (data) | licensed: https://github.com/CSS-Next/logo.css (CC0 1.0 "official logo for CSS", LICENSE checked; its guidelines allow changing colours with enough contrast and scaling, and forbid shadows, gradients and outlines, which a tinted flat glyph has none of); artwork: Simple Icons `css`, whose source is that repository's css.svg |
| `ic_vue_brands_html5` | Tabler Icons 3.60.0 `brand-html5` | MIT | licensed: https://www.w3.org/html/logo/ (CC BY 3.0, "free to use and reimagine"; credited in ICON_LICENSES.md and the Attributions screen); drawn as Tabler `brand-html5` |
| `ic_vue_brands_illustrator` | Tabler Icons 3.60.0 `vector-spline` | MIT | fallback, no logo bundled: Adobe product icons: no redistribution terms retrieved; Simple Icons has no entry |
| `ic_vue_brands_js` | Tabler Icons 3.60.0 `brand-javascript` | MIT | licensed: https://github.com/voodootikigod/logo.js (MIT, Copyright (c) 2011 Christopher Williams; LICENSE file checked, credited in ICON_LICENSES.md and the Attributions screen); drawn as Tabler `brand-javascript` |
| `ic_vue_brands_messenger` | Tabler Icons 3.60.0 `message-circle-bolt` | MIT | fallback, no logo bundled: https://about.meta.com/brand/resources/facebook/messenger-icon (permission is needed to use the Messenger icon) |
| `ic_vue_brands_ok` | Tabler Icons 3.60.0 `friends` | MIT | fallback, no logo bundled: https://insideok.ru/brandbook (only the provided versions of the sign and logo may be used) |
| `ic_vue_brands_paypal` | Tabler Icons 3.60.0 `world-dollar` | MIT | fallback, no logo bundled: https://newsroom.paypal-corp.com/media-resources returned 403 (checked again); no terms to check |
| `ic_vue_brands_photoshop` | Tabler Icons 3.60.0 `photo-edit` | MIT | fallback, no logo bundled: Adobe product icons: no redistribution terms retrieved; Simple Icons has no entry |
| `ic_vue_brands_python` | Tabler Icons 3.60.0 `terminal-2` | MIT | fallback, no logo bundled: https://www.python.org/community/logos/ (the logo may be used "to indicate use of Python or suitability for Python", but "please ask first when using a derived version of the logo"; a tinted outline redrawing is one) |
| `ic_vue_brands_slack` | Tabler Icons 3.60.0 `message-2` | MIT | fallback, no logo bundled: https://slack.com/media-kit (use is conditional on guidelines Slack may change at will; the guideline text could not be retrieved) |
| `ic_vue_brands_snapchat` | Tabler Icons 3.60.0 `camera-selfie` | MIT | fallback, no logo bundled: https://www.snapchat.com/brand-guidelines ("Please only use the official Ghost logo"; a redrawn or tinted ghost is not that) |
| `ic_vue_brands_spotify` | Tabler Icons 3.60.0 `playlist` | MIT | fallback, no logo bundled: https://developer.spotify.com/documentation/general/design-and-branding/ (the logo is for partner integrations, as the provided assets, uncropped) |
| `ic_vue_brands_trello` | Tabler Icons 3.60.0 `layout-kanban` | MIT | fallback, no logo bundled: https://atlassian.design/foundations/logos (use the official assets; never deconstruct them) |
| `ic_vue_brands_triangle` | Tabler Icons 3.60.0 `triangle` | MIT | not a logo |
| `ic_vue_brands_twitch` | Tabler Icons 3.60.0 `broadcast` | MIT | fallback, no logo bundled: https://brand.twitch.tv (use the official brand assets, not redrawn ones: "find our correct brand assets instead of downloading fanart") |
| `ic_vue_brands_ui8` | Tabler Icons 3.60.0 `template` | MIT | fallback, no logo bundled: no logo artwork in an allowed source (not in Tabler, Simple Icons, Font Awesome Free or Devicon) |
| `ic_vue_brands_vuesax` | Tabler Icons 3.60.0 `icons` | MIT | fallback, no logo bundled: no logo artwork in an allowed source (not in Tabler, Simple Icons, Font Awesome Free or Devicon) |
| `ic_vue_brands_whatsapp` | Tabler Icons 3.60.0 `phone-incoming` | MIT | fallback, no logo bundled: https://about.meta.com/brand/resources/whatsapp/whatsapp-brand (use only the logos on WhatsApp's brand site; do not change their colors) |
| `ic_vue_brands_windows` | Tabler Icons 3.60.0 `app-window` | MIT | fallback, no logo bundled: https://www.microsoft.com/en-us/legal/intellectualproperty/trademarks returned 403; no terms to check |
| `ic_vue_brands_xd` | Tabler Icons 3.60.0 `artboard` | MIT | fallback, no logo bundled: Adobe product icons: no redistribution terms retrieved; Simple Icons has no entry |
| `ic_vue_brands_xiaomi` | Tabler Icons 3.60.0 `device-mobile-star` | MIT | fallback, no logo bundled: no Xiaomi logo-use terms retrieved (https://www.xiaomi.com/global/terms-of-use redirects to mi.com) |
| `ic_vue_brands_youtube` | Tabler Icons 3.60.0 `device-tv` | MIT | fallback, no logo bundled: https://brand.youtube/ has no logo usage terms in its page text; none found |
| `ic_vue_brands_zoom` | Tabler Icons 3.60.0 `device-computer-camera` | MIT | fallback, no logo bundled: https://brand.zoom.us/ redirects to https://brand.zoom.com/, which was not read; no usage terms found |
| `ic_vue_money_bitcoin_refresh` | Tabler Icons 3.60.0 `transaction-bitcoin` | MIT | not a logo |
| `ic_vue_money_buy_bitcoin` | Tabler Icons 3.60.0 `coin-bitcoin` | MIT | not a logo |
| `ic_vue_money_buy_crypto` | Tabler Icons 3.60.0 `circles` | MIT | not a logo |
| `ic_vue_money_card_bitcoin` | Tabler Icons 3.60.0 `credit-card-pay` | MIT | not a logo |
| `ic_vue_crypto_aave` | Tabler Icons 3.60.0 `ghost` | MIT | fallback, no logo bundled: https://aave.com/brand is JavaScript-only and https://github.com/aave-dao/aave-brand-kit has no licence text to read; no usage terms found |
| `ic_vue_crypto_ankr` | Tabler Icons 3.60.0 `server-bolt` | MIT | fallback, no logo bundled: https://www.ankr.com/brand-kit returned 403; no usage terms found |
| `ic_vue_crypto_augur` | Tabler Icons 3.60.0 `crystal-ball` | MIT | fallback, no logo bundled: https://www.augur.net/brand ("Don't recolor it", "Use the supplied files as they are"; the $REP icon must not be cropped or swapped for the glyph) |
| `ic_vue_crypto_autonio` | Tabler Icons 3.60.0 `robot` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_avalanche` | Tabler Icons 3.60.0 `snowman` | MIT | fallback, no logo bundled: Ava Labs Trademark Policy and Community Mark Guidelines (https://assets-global.website-files.com/602e8e4411398ca20cfcafd3/639a4e36dd90fdb09e2aff12_Ava%20Labs%20-%20Trademark%20Policy%20and%20Community%20Mark%20Guidelines.pdf): marks other than the listed community marks need express written permission |
| `ic_vue_crypto_binance_coin` | Tabler Icons 3.60.0 `arrows-exchange-2` | MIT | fallback, no logo bundled: exchange-owned token logo; no Binance brand terms retrieved |
| `ic_vue_crypto_binance_usd` | Tabler Icons 3.60.0 `cash-banknote` | MIT | fallback, no logo bundled: no BUSD artwork in cryptocurrency-icons; the Binance mark is already used by BNB |
| `ic_vue_crypto_bitcoin` | Tabler Icons 3.60.0 `currency-bitcoin` | MIT | not a logo |
| `ic_vue_crypto_cardano` | Tabler Icons 3.60.0 `sun-high` | MIT | fallback, no logo bundled: https://cardano.org/brand-assets/ ("Do not recolor the logo outside brand colors"; the picker tints every icon with the theme or category colour, so only the official black/white variants could ship) |
| `ic_vue_crypto_celo` | Tabler Icons 3.60.0 `device-mobile-dollar` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_celsius_` | Tabler Icons 3.60.0 `temperature` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_chainlink` | Tabler Icons 3.60.0 `topology-star-3` | MIT | fallback, no logo bundled: https://chain.link/brand-assets (use of the logos must follow the Chainlink Trademark Guidelines, not retrieved) |
| `ic_vue_crypto_civic` | Tabler Icons 3.60.0 `id` | MIT | fallback, no logo bundled: https://www.civic.com/brand has no logo usage terms; none found |
| `ic_vue_crypto_dai` | Tabler Icons 3.60.0 `equal-double` | MIT | fallback, no logo bundled: https://sky.money/brand returned 404; no Maker or Sky usage terms found |
| `ic_vue_crypto_dash` | Tabler Icons 3.60.0 `gauge` | MIT | fallback, no logo bundled: https://www.dash.org/brand-guidelines/ has no logo usage terms in the page text; none found |
| `ic_vue_crypto_decred` | Tabler Icons 3.60.0 `list-details` | MIT | fallback, no logo bundled: https://decred.org/brand/ has no usage terms; Wikimedia Commons tags the logo public domain for copyright only and notes other restrictions may apply |
| `ic_vue_crypto_dent` | Tabler Icons 3.60.0 `antenna-bars-5` | MIT | fallback, no logo bundled: https://www.dentwireless.com/brand redirects to https://tunz.io/brand, which was not read; no usage terms found |
| `ic_vue_crypto_educare` | Tabler Icons 3.60.0 `certificate-2` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_emercoin` | Tabler Icons 3.60.0 `shield-lock` | MIT | fallback, no logo bundled: https://emercoin.com/en/brand returned 404; no usage terms found |
| `ic_vue_crypto_enjin_coin` | Tabler Icons 3.60.0 `puzzle` | MIT | fallback, no logo bundled: https://enjin.io/brand-kit returned 403; no usage terms found |
| `ic_vue_crypto_eos` | Tabler Icons 3.60.0 `cube` | MIT | fallback, no logo bundled: https://eosnetwork.com/brand/ redirects to the home page, which has no logo usage terms; none found |
| `ic_vue_crypto_ethereum` | Tabler Icons 3.60.0 `diamonds` | MIT | fallback, no logo bundled: https://ethereum.org/en/assets/ offers the diamond glyph for download but states no licence or usage terms |
| `ic_vue_crypto_ethereum_classic` | cryptocurrency-icons 0.18.1 `svg/black/etc.svg` | CC0-1.0 (file) | licensed: https://github.com/ethereumclassic/Media_Kit/blob/master/LICENSE.md (Creative Commons Attribution 4.0: adapting and sharing allowed with credit; credited in ICON_LICENSES.md and the Attributions screen, changed to a single colour; the licence grants no trademark rights and the glyph implies no endorsement) |
| `ic_vue_crypto_ftx_token` | Tabler Icons 3.60.0 `chart-arrows` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_graph` | Tabler Icons 3.60.0 `chart-dots` | MIT | fallback, no logo bundled: https://thegraph.com/brand/ calls its images "free-to-use in community designs" without saying a modified, single-colour, standalone logo may be redistributed; the CC0 tag on a Wikimedia Commons file of the logo is not the owner's grant |
| `ic_vue_crypto_harmony` | Tabler Icons 3.60.0 `yin-yang` | MIT | fallback, no logo bundled: https://www.harmony.one/brand has no usage terms; none found |
| `ic_vue_crypto_hedera_hashgraph` | Tabler Icons 3.60.0 `topology-full` | MIT | fallback, no logo bundled: https://brand.hedera.com (the marks may be used only as the guidelines permit; anything else needs written permission) |
| `ic_vue_crypto_hex` | Tabler Icons 3.60.0 `hexagon` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_huobi_token` | Tabler Icons 3.60.0 `arrows-transfer-up` | MIT | fallback, no logo bundled: no Huobi Token artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_icon` | Tabler Icons 3.60.0 `refresh-dot` | MIT | fallback, no logo bundled: https://icon.community/brand/ returned 404; no usage terms found |
| `ic_vue_crypto_iost` | Tabler Icons 3.60.0 `topology-ring` | MIT | fallback, no logo bundled: https://iost.io/brand has no logo usage terms; none found |
| `ic_vue_crypto_kyber_network` | Tabler Icons 3.60.0 `arrows-shuffle` | MIT | fallback, no logo bundled: https://kyber.network/brand returned 404; no usage terms found |
| `ic_vue_crypto_litecoin` | Tabler Icons 3.60.0 `currency-litecoin` | MIT | not a logo |
| `ic_vue_crypto_maker` | Tabler Icons 3.60.0 `hammer` | MIT | fallback, no logo bundled: https://sky.money/brand returned 404; no Maker or Sky usage terms found |
| `ic_vue_crypto_monero` | Tabler Icons 3.60.0 `eye-off` | MIT | fallback, no logo bundled: https://www.getmonero.org/press-kit/ lists the logo files and states no licence; the CC BY-SA 4.0 that Simple Icons records for them could not be confirmed on that page, and share-alike on a bundled drawable is not taken on |
| `ic_vue_crypto_nebulas` | Tabler Icons 3.60.0 `meteor` | MIT | fallback, no logo bundled: https://www.nebulas.io/brand.html returned 404; no usage terms found |
| `ic_vue_crypto_nem` | Tabler Icons 3.60.0 `shield-half` | MIT | fallback, no logo bundled: https://nem.io/brand-kit/ redirects to https://docs.nem.io/pages/brand-kit/, which returned 404; no usage terms found |
| `ic_vue_crypto_nexo` | Tabler Icons 3.60.0 `cash-banknote-plus` | MIT | fallback, no logo bundled: company-owned token logo; no Nexo brand terms retrieved |
| `ic_vue_crypto_ocean_protocol` | Tabler Icons 3.60.0 `ripple` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_okb` | Tabler Icons 3.60.0 `coin` | MIT | fallback, no logo bundled: https://commons.wikimedia.org/wiki/File:OKX_logo.svg tags the logo public domain ({{pd-textlogo}}), which covers copyright only; OKX brand guidelines (https://www.okx.com/en-us/learn/brand-guidelines) returned 404 |
| `ic_vue_crypto_ontology` | Tabler Icons 3.60.0 `affiliate` | MIT | fallback, no logo bundled: https://ont.io/brand returned 404; no usage terms found |
| `ic_vue_crypto_polkadot` | Tabler Icons 3.60.0 `circles-relation` | MIT | fallback, no logo bundled: https://polkadot.network/brand-assets/ redirects to https://polkadot.com/, which has no logo usage terms; none found |
| `ic_vue_crypto_polygon` | Tabler Icons 3.60.0 `pentagon` | MIT | fallback, no logo bundled: https://polygon.technology/brandguidelines ("our logo shouldn't be altered in any way") |
| `ic_vue_crypto_polyswarm` | Tabler Icons 3.60.0 `bug` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_quant` | Tabler Icons 3.60.0 `math-function` | MIT | fallback, no logo bundled: https://quant.network/brand/ returned 404; no usage terms found |
| `ic_vue_crypto_siacoin` | Tabler Icons 3.60.0 `cloud-lock` | MIT | fallback, no logo bundled: https://docs.sia.tech/miscellaneous/sia-brand-guidelines (the Sia Foundation owns the trademark and prohibits use of the Sia logo in third-party projects; do not copy, modify or style it) |
| `ic_vue_crypto_solana` | Tabler Icons 3.60.0 `stack-3` | MIT | fallback, no logo bundled: https://solana.com/branding returned 429; no terms to check |
| `ic_vue_crypto_stacks` | Tabler Icons 3.60.0 `stack-push` | MIT | fallback, no logo bundled: https://stx.is/brand redirects to a Figma file with no licence text; no usage terms found |
| `ic_vue_crypto_stellar` | Tabler Icons 3.60.0 `sparkles` | MIT | fallback, no logo bundled: https://stellar.org/brand-resources is JavaScript-only; no terms retrieved |
| `ic_vue_crypto_tenx` | Tabler Icons 3.60.0 `nfc` | MIT | fallback, no logo bundled: no brand or usage page found for TenX (the project has been renamed) |
| `ic_vue_crypto_tether` | Tabler Icons 3.60.0 `equal` | MIT | fallback, no logo bundled: https://tether.to/branding/ is JavaScript-only; no terms retrieved |
| `ic_vue_crypto_theta` | Tabler Icons 3.60.0 `live-photo` | MIT | fallback, no logo bundled: https://www.thetatoken.org/brand has no logo usage terms; none found |
| `ic_vue_crypto_thorchain` | Tabler Icons 3.60.0 `sword` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_trontron` | Tabler Icons 3.60.0 `triangle-square-circle` | MIT | fallback, no logo bundled: https://tron.network/brand returned 404; no usage terms found |
| `ic_vue_crypto_usd_coin` | Tabler Icons 3.60.0 `database-dollar` | MIT | fallback, no logo bundled: issuer-owned stablecoin logo; no Circle brand terms retrieved |
| `ic_vue_crypto_velas` | Tabler Icons 3.60.0 `sailboat` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_vibe` | Tabler Icons 3.60.0 `augmented-reality` | MIT | fallback, no logo bundled: no brand or usage page found for VIBE |
| `ic_vue_crypto_wanchain` | Tabler Icons 3.60.0 `plug-connected` | MIT | fallback, no logo bundled: https://www.wanchain.org/brand returned 404; no usage terms found |
| `ic_vue_crypto_wing` | Tabler Icons 3.60.0 `feather` | MIT | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_xrp` | Tabler Icons 3.60.0 `arrows-cross` | MIT | fallback, no logo bundled: https://ripple.com/brand-assets/ returned 404; no usage terms found |
| `ic_vue_crypto_zel` | Tabler Icons 3.60.0 `cloud-computing` | MIT | fallback, no logo bundled: no ZelCash/Flux coin artwork in cryptocurrency-icons or Simple Icons (its "flux" entry is the CNCF GitOps project) |
| `ic_vue_design_bezier` | Tabler Icons 3.60.0 `vector-bezier` | MIT | not a logo |
| `ic_vue_design_brush` | Tabler Icons 3.60.0 `brush` | MIT | not a logo |
| `ic_vue_design_color_swatch` | Tabler Icons 3.60.0 `color-swatch` | MIT | not a logo |
| `ic_vue_design_magicpen` | Tabler Icons 3.60.0 `wand` | MIT | not a logo |
| `ic_vue_design_scissors` | Tabler Icons 3.60.0 `scissors` | MIT | not a logo |
| `ic_vue_design_tool_pen` | Tabler Icons 3.60.0 `vector-bezier-2` | MIT | not a logo |
| `ic_vue_location_radar` | Tabler Icons 3.60.0 `radar-2` | MIT | not a logo |
| `ic_vue_main_clock` | Tabler Icons 3.60.0 `clock` | MIT | not a logo |
| `ic_vue_main_crown` | Tabler Icons 3.60.0 `crown` | MIT | not a logo |
| `ic_vue_main_emoji_happy` | Tabler Icons 3.60.0 `mood-happy` | MIT | not a logo |
| `ic_vue_main_emoji_normal` | Tabler Icons 3.60.0 `mood-neutral` | MIT | not a logo |
| `ic_vue_main_emoji_sad` | Tabler Icons 3.60.0 `mood-sad` | MIT | not a logo |
| `ic_vue_main_send` | Tabler Icons 3.60.0 `send` | MIT | not a logo |
| `ic_vue_main_share` | Tabler Icons 3.60.0 `share` | MIT | not a logo |
| `ic_vue_main_timer` | Tabler Icons 3.60.0 `hourglass` | MIT | not a logo |
| `ic_vue_main_trash` | Tabler Icons 3.60.0 `trash` | MIT | not a logo |
| `ic_vue_media_scissors` | Tabler Icons 3.60.0 `cut` | MIT | not a logo |
| `ic_vue_media_setting` | Tabler Icons 3.60.0 `adjustments-horizontal` | MIT | not a logo |
| `ic_vue_pc_setting` | Tabler Icons 3.60.0 `settings` | MIT | not a logo |
| `ic_vue_security_eye` | Tabler Icons 3.60.0 `eye` | MIT | not a logo |
| `ic_vue_security_radar` | Tabler Icons 3.60.0 `radar` | MIT | not a logo |
| `ic_vue_support_dislike` | Tabler Icons 3.60.0 `thumb-down` | MIT | not a logo |
| `ic_vue_support_like` | Tabler Icons 3.60.0 `thumb-up` | MIT | not a logo |
| `ic_vue_support_like_dislike` | Tabler Icons 3.60.0 `heart-broken` | MIT | not a logo |
| `ic_vue_support_smileys` | Tabler Icons 3.60.0 `mood-smile` | MIT | not a logo |
| `ic_vue_support_star` | Tabler Icons 3.60.0 `star` | MIT | not a logo |
| `ic_vue_type_link` | Tabler Icons 3.60.0 `link` | MIT | not a logo |
| `ic_vue_type_link2` | Tabler Icons 3.60.0 `external-link` | MIT | not a logo |
| `ic_vue_type_paperclip` | Tabler Icons 3.60.0 `paperclip` | MIT | not a logo |
| `ic_vue_type_text` | Tabler Icons 3.60.0 `typography` | MIT | not a logo |
| `ic_vue_type_textalign_center` | Tabler Icons 3.60.0 `align-center` | MIT | not a logo |
| `ic_vue_type_textalign_justifycenter` | Tabler Icons 3.60.0 `align-center-justified` | MIT | not a logo |
| `ic_vue_type_textalign_left` | Tabler Icons 3.60.0 `align-left` | MIT | not a logo |
| `ic_vue_type_textalign_right` | Tabler Icons 3.60.0 `align-right` | MIT | not a logo |
| `ic_vue_weather_cloud` | Tabler Icons 3.60.0 `cloud` | MIT | not a logo |
| `ic_vue_weather_cold` | Tabler Icons 3.60.0 `snowflake` | MIT | not a logo |
| `ic_vue_weather_flash` | Tabler Icons 3.60.0 `cloud-storm` | MIT | not a logo |
| `ic_vue_weather_moon` | Tabler Icons 3.60.0 `moon` | MIT | not a logo |
| `ic_vue_weather_sun` | Tabler Icons 3.60.0 `sun` | MIT | not a logo |
| `ic_vue_weather_wind` | Tabler Icons 3.60.0 `wind` | MIT | not a logo |
<!-- picker-icons:end -->
