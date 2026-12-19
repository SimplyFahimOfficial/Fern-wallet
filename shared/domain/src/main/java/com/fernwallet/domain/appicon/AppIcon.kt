package com.fernwallet.domain.appicon

/**
 * Selectable launcher icons. Each maps to an `<activity-alias>` in the app manifest
 * ([aliasClassName]); [Default] is the one enabled out of the box.
 *
 * The alias names keep their legacy `com.ivy.wallet` prefix on purpose: Android stores the enabled icon per
 * component name, so renaming them would reset every user's chosen icon. Rename them with the storage
 * migration (PR-16), together with the manifest and `.github/apk-policy.json`.
 */
enum class AppIcon(val aliasClassName: String) {
    Default("com.ivy.wallet.LauncherDefault"),
    Mono("com.ivy.wallet.LauncherMono"),
    Graphite("com.ivy.wallet.LauncherGraphite"),
    Midnight("com.ivy.wallet.LauncherMidnight"),
}
