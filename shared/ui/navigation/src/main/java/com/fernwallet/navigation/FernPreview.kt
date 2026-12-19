package com.fernwallet.navigation

import androidx.compose.runtime.Composable
import com.fernwallet.design.system.FernMaterial3Theme

@Composable
fun FernPreview(
    dark: Boolean = false,
    content: @Composable () -> Unit,
) {
    NavigationRoot(navigation = Navigation()) {
        FernMaterial3Theme(dark = dark, isTrueBlack = false, content = content)
    }
}
