# Icon licences

What the app's icons are, where they come from and under which terms. Logos are in [LOGO_LICENSES.md](LOGO_LICENSES.md).
This file records facts and open questions. It is not legal advice.

## Material Symbols (app chrome)

- Source: [Material Symbols](https://fonts.google.com/icons) (Google), Rounded style, weight 500, 24 dp.
- Licence: Apache License 2.0.
- Used as vector drawables (`ic_chrome_*` in `shared/ui/core/src/main/res/drawable`). See the ICO-01 notes in
  `docs/FERN_WALLET_MASTER_PLAN.md` for the list.

## Icon picker artwork (the `ic_vue_*` drawables)

**Status: resolved (ICO-02).** No Iconsax artwork is left in the app. The 305 files keep their names, because a
category or account stores the name it was given (`docs/compat/icon-ids.txt`); only the vector data changed.

- **History.** The files were Iconsax V1 icons ("vuesax"), added in the Ivy Wallet history (commit `a041a135e`).
  Iconsax's current terms forbid redistributing loose icon files and sublicensing
  ([licence](https://docs.iconsax.io/license-and-terms/license), read 2026-12-13), which a GPL-3.0 source
  repository does. They were replaced instead of being relicensed; Git history still holds the old files.
- **Sources** (one per file, listed below; regenerate with `scripts/icons/replace_picker_icons.py`, mapping and
  verdicts in `scripts/icons/picker_icons.tsv`). No file is generated text: there are no initials and no ticker
  placeholders.
  - 261 [Material Symbols](https://github.com/google/material-design-icons) Rounded, weight 500, outlined, from
    commit `10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7`, Apache License 2.0 (the style of the app chrome): 209
    pictograms, the Android robot, and 51 stand-ins for logos that may not be bundled (below).
  - 9 [Simple Icons](https://simpleicons.org) 16.36.0 glyphs (CC0 1.0 data): Apple, Behance, Blogger, Framer, Xiaomi
    and OKX (no guidelines or licence recorded for them), and the CSS, HTML5 and JavaScript logos, whose owners
    license the artwork.
  - 35 [cryptocurrency-icons](https://github.com/spothq/cryptocurrency-icons) 0.18.1 `svg/black` coin glyphs, CC0
    1.0 (the package's `LICENSE.md`), for coins Simple Icons records no restriction for.
- **Per-asset check (replaces the old "CC0 only" rule).** A logo is bundled only when both parts hold:
  1. *redistribution*: the artwork is under a licence that allows modified redistribution in a GPL-3.0 project
     (CC0, MIT, CC BY, or the owner's own grant), checked against the licence file or the owner's page; and
  2. *trademark*: the owner's published terms don't require the unmodified official asset, recolouring limits or
     permission. The picker tints every icon with a theme or category colour and a glyph may be redrawn, so a logo
     whose owner allows only its official colours or files can't ship, even if the shape is offered on its own.
  Anything else is a *fallback*: a pictogram with the same meaning (a kanban board for Trello, a basketball for
  Dribbble) stands in, and the row says why. A page that could not be retrieved (403, 404, 429, JavaScript-only)
  counts as unverified, so its logo is not bundled. The verdict of every row is in the table below and in
  `picker_icons.tsv`.
- **What was checked, 2026-12** (owner's pages read, quotes in the table):
  - *Licensed:* the Android robot ("can be reproduced and/or modified" with the line below), the HTML5 logo
    (CC BY 3.0), the CSS logo (CC0 1.0), the JavaScript logo (MIT).
  - *Fallback because the terms forbid it:* Bootstrap, Dropbox, Facebook, Figma, Google, Google Drive, Google Play,
    Messenger, Odnoklassniki, Polygon, WhatsApp (modification, recolouring or "official assets only"), Cardano ("do
    not recolor the logo outside brand colors"), Trello,
    Spotify, Hedera, Chainlink, Python, Slack (use is conditional or for other purposes), Monero (CC BY-SA 4.0).
  - *Fallback because the terms could not be retrieved:* Adobe (Illustrator, Photoshop, XD), Dribbble, PayPal,
    Snapchat, Twitch, Windows, YouTube, Zoom, Dash, Litecoin, Polkadot, Solana, Stellar, Tether.
  - *Fallback because no artwork exists* in the allowed sources: UI8, Vuesax and 14 coins (Autonio, BUSD, Celo,
    Celsius, Educare, FTX Token, HEX, Huobi Token, Ocean Protocol, PolySwarm, THORChain, Velas, Wing, ZelCash).
  The Material `android` glyph is Google's own pictogram of the robot; the unchanged Apache-2.0 licence applies to
  the file, and the robot's licence is the one that needs the credit below.
- **Required credits** (also on the Attributions screen):
  - Android robot: "The Android robot is reproduced or modified from work created and shared by Google and used
    according to terms described in the Creative Commons 3.0 Attribution License." (CC BY 3.0, <https://creativecommons.org/licenses/by/3.0/>)
  - HTML5 logo: by the W3C, [CC BY 3.0](https://www.w3.org/html/logo/).
  - JavaScript logo (<https://github.com/voodootikigod/logo.js>): MIT, notice below.
  - CSS logo: CC0 1.0 (<https://github.com/CSS-Next/logo.css>), no credit required.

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
- Brand and coin marks are trademarks of their owners and only identify what the user's category or account is
  about (nominative use), with no endorsement implied. A logo whose owner objects can be swapped by changing its
  row to a fallback and running the generator.
- **Not re-audited here:** the other Simple Icons and cryptocurrency-icons glyphs (Apple, Behance, Blogger, Framer,
  Xiaomi, OKX and 35 coins) were bundled under the earlier rule (no guideline or licence recorded in Simple Icons); the
  generator still enforces it for every `unrestricted` row.
- **Guarded by** `scripts/ci/tests/test_icon_ids.py` (every stored ID still resolves and is offered) and
  `scripts/ci/tests/test_picker_icon_sources.py` (one verdict and its evidence per row, no generated text, no brand
  or coin on a Material Symbol except as a fallback, every file byte for byte what the generator wrote per
  `scripts/icons/picker_icons.sha256`).

## Other icons

| Source | Used for | Licence |
|---|---|---|
| coolicons | a few chrome icons (see Attributions) | not re-verified here; check the upstream repository before relying on it |
| Simple Icons | bank brand glyphs | CC0 1.0 (see LOGO_LICENSES.md) |
| Category, onboarding and logo artwork | category picker, onboarding | inherited from the Ivy Wallet project (GPL-3.0); provenance of individual files not audited |

Categories use their own artwork and are never replaced by chrome icons.

<!-- picker-icons:begin (generated by scripts/icons/replace_picker_icons.py) -->
Material Symbols from google/material-design-icons at `10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7`.

| ID | Artwork | Licence | Trademark and redistribution check |
|---|---|---|---|
| `ic_vue_building_bank` | Material Symbols Rounded `account_balance`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_building_building` | Material Symbols Rounded `apartment`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_building_building1` | Material Symbols Rounded `domain`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_building_buildings` | Material Symbols Rounded `location_city`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_building_courthouse` | Material Symbols Rounded `balance`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_building_hospital` | Material Symbols Rounded `local_hospital`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_building_house` | Material Symbols Rounded `house`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_chart_chart` | Material Symbols Rounded `bar_chart`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_chart_diagram` | Material Symbols Rounded `show_chart`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_chart_graph` | Material Symbols Rounded `signal_cellular_alt`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_chart_status_up` | Material Symbols Rounded `analytics`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_chart_trend_up` | Material Symbols Rounded `trending_up`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_delivery_box` | Material Symbols Rounded `inventory_2`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_delivery_box1` | Material Symbols Rounded `package_2`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_delivery_package` | Material Symbols Rounded `deployed_code`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_delivery_receive` | Material Symbols Rounded `move_to_inbox`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_delivery_truck` | Material Symbols Rounded `local_shipping`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_design_bezier` | Material Symbols Rounded `line_curve`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_design_brush` | Material Symbols Rounded `brush`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_design_color_swatch` | Material Symbols Rounded `palette`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_design_magicpen` | Material Symbols Rounded `wand_stars`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_design_roller` | Material Symbols Rounded `format_paint`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_design_scissors` | Material Symbols Rounded `content_cut`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_design_tool_pen` | Material Symbols Rounded `stylus_fountain_pen`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_dev_arrow` | Material Symbols Rounded `arrow_split`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_dev_code` | Material Symbols Rounded `code`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_dev_data` | Material Symbols Rounded `database`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_dev_hashtag` | Material Symbols Rounded `tag`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_dev_hierarchy` | Material Symbols Rounded `family_history`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_dev_relation` | Material Symbols Rounded `account_tree`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_award` | Material Symbols Rounded `military_tech`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_book` | Material Symbols Rounded `menu_book`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_bookmark` | Material Symbols Rounded `bookmark`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_briefcase` | Material Symbols Rounded `work`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_calculator` | Material Symbols Rounded `calculate`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_glass` | Material Symbols Rounded `science`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_graduate_cap` | Material Symbols Rounded `school`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_magazine` | Material Symbols Rounded `newspaper`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_note` | Material Symbols Rounded `sticky_note_2`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_omega` | Material Symbols Rounded `functions`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_pen` | Material Symbols Rounded `edit_square`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_planer` | Material Symbols Rounded `event_note`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_ruler_pen` | Material Symbols Rounded `design_services`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_telescope` | Material Symbols Rounded `planet`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_edu_todo` | Material Symbols Rounded `checklist`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_files_folder` | Material Symbols Rounded `folder`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_files_folder_cloud` | Material Symbols Rounded `drive_folder_upload`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_files_folder_favorite` | Material Symbols Rounded `folder_special`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_discover` | Material Symbols Rounded `explore`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_global` | Material Symbols Rounded `public`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_global_edit` | Material Symbols Rounded `language`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_global_search` | Material Symbols Rounded `travel_explore`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_location` | Material Symbols Rounded `location_on`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_map` | Material Symbols Rounded `map`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_map1` | Material Symbols Rounded `pin_drop`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_radar` | Material Symbols Rounded `radar`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_location_routing` | Material Symbols Rounded `route`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_archive` | Material Symbols Rounded `archive`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_battery_charging` | Material Symbols Rounded `battery_charging_full`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_battery_half` | Material Symbols Rounded `battery_4_bar`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_broom` | Material Symbols Rounded `cleaning_services`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_cake` | Material Symbols Rounded `cake`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_calendar` | Material Symbols Rounded `calendar_month`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_clock` | Material Symbols Rounded `schedule`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_coffee` | Material Symbols Rounded `coffee`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_crown` | Material Symbols Rounded `crown`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_cup` | Material Symbols Rounded `trophy`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_emoji_happy` | Material Symbols Rounded `sentiment_satisfied`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_emoji_normal` | Material Symbols Rounded `sentiment_neutral`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_emoji_sad` | Material Symbols Rounded `sentiment_dissatisfied`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_flash` | Material Symbols Rounded `bolt`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_gift` | Material Symbols Rounded `redeem`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_glass` | Material Symbols Rounded `eyeglasses`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_home` | Material Symbols Rounded `home`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_home_safe` | Material Symbols Rounded `shield_with_house`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_home_wifi` | Material Symbols Rounded `wifi_home`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_judge` | Material Symbols Rounded `gavel`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_lamp` | Material Symbols Rounded `light`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_lamp_charge` | Material Symbols Rounded `emoji_objects`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_lifebuoy` | Material Symbols Rounded `support`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_milk` | Material Symbols Rounded `local_drink`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_notification` | Material Symbols Rounded `notifications`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_pet` | Material Symbols Rounded `pets`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_reserve` | Material Symbols Rounded `room_service`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_send` | Material Symbols Rounded `send`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_share` | Material Symbols Rounded `share`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_signpost` | Material Symbols Rounded `signpost`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_sport` | Material Symbols Rounded `fitness_center`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_timer` | Material Symbols Rounded `hourglass`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_trash` | Material Symbols Rounded `delete`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_main_tree` | Material Symbols Rounded `park`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_camera` | Material Symbols Rounded `videocam`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_film` | Material Symbols Rounded `theaters`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_film_play` | Material Symbols Rounded `smart_display`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_image` | Material Symbols Rounded `image`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_microphone` | Material Symbols Rounded `mic`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_mountains` | Material Symbols Rounded `landscape`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_music` | Material Symbols Rounded `music_note`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_photocamera` | Material Symbols Rounded `photo_camera`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_play` | Material Symbols Rounded `play_circle`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_scissors` | Material Symbols Rounded `movie_edit`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_screenmirroring` | Material Symbols Rounded `screen_share`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_setting` | Material Symbols Rounded `tune`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_speaker` | Material Symbols Rounded `volume_up`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_subtitle` | Material Symbols Rounded `subtitles`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_media_voice` | Material Symbols Rounded `graphic_eq`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_device_msg` | Material Symbols Rounded `sms`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_direct` | Material Symbols Rounded `inbox`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_edit` | Material Symbols Rounded `edit`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_letter` | Material Symbols Rounded `mail`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_msg` | Material Symbols Rounded `chat_bubble`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_msg_favorite` | Material Symbols Rounded `reviews`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_msg_notification` | Material Symbols Rounded `mark_unread_chat_alt`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_msg_search` | Material Symbols Rounded `manage_search`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_msg_text` | Material Symbols Rounded `chat`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_messages_msgs` | Material Symbols Rounded `forum`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_archive` | Material Symbols Rounded `all_inbox`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_bitcoin_refresh` | Material Symbols Rounded `currency_exchange`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_buy_bitcoin` | Material Symbols Rounded `currency_bitcoin`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_buy_crypto` | Material Symbols Rounded `token`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_card` | Material Symbols Rounded `credit_card`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_card_bitcoin` | Material Symbols Rounded `payment_card`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_card_coin` | Material Symbols Rounded `credit_score`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_card_receive` | Material Symbols Rounded `add_card`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_card_send` | Material Symbols Rounded `contactless`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_coins` | Material Symbols Rounded `toll`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_discount` | Material Symbols Rounded `percent_discount`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_dollar` | Material Symbols Rounded `attach_money`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_math` | Material Symbols Rounded `exposure`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_percentage` | Material Symbols Rounded `percent`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_receipt_discount` | Material Symbols Rounded `request_quote`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_receipt_empty` | Material Symbols Rounded `receipt`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_receipt_items` | Material Symbols Rounded `receipt_long`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_recive` | Material Symbols Rounded `paid`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_security_card` | Material Symbols Rounded `shield_card`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_send` | Material Symbols Rounded `send_money`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_tag` | Material Symbols Rounded `sell`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_ticket` | Material Symbols Rounded `confirmation_number`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_ticket_discount` | Material Symbols Rounded `loyalty`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_ticket_star` | Material Symbols Rounded `local_activity`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_transfer` | Material Symbols Rounded `swap_horiz`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_wallet` | Material Symbols Rounded `wallet`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_wallet_cards` | Material Symbols Rounded `account_balance_wallet`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_wallet_empty` | Material Symbols Rounded `money_off`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_money_wallet_money` | Material Symbols Rounded `payments`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_bluetooth` | Material Symbols Rounded `bluetooth`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_charging` | Material Symbols Rounded `power`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_cpu` | Material Symbols Rounded `memory`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_game` | Material Symbols Rounded `sports_esports`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_gameboy` | Material Symbols Rounded `videogame_asset`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_headphone` | Material Symbols Rounded `headphones`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_monitor` | Material Symbols Rounded `monitor`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_phone` | Material Symbols Rounded `smartphone`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_phone_call` | Material Symbols Rounded `call`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_printer` | Material Symbols Rounded `print`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_setting` | Material Symbols Rounded `settings`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_speaker` | Material Symbols Rounded `speaker`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_watch` | Material Symbols Rounded `watch`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_pc_wifi` | Material Symbols Rounded `wifi`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_people_2persons` | Material Symbols Rounded `group`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_people_people` | Material Symbols Rounded `groups`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_people_person` | Material Symbols Rounded `person`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_people_person_search` | Material Symbols Rounded `person_search`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_people_person_tag` | Material Symbols Rounded `badge`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_alarm` | Material Symbols Rounded `siren`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_eye` | Material Symbols Rounded `visibility`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_key` | Material Symbols Rounded `key`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_lock` | Material Symbols Rounded `lock`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_password` | Material Symbols Rounded `password`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_radar` | Material Symbols Rounded `track_changes`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_shield` | Material Symbols Rounded `shield`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_shield_person` | Material Symbols Rounded `shield_person`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_security_shield_security` | Material Symbols Rounded `verified_user`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_shop_bag` | Material Symbols Rounded `shopping_bag`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_shop_bag1` | Material Symbols Rounded `local_mall`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_shop_barcode` | Material Symbols Rounded `barcode`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_shop_cart` | Material Symbols Rounded `shopping_cart`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_shop_shop` | Material Symbols Rounded `storefront`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_support_dislike` | Material Symbols Rounded `thumb_down`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_support_heart` | Material Symbols Rounded `favorite`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_support_like` | Material Symbols Rounded `thumb_up`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_support_like_dislike` | Material Symbols Rounded `thumbs_up_down`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_support_medal` | Material Symbols Rounded `workspace_premium`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_support_smileys` | Material Symbols Rounded `mood`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_support_star` | Material Symbols Rounded `star`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_transport_airplane` | Material Symbols Rounded `flight`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_transport_bus` | Material Symbols Rounded `directions_bus`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_transport_car` | Material Symbols Rounded `directions_car`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_transport_car_wash` | Material Symbols Rounded `local_car_wash`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_transport_gas` | Material Symbols Rounded `local_gas_station`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_transport_ship` | Material Symbols Rounded `directions_boat`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_transport_train` | Material Symbols Rounded `train`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_link` | Material Symbols Rounded `link`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_link2` | Material Symbols Rounded `link_2`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_paperclip` | Material Symbols Rounded `attach_file`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_text` | Material Symbols Rounded `text_fields`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_textalign_center` | Material Symbols Rounded `format_align_center`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_textalign_justifycenter` | Material Symbols Rounded `format_align_justify`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_textalign_left` | Material Symbols Rounded `format_align_left`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_textalign_right` | Material Symbols Rounded `format_align_right`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_type_translate` | Material Symbols Rounded `translate`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_weather_cloud` | Material Symbols Rounded `cloud`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_weather_cold` | Material Symbols Rounded `ac_unit`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_weather_drop` | Material Symbols Rounded `water_drop`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_weather_flash` | Material Symbols Rounded `thunderstorm`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_weather_moon` | Material Symbols Rounded `bedtime`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_weather_sun` | Material Symbols Rounded `sunny`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_weather_wind` | Material Symbols Rounded `air`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_brands_android` | Material Symbols Rounded `android`, wght 500 | Apache-2.0 | licensed: https://developer.android.com/distribute/marketing-tools/brand-guidelines (Android robot: "can be reproduced and/or modified" with the CC BY 3.0 attribution line, kept in ICON_LICENSES.md and the Attributions screen) |
| `ic_vue_brands_apple` | Simple Icons 16.36.0 `apple.svg` | CC0-1.0 (icon data) | Simple Icons `apple`: no guidelines or licence recorded |
| `ic_vue_brands_be` | Simple Icons 16.36.0 `behance.svg` | CC0-1.0 (icon data) | Simple Icons `behance`: no guidelines or licence recorded |
| `ic_vue_brands_blogger` | Simple Icons 16.36.0 `blogger.svg` | CC0-1.0 (icon data) | Simple Icons `blogger`: no guidelines or licence recorded |
| `ic_vue_brands_bootsrap` | Material Symbols Rounded `responsive_layout`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://getbootstrap.com/docs/5.3/about/brand/ ("Do not modify our logos in any way") |
| `ic_vue_brands_dribbble` | Material Symbols Rounded `sports_basketball`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://dribbble.com/branding returned 404; no terms to check |
| `ic_vue_brands_drive` | Material Symbols Rounded `add_to_drive`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://about.google/brand-resource-center/brand-elements/ (Google logos must not be modified; product icons need permission via the Partner Marketing Hub) |
| `ic_vue_brands_dropbox` | Material Symbols Rounded `inventory`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.dropbox.com/branding ("don't edit, change, distort, recolor ... or otherwise modify" the logos; check in before use on products) |
| `ic_vue_brands_facebook` | Material Symbols Rounded `diversity_3`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://about.meta.com/brand/resources/facebook/logo ("The logo must be complete and unaltered"; the "f" alone is not allowed) |
| `ic_vue_brands_figma` | Material Symbols Rounded `shapes`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.figma.com/using-the-figma-brand/ ("Don't modify our marks in any way") |
| `ic_vue_brands_framer` | Simple Icons 16.36.0 `framer.svg` | CC0-1.0 (icon data) | Simple Icons `framer`: no guidelines or licence recorded |
| `ic_vue_brands_google` | Material Symbols Rounded `search`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://about.google/brand-resource-center/brand-elements/ ("Don't ... modify the Google G in any way, including changing the color") |
| `ic_vue_brands_google_play` | Material Symbols Rounded `shop`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://developer.android.com/distribute/marketing-tools/brand-guidelines ("Google Play" name and icon allowed only with devices licensed to access Google Play) |
| `ic_vue_brands_html3` | Simple Icons 16.36.0 `css.svg` | CC0-1.0 (icon data) over the owner's licence | licensed: https://github.com/CSS-Next/logo.css (CC0 1.0 logo; LICENSE file checked) |
| `ic_vue_brands_html5` | Simple Icons 16.36.0 `html5.svg` | CC0-1.0 (icon data) over the owner's licence | licensed: https://www.w3.org/html/logo/ (CC BY 3.0, "free to use and reimagine"; credited in ICON_LICENSES.md and the Attributions screen) |
| `ic_vue_brands_illustrator` | Material Symbols Rounded `polyline`, wght 500 | Apache-2.0 | fallback, no logo bundled: Adobe product icons: no redistribution terms retrieved; Simple Icons has no entry |
| `ic_vue_brands_js` | Simple Icons 16.36.0 `javascript.svg` | CC0-1.0 (icon data) over the owner's licence | licensed: https://github.com/voodootikigod/logo.js (MIT, Copyright (c) 2011 Christopher Williams; LICENSE file checked, credited in the Attributions screen) |
| `ic_vue_brands_messenger` | Material Symbols Rounded `mark_chat_read`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://about.meta.com/brand/resources/facebook/messenger-icon (permission is needed to use the Messenger icon) |
| `ic_vue_brands_ok` | Material Symbols Rounded `diversity_1`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://insideok.ru/brandbook (only the provided versions of the sign and logo may be used) |
| `ic_vue_brands_paypal` | Material Symbols Rounded `price_check`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://newsroom.paypal-corp.com/media-resources returned 403; no terms to check |
| `ic_vue_brands_photoshop` | Material Symbols Rounded `photo_library`, wght 500 | Apache-2.0 | fallback, no logo bundled: Adobe product icons: no redistribution terms retrieved; Simple Icons has no entry |
| `ic_vue_brands_python` | Material Symbols Rounded `terminal`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.python.org/community/logos/ (logo use is invited to show suitability for or implementation in Python, not to label a category) |
| `ic_vue_brands_slack` | Material Symbols Rounded `workspaces`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://slack.com/media-kit (use is conditional on guidelines Slack may change at will; the guideline text could not be retrieved) |
| `ic_vue_brands_snapchat` | Material Symbols Rounded `add_a_photo`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.snapchat.com/brand-guidelines is JavaScript-only; no terms retrieved |
| `ic_vue_brands_spotify` | Material Symbols Rounded `library_music`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://developer.spotify.com/documentation/general/design-and-branding/ (the logo is for partner integrations, as the provided assets, uncropped) |
| `ic_vue_brands_trello` | Material Symbols Rounded `view_kanban`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://atlassian.design/foundations/logos (use the official assets; never deconstruct them) |
| `ic_vue_brands_triangle` | Material Symbols Rounded `change_history`, wght 500 | Apache-2.0 | not a logo |
| `ic_vue_brands_twitch` | Material Symbols Rounded `live_tv`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://brand.twitch.tv is JavaScript-only; no terms retrieved |
| `ic_vue_brands_ui8` | Material Symbols Rounded `stacks`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork under a retrievable licence (not in Simple Icons, Tabler, Font Awesome Free or Devicon) |
| `ic_vue_brands_vuesax` | Material Symbols Rounded `widgets`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork under a retrievable licence (not in Simple Icons, Tabler, Font Awesome Free or Devicon) |
| `ic_vue_brands_whatsapp` | Material Symbols Rounded `phone_in_talk`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://about.meta.com/brand/resources/whatsapp/whatsapp-brand (use only the logos on WhatsApp's brand site; do not change their colors) |
| `ic_vue_brands_windows` | Material Symbols Rounded `window`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.microsoft.com/en-us/legal/intellectualproperty/trademarks returned 403; no terms to check |
| `ic_vue_brands_xd` | Material Symbols Rounded `devices`, wght 500 | Apache-2.0 | fallback, no logo bundled: Adobe product icons: no redistribution terms retrieved; Simple Icons has no entry |
| `ic_vue_brands_xiaomi` | Simple Icons 16.36.0 `xiaomi.svg` | CC0-1.0 (icon data) | Simple Icons `xiaomi`: no guidelines or licence recorded |
| `ic_vue_brands_youtube` | Material Symbols Rounded `video_library`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.youtube.com/howyoutubeworks/resources/brand-resources/ is JavaScript-only; no terms retrieved |
| `ic_vue_brands_zoom` | Material Symbols Rounded `video_call`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://brand.zoom.us/usage-legal/ is JavaScript-only; no terms retrieved |
| `ic_vue_crypto_aave` | cryptocurrency-icons 0.18.1 `svg/black/aave.svg` | CC0-1.0 | Simple Icons `aave`: no guidelines or licence recorded |
| `ic_vue_crypto_ankr` | cryptocurrency-icons 0.18.1 `svg/black/ankr.svg` | CC0-1.0 | Simple Icons `ankr`: no guidelines or licence recorded |
| `ic_vue_crypto_augur` | cryptocurrency-icons 0.18.1 `svg/black/rep.svg` | CC0-1.0 | Simple Icons `augur`: no guidelines or licence recorded |
| `ic_vue_crypto_autonio` | Material Symbols Rounded `smart_toy`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_avalanche` | cryptocurrency-icons 0.18.1 `svg/black/avax.svg` | CC0-1.0 | Simple Icons `avalanche`: no guidelines or licence recorded |
| `ic_vue_crypto_binance_coin` | cryptocurrency-icons 0.18.1 `svg/black/bnb.svg` | CC0-1.0 | Simple Icons `binance`: no guidelines or licence recorded |
| `ic_vue_crypto_binance_usd` | Material Symbols Rounded `local_atm`, wght 500 | Apache-2.0 | fallback, no logo bundled: no BUSD artwork in cryptocurrency-icons; the Binance mark is already used by BNB |
| `ic_vue_crypto_bitcoin` | cryptocurrency-icons 0.18.1 `svg/black/btc.svg` | CC0-1.0 | Simple Icons `bitcoin`: no guidelines or licence recorded |
| `ic_vue_crypto_cardano` | Material Symbols Rounded `flare`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://cardano.org/brand-assets/ ("Do not recolor the logo outside brand colors"; the picker tints every icon with the theme or category colour, so only the official black/white variants could ship) |
| `ic_vue_crypto_celo` | Material Symbols Rounded `mobile_friendly`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_celsius_` | Material Symbols Rounded `thermostat`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_chainlink` | Material Symbols Rounded `view_in_ar`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://chain.link/brand-assets (use of the logos must follow the Chainlink Trademark Guidelines, not retrieved) |
| `ic_vue_crypto_civic` | cryptocurrency-icons 0.18.1 `svg/black/cvc.svg` | CC0-1.0 | Simple Icons `civic`: no guidelines or licence recorded |
| `ic_vue_crypto_dai` | cryptocurrency-icons 0.18.1 `svg/black/dai.svg` | CC0-1.0 | Simple Icons `dai`: no guidelines or licence recorded |
| `ic_vue_crypto_dash` | Material Symbols Rounded `speed`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.dash.org/brand-guidelines/ (no logo-use terms in the retrievable text) |
| `ic_vue_crypto_decred` | cryptocurrency-icons 0.18.1 `svg/black/dcr.svg` | CC0-1.0 | Simple Icons `decred`: no guidelines or licence recorded |
| `ic_vue_crypto_dent` | cryptocurrency-icons 0.18.1 `svg/black/dent.svg` | CC0-1.0 | Simple Icons `dent`: no guidelines or licence recorded |
| `ic_vue_crypto_educare` | Material Symbols Rounded `cast_for_education`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_emercoin` | cryptocurrency-icons 0.18.1 `svg/black/emc.svg` | CC0-1.0 | Simple Icons `emercoin`: no guidelines or licence recorded |
| `ic_vue_crypto_enjin_coin` | cryptocurrency-icons 0.18.1 `svg/black/enj.svg` | CC0-1.0 | Simple Icons `enjin`: no guidelines or licence recorded |
| `ic_vue_crypto_eos` | cryptocurrency-icons 0.18.1 `svg/black/eos.svg` | CC0-1.0 | Simple Icons `eos`: no guidelines or licence recorded |
| `ic_vue_crypto_ethereum` | cryptocurrency-icons 0.18.1 `svg/black/eth.svg` | CC0-1.0 | Simple Icons `ethereum`: no guidelines or licence recorded |
| `ic_vue_crypto_ethereum_classic` | cryptocurrency-icons 0.18.1 `svg/black/etc.svg` | CC0-1.0 | Simple Icons `ethereumclassic`: no guidelines or licence recorded |
| `ic_vue_crypto_ftx_token` | Material Symbols Rounded `candlestick_chart`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_graph` | cryptocurrency-icons 0.18.1 `svg/black/grt.svg` | CC0-1.0 | Simple Icons `thegraph`: no guidelines or licence recorded |
| `ic_vue_crypto_harmony` | cryptocurrency-icons 0.18.1 `svg/black/one.svg` | CC0-1.0 | Simple Icons `harmony`: no guidelines or licence recorded |
| `ic_vue_crypto_hedera_hashgraph` | Material Symbols Rounded `device_hub`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://brand.hedera.com (the marks may be used only as the guidelines permit; anything else needs written permission) |
| `ic_vue_crypto_hex` | Material Symbols Rounded `hexagon`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_huobi_token` | Material Symbols Rounded `sync_alt`, wght 500 | Apache-2.0 | fallback, no logo bundled: no Huobi Token artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_icon` | cryptocurrency-icons 0.18.1 `svg/black/icx.svg` | CC0-1.0 | Simple Icons `icon`: no guidelines or licence recorded |
| `ic_vue_crypto_iost` | cryptocurrency-icons 0.18.1 `svg/black/iost.svg` | CC0-1.0 | Simple Icons `iost`: no guidelines or licence recorded |
| `ic_vue_crypto_kyber_network` | cryptocurrency-icons 0.18.1 `svg/black/knc.svg` | CC0-1.0 | Simple Icons `kybernetwork`: no guidelines or licence recorded |
| `ic_vue_crypto_litecoin` | Material Symbols Rounded `diamond`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://litecoin-foundation.org/litecoin-branding-guidelines/ returned 403; no terms to check |
| `ic_vue_crypto_maker` | cryptocurrency-icons 0.18.1 `svg/black/mkr.svg` | CC0-1.0 | Simple Icons `maker`: no guidelines or licence recorded |
| `ic_vue_crypto_monero` | Material Symbols Rounded `visibility_off`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://www.getmonero.org/press-kit/ (Simple Icons records CC BY-SA 4.0 for the logo; share-alike on a bundled drawable is not taken on) |
| `ic_vue_crypto_nebulas` | cryptocurrency-icons 0.18.1 `svg/black/nas.svg` | CC0-1.0 | Simple Icons `nebulas`: no guidelines or licence recorded |
| `ic_vue_crypto_nem` | cryptocurrency-icons 0.18.1 `svg/black/xem.svg` | CC0-1.0 | Simple Icons `nem`: no guidelines or licence recorded |
| `ic_vue_crypto_nexo` | cryptocurrency-icons 0.18.1 `svg/black/nexo.svg` | CC0-1.0 | Simple Icons `nexo`: no guidelines or licence recorded |
| `ic_vue_crypto_ocean_protocol` | Material Symbols Rounded `water`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_okb` | Simple Icons 16.36.0 `okx.svg` | CC0-1.0 (icon data) | Simple Icons `okx`: no guidelines or licence recorded |
| `ic_vue_crypto_ontology` | cryptocurrency-icons 0.18.1 `svg/black/ont.svg` | CC0-1.0 | Simple Icons `ontology`: no guidelines or licence recorded |
| `ic_vue_crypto_polkadot` | Material Symbols Rounded `scatter_plot`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://polkadot.network/brand-assets/ (no logo-use terms in the retrievable text) |
| `ic_vue_crypto_polygon` | Material Symbols Rounded `pentagon`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://polygon.technology/brandguidelines ("our logo shouldn't be altered in any way") |
| `ic_vue_crypto_polyswarm` | Material Symbols Rounded `pest_control`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_quant` | cryptocurrency-icons 0.18.1 `svg/black/qnt.svg` | CC0-1.0 | Simple Icons `quant`: no guidelines or licence recorded |
| `ic_vue_crypto_siacoin` | cryptocurrency-icons 0.18.1 `svg/black/sc.svg` | CC0-1.0 | Simple Icons `sia`: no guidelines or licence recorded |
| `ic_vue_crypto_solana` | Material Symbols Rounded `reorder`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://solana.com/branding returned 429; no terms to check |
| `ic_vue_crypto_stacks` | cryptocurrency-icons 0.18.1 `svg/black/stx.svg` | CC0-1.0 | Simple Icons `stacks`: no guidelines or licence recorded |
| `ic_vue_crypto_stellar` | Material Symbols Rounded `stars`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://stellar.org/brand-resources is JavaScript-only; no terms retrieved |
| `ic_vue_crypto_tenx` | cryptocurrency-icons 0.18.1 `svg/black/pay.svg` | CC0-1.0 | Simple Icons `tenx`: no guidelines or licence recorded |
| `ic_vue_crypto_tether` | Material Symbols Rounded `equal`, wght 500 | Apache-2.0 | fallback, no logo bundled: https://tether.to/branding/ is JavaScript-only; no terms retrieved |
| `ic_vue_crypto_theta` | cryptocurrency-icons 0.18.1 `svg/black/theta.svg` | CC0-1.0 | Simple Icons `theta`: no guidelines or licence recorded |
| `ic_vue_crypto_thorchain` | Material Symbols Rounded `electric_bolt`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_trontron` | cryptocurrency-icons 0.18.1 `svg/black/trx.svg` | CC0-1.0 | Simple Icons `tron`: no guidelines or licence recorded |
| `ic_vue_crypto_usd_coin` | cryptocurrency-icons 0.18.1 `svg/black/usdc.svg` | CC0-1.0 | Simple Icons `usdcoin`: no guidelines or licence recorded |
| `ic_vue_crypto_velas` | Material Symbols Rounded `sailing`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_vibe` | cryptocurrency-icons 0.18.1 `svg/black/vibe.svg` | CC0-1.0 | Simple Icons `vibe`: no guidelines or licence recorded |
| `ic_vue_crypto_wanchain` | cryptocurrency-icons 0.18.1 `svg/black/wan.svg` | CC0-1.0 | Simple Icons `wanchain`: no guidelines or licence recorded |
| `ic_vue_crypto_wing` | Material Symbols Rounded `paragliding`, wght 500 | Apache-2.0 | fallback, no logo bundled: no artwork in cryptocurrency-icons or Simple Icons |
| `ic_vue_crypto_xrp` | cryptocurrency-icons 0.18.1 `svg/black/xrp.svg` | CC0-1.0 | Simple Icons `xrp`: no guidelines or licence recorded |
| `ic_vue_crypto_zel` | Material Symbols Rounded `cloud_sync`, wght 500 | Apache-2.0 | fallback, no logo bundled: no ZelCash/Flux coin artwork in cryptocurrency-icons or Simple Icons (its "flux" entry is the CNCF GitOps project) |
<!-- picker-icons:end -->
