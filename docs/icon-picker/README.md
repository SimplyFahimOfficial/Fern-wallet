# Icon and logo picker

**Before and after** (`before-after-*.png`): one sheet per picker category. For each of the 305 stored icons it shows
the Iconsax original (left, from `8a04ed80c`, the last commit before the replacement) and what the picker shows now
(right). A "+" cell is one of the 111 icons added later. Regenerate them after any change of
`scripts/icons/picker_icons.tsv`. The artwork, licence and trademark verdict of every icon are in
[ICON_LICENSES.md](../../ICON_LICENSES.md).

**Screenshots of the one picker** (`screenshots/`, from `UnifiedPickerTest`, the account editor on Robolectric's
native graphics; set `FERN_SCREENSHOT_DIR` to rewrite them):

| File | Shows |
|---|---|
| `unified-picker.png` | The account editor's picker: custom image, initials, then the categories with the account's icon selected |
| `unified-picker-logos.png` | A category with its logos next to its icons |
| `search-expanded.png` | The search bar above the bottom edge, with logos and icons matching "bank" |
| `custom-image-selected.png` | An imported image (transparent left half, pink right half) selected, with Replace and Remove |

The search states of the icon-only picker (category and loan editors) are Paparazzi snapshots, recorded by
`IconPickerPaparazziTest` (`temp/legacy-code/src/test/snapshots/images/`). The keyboard is not part of either kind of
frame; `IconPickerSearchTest` and `IconPickerEntryPointsTest` check that the bar follows it and that it can be tapped.
