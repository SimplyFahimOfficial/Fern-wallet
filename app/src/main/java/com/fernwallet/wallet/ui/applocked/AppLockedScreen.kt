package com.fernwallet.wallet.ui.applocked

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.annotation.SuppressLint
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.utils.hasLockScreen
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.White
import com.fernwallet.wallet.ui.theme.components.FernButton

@SuppressLint("ComposeModifierMissing")
@Composable
@Suppress("LongMethod", "FunctionNaming")
fun BoxWithConstraintsScope.AppLockedScreen(
    onShowOSBiometricsModal: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
) {
    val context = LocalContext.current
    // Rechecked on every tap: the user may have just set a screen lock in system settings.
    var deviceSecure by remember { mutableStateOf(hasLockScreen(context)) }
    LifecycleResumeEffect(Unit) {
        deviceSecure = hasLockScreen(context) // back from system settings with a new screen lock
        onPauseOrDispose {}
    }
    val latestOnShowOSBiometricsModal by rememberUpdatedState(onShowOSBiometricsModal)
    val latestOnOpenSecuritySettings by rememberUpdatedState(onOpenSecuritySettings)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(32.dp))

        Text(
            modifier = Modifier
                .semantics { heading() }
                .background(UI.colors.medium, UI.shapes.rFull)
                .padding(vertical = 12.dp)
                .padding(horizontal = 32.dp),
            text = stringResource(R.string.app_locked),
            style = UI.typo.b2.style(
                fontWeight = FontWeight.ExtraBold,
            )
        )

        Spacer(Modifier.weight(1f))

        Image(
            modifier = Modifier
                .size(width = 96.dp, height = 138.dp),
            painter = painterResource(id = R.drawable.ic_fingerprint),
            colorFilter = ColorFilter.tint(UI.colors.medium),
            contentScale = ContentScale.FillBounds,
            contentDescription = null // decorative: the screen says "Unlock" in text
        )

        Spacer(Modifier.weight(1f))

        Text(
            modifier = Modifier.padding(horizontal = 24.dp),
            // No screen lock left (removed after the app lock was turned on): stay locked and say how to fix it.
            text = stringResource(if (deviceSecure) R.string.authenticate_text else R.string.app_lock_no_screen_lock),
            textAlign = TextAlign.Center,
            style = UI.typo.b2.style(
                fontWeight = FontWeight.SemiBold,
                color = UI.colors.gray // follows the palette and keeps its contrast; the fixed Gray did neither
            )
        )

        Spacer(Modifier.height(24.dp))

        FernButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            text = stringResource(if (deviceSecure) R.string.unlock else R.string.open_security_settings),
            textStyle = UI.typo.b2.style(
                color = White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            wrapContentMode = false
        ) {
            deviceSecure = hasLockScreen(context)
            if (deviceSecure) latestOnShowOSBiometricsModal() else latestOnOpenSecuritySettings()
        }
        Spacer(Modifier.height(24.dp))

        // To automatically launch the biometric screen on load of this composable
        LaunchedEffect(true) {
            if (deviceSecure) latestOnShowOSBiometricsModal()
        }
    }
}

@Preview
@Composable
@Suppress("FunctionNaming", "UnusedPrivateMember")
private fun Preview_Locked() {
    FernWalletPreview {
        AppLockedScreen(
            onShowOSBiometricsModal = {},
            onOpenSecuritySettings = {},
        )
    }
}
