package com.fernwallet.base.legacy

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** The explicit update for [widgetReceiver] with its placed ids. Every widget refresh goes through here. */
fun widgetUpdateIntent(context: Context, widgetReceiver: Class<*>): Intent {
    val component = ComponentName(context, widgetReceiver.name)
    return Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
        .setComponent(component)
        .putExtra(
            AppWidgetManager.EXTRA_APPWIDGET_IDS,
            AppWidgetManager.getInstance(context).getAppWidgetIds(component)
        )
}

fun sendWidgetUpdates(context: Context, widgetReceiver: Class<*>) {
    context.sendBroadcast(widgetUpdateIntent(context, widgetReceiver))
}
