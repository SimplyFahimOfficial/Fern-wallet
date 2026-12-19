package com.fernwallet.ui.notifications

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.ui.R
import timber.log.Timber

/** Whether Fern may post notifications: the Android 13 permission, or the app's switch in system settings. */
fun notificationsAllowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

/**
 * REL-01: asks for the notification permission when the user turns on something that notifies,
 * never at launch. Shows the system prompt while Android still offers it (first time, or after one
 * "Don't allow"); once refused for good, or when notifications are off in system settings, opens
 * the app's notification settings instead. [onResult] runs after the prompt closes.
 */
@Composable
fun rememberNotificationPermissionRequest(onResult: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    // Previews and screenshot tests have no Activity to ask through.
    if (LocalActivityResultRegistryOwner.current == null) {
        return remember(context) { { openNotificationSettings(context) } }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Recorded on an answer only. A dismissed prompt reports "not granted" too, but leaves Android
        // willing to ask again without a rationale; a real "Don't allow" turns the rationale on.
        val answered = granted || context.activity()
            ?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
        if (answered) {
            SharedPrefs(context.applicationContext).putBoolean(SharedPrefs.NOTIFICATION_PERMISSION_ASKED, true)
        }
        onResult()
    }
    return remember(context, launcher) {
        {
            val prefs = SharedPrefs(context.applicationContext)
            when {
                notificationsAllowed(context) -> Unit
                canShowPrompt(context, prefs.getBoolean(SharedPrefs.NOTIFICATION_PERMISSION_ASKED, false)) ->
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else -> openNotificationSettings(context)
            }
        }
    }
}

private fun canShowPrompt(context: Context, askedBefore: Boolean): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    // After a "Don't allow" Android still shows the prompt once more (rationale = true); after that, never.
    val promptOfferedAgain = context.activity()
        ?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
    return !granted && (!askedBefore || promptOfferedAgain)
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private fun openNotificationSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    } catch (e: ActivityNotFoundException) {
        Timber.w(e, "No notification settings screen")
    }
}

/**
 * Says that reminders can't appear because notifications are off, where the user set them up, and
 * fixes it on tap. Rechecked whenever the screen resumes (the user may have changed system settings).
 */
@Composable
fun NotificationsOffNotice(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = notificationsAllowed(context)
        onPauseOrDispose {}
    }
    if (allowed) return
    val request = rememberNotificationPermissionRequest { allowed = notificationsAllowed(context) }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable(role = Role.Button, onClick = request),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.notifications_off),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = stringResource(R.string.notifications_off_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}
