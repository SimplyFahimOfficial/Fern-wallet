# Account and credit card editors: before and after (PR-16)

Rendered by the real composables with Robolectric (native graphics), 393 x 900 dp, light theme. "Before" is commit
`39bb52500` (the previous state of this PR); the unified selector, the expanded search and the custom image are
unchanged by this part of the PR, so their "before" are the earlier screenshots of `docs/icon-picker/screenshots`.
Screens that did not exist before (bank selector, card design gallery) have only an "after". These are not photos of a
device: nothing here was run on an emulator or a phone.

| Screen | Before | After |
|---|---|---|
| Accounts + menu | `before/01-accounts-fab-before.png` (the + opened the account editor directly) | `after/01-accounts-plus-menu.png` |
| Add/edit account | `before/02-account-editor-before.png` | `after/02-account-editor.png`, `after/02b-account-icon-background.png` |
| Add/edit credit card | `before/03-credit-card-editor-before.png` | `after/03-credit-card-editor.png`, `after/03b-credit-card-editor-design.png` |
| Unified icon selector | `before/04-unified-selector-before.png` | `after/04-unified-selector.png` |
| Expanded search | `before/05-search-expanded-before.png` | `after/05-search-expanded.png` |
| Bank selector | new | `after/06-bank-selector.png`, `06b-bank-selector-all.png`, `06c-bank-search.png` |
| Custom image selection | `before/07-custom-image-before.png` | `after/07-custom-image.png` |
| Card design gallery | new | `after/08-card-design-gallery.png`, `08b-card-design-contour.png` |

Regenerate: `FERN_SCREENSHOT_DIR=<dir> ./gradlew :shared:ui:ui-tests:testDebugUnitTest --tests '*PrScreenshotsTest*' --tests '*UnifiedPickerTest*'`.
