package com.fernwallet.domain.appicon

/**
 * Selectable launcher icons. Each maps to an `<activity-alias>` in the app manifest
 * ([aliasClassName]); [Default] is the one enabled out of the box.
 */
enum class AppIcon(val aliasClassName: String) {
    Default("com.fernwallet.wallet.LauncherDefault"),
    Mono("com.fernwallet.wallet.LauncherMono"),
    Graphite("com.fernwallet.wallet.LauncherGraphite"),
    Midnight("com.fernwallet.wallet.LauncherMidnight"),
}
