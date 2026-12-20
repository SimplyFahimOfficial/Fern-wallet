# Icon picker: before and after

One sheet per picker category (`before-after-*.png`): for each of the 305 stored icons the Iconsax original (left,
from `8a04ed80c`, the last commit before the replacement) and what the picker shows now (right). A "+" cell is one of
the 111 icons added with ICO-04. The artwork, licence and trademark verdict of every icon are in
[ICON_LICENSES.md](../../ICON_LICENSES.md); the mapping is `scripts/icons/picker_icons.tsv`.

The search states are Paparazzi snapshots, recorded by `IconPickerPaparazziTest`
(`temp/legacy-code/src/test/snapshots/images/`): the collapsed button, the empty bar, results above the bar and the
empty state, in light and dark. The keyboard is not part of a Paparazzi frame; `IconPickerSearchTest` checks that the
bar follows it.
