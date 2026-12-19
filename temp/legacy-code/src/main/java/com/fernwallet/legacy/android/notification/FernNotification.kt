package com.fernwallet.wallet.android.notification

import android.content.Context
import androidx.core.app.NotificationCompat

class FernNotification(
    context: Context,
    val fernChannel: FernNotificationChannel
) : NotificationCompat.Builder(context, fernChannel.channelId)
