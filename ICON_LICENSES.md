# Icon licences

What the app's icons are, where they come from and under which terms. Logos are in [LOGO_LICENSES.md](LOGO_LICENSES.md).
This file records facts and open questions. It is not legal advice.

## Material Symbols (app chrome)

- Source: [Material Symbols](https://fonts.google.com/icons) (Google), Rounded style, weight 500, 24 dp.
- Licence: Apache License 2.0.
- Used as vector drawables (`ic_chrome_*` in `shared/ui/core/src/main/res/drawable`). See the ICO-01 notes in
  `docs/FERN_WALLET_MASTER_PLAN.md` for the list.

## Iconsax (the `ic_vue_*` drawables)

- What: 305 vector drawables named `ic_vue_*` in `shared/ui/core/src/main/res/drawable`, added in the Ivy Wallet
  history (commit `a041a135e`, 2024-04-05). Credited on the Attributions screen as "iconsax".
- Which set: the names and styles match the first Iconsax release (the "vuesax" set of about 6,000 icons).
  The repository does not record where the files were downloaded or which licence text applied then.
- Terms today (checked 2026-12-13): [docs.iconsax.io/license-and-terms/license](https://docs.iconsax.io/license-and-terms/license)
  describes a proprietary "Free" licence for that set. In short: free personal and commercial use inside a final
  product, attribution not required, modification allowed; resale, sublicensing and redistribution of loose icons
  are forbidden, and the licence is for one individual user and is not transferable. Embedding in source code
  is allowed only as part of the code, with no loose files.
- Older third-party listings describe the same set as MIT-licensed
  ([example](https://www.iconduck.com/sets/iconsax-icon-set/styles/bulk)). That was not confirmed against the original
  publisher, and it conflicts with the publisher's current wording.

### Open question (needs the owner)

Fern Wallet is published under GPL-3.0 and its source includes the 305 files as separate drawables. The Iconsax
Free licence forbids sublicensing and redistribution of loose icons and is personal to the person who downloaded
them. Whether shipping them in a GPL repository satisfies that is not settled by this file. Nothing here asserts a
violation; it asserts that the answer was not written down and that the terms are not an obvious fit.

Options, in order of effort:

1. Ask the publisher in writing whether open redistribution inside a GPL-3.0 app repository is allowed, and file
   the answer here.
2. Replace the 305 icons with Material Symbols Rounded (Apache-2.0) under the same resource names, so no call
   site changes. This is a visual change to every screen that uses them and needs golden review (Part B and C).

Until then the attribution stays on the Attributions screen. No icon was removed or replaced for this reason in
PR-10 Part A.

## Other icons

| Source | Used for | Licence |
|---|---|---|
| coolicons | a few chrome icons (see Attributions) | not re-verified here; check the upstream repository before relying on it |
| Simple Icons | bank brand glyphs | CC0 1.0 (see LOGO_LICENSES.md) |
| Category, onboarding and logo artwork | category picker, onboarding | inherited from the Ivy Wallet project (GPL-3.0); provenance of individual files not audited |

Categories use their own artwork and are never replaced by chrome icons.

## What the 305 Iconsax drawables are (checked 2026-12-13, PR-10 Part B)

Only 12 of the 305 `ic_vue_*` files were ever drawn as app chrome (Settings rows, the Home menu cards, the theme
switcher, Help and Support, the category sort button). Those 12 now use Material Symbols Rounded (`ic_chrome_*`).
The other 293 are the **icon picker's artwork**: `ChooseIconModal` lists them by name and categories and accounts
store the chosen name, so they are user data and must keep working. All 305 files stay, which also means the open
licence question above still stands for them.
