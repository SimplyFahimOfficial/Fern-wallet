# Icon licences

What the app's icons are, where they come from and under which terms. Logos are in [LOGO_LICENSES.md](LOGO_LICENSES.md).
This file records facts and open questions. It is not legal advice.

## Material Symbols (app chrome)

- Source: [Material Symbols](https://fonts.google.com/icons) (Google), Rounded style, weight 500, 24 dp.
- Licence: Apache License 2.0.
- Used as vector drawables (`ic_chrome_*` in `shared/ui/core/src/main/res/drawable`). See the ICO-01 notes in
  `docs/FERN_WALLET_MASTER_PLAN.md` for the list.

## Iconsax (the `ic_vue_*` drawables)

**Status: unresolved. Nothing was removed or changed for licensing reasons, and nothing may be until the owner decides.**

### What they are
- 305 vector drawables named `ic_vue_*` in `shared/ui/core/src/main/res/drawable`, added in the Ivy Wallet history
  (commit `a041a135e`, 2024-04-05) and credited on the Attributions screen as "iconsax". They are the first
  Iconsax release ("V1", the vuesax set of about 6,000 icons); the repository does not record where the files were
  downloaded or which licence text applied then.
- Only 12 were app chrome (replaced in PR-10 by Material Symbols). The other **293 are the icon picker's artwork**:
  `ChooseIconModal` lists all 305 by name, and a category or account stores the chosen name. They are user data.
  By group: crypto 61, brands 36, main 34, money 29, media 15, education 15, pc 14, messages 10, text 9, security 9,
  location 9, weather 7, transport 7, support 7, design 7, building 7, dev 6, shop 5, people 5, delivery 5,
  charts 5, files 3.

### What the publisher's terms say (read 2026-12-13)
Sources: [licence summary](https://docs.iconsax.io/license-and-terms/license) and the
[usage manifesto](https://docs.iconsax.io/license-and-terms/usage-manifesto) (last updated 2025-05-10).
- The icons are under Iconsax's own proprietary "Free" licence (the 6,000 V1 icons are free there). Personal and
  commercial use is allowed when the icons are *integrated into a final product*; attribution is not required;
  modification is allowed; the licence is for one individual and is not transferable.
- **Redistribution is forbidden**: offering or sharing icon files outside iconsax.io (loose SVGs, packs, font files),
  including standalone files to end users, is called an "absolute red line"; resale and sublicensing are forbidden;
  source-code integration is allowed "only as part of the code, with no loose files".
- V1 history: the V1 `.zip` is retired; downloads of the V1 icons from iconsax.io now fall under the V2 licence;
  the publisher says it will not chase static V1 libraries that were already published, and says that is *not* a
  general permission to redistribute. Terms "apply going forward"; past use stays under the terms it was made under.
- Older third-party listings call the same set MIT-licensed
  ([example](https://www.iconduck.com/sets/iconsax-icon-set/styles/bulk)). That was not confirmed with the
  publisher and conflicts with the publisher's current wording.

### Why it is not settled
Fern Wallet is GPL-3.0 and its public source contains the 305 files as separate drawables, which a reader can copy
out. GPL-3.0 lets every recipient redistribute, and the publisher's terms forbid redistributing loose icon files and
sublicensing. Whether a source repository of an app counts as "integrated as part of the code", and whether the
terms in force when the files were first obtained were more permissive, cannot be decided from the repository or
from this document. This is not legal advice and it does not assert a violation.

### What is preserved today
- All 305 files keep their names and artwork. A CI test (`scripts/ci/tests/test_icon_ids.py`) fails if the picker
  offers an ID without a file, or a file exists that the picker does not offer, so no later change can drop an ID
  a user may have stored.
- Stored IDs (and backups, which store the same names) are never rewritten.

### Safe migration strategy, if the answer is "no" (or the owner prefers not to depend on it)
1. **Ask first.** Write to the publisher for permission to distribute the 305 files inside a GPL-3.0 app repository;
   file the answer here. Until it arrives, change nothing.
2. **Replace artwork in place, never IDs.** Keep every file name and every picker ID. Swap only the vector data,
   one group per commit, in this order of preference: Material Symbols Rounded (Apache-2.0) for the general
   groups (about 208 icons), Simple Icons (CC0, as `LOGO_LICENSES.md` already does) for brands and crypto coins
   (97), a letter mark where no licensed artwork exists. Record each file's source and licence in this file.
3. **No data migration is needed**, because nothing stored changes. A user's category keeps its icon *name*; it
   just draws different (licensed) artwork. Tell users in the changelog, since the picker looks different.
4. **Guard it**: the CI ID test stays; add a Paparazzi golden of the picker per group and review each; keep
   `Icon` tint and size rules so layouts do not move.
5. **If time runs out before every icon is replaced**, ship the replaced groups and keep the rest, rather than
   deleting files (a missing file would break stored icons).

## Other icons

| Source | Used for | Licence |
|---|---|---|
| coolicons | a few chrome icons (see Attributions) | not re-verified here; check the upstream repository before relying on it |
| Simple Icons | bank brand glyphs | CC0 1.0 (see LOGO_LICENSES.md) |
| Category, onboarding and logo artwork | category picker, onboarding | inherited from the Ivy Wallet project (GPL-3.0); provenance of individual files not audited |

Categories use their own artwork and are never replaced by chrome icons.
