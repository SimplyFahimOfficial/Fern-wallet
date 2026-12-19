package com.fernwallet.base.legacy

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Widgets placed by builds from before the package rename are bound to the old `com.ivy` receivers, not to the
 * current ones. Every widget refresh goes through here so a refresh that follows "Hide balance", the app lock, a
 * wipe or a privacy setting reaches both identities: a legacy-only, a new-only and a mixed installation.
 */
private val LEGACY_RECEIVERS = mapOf(
    "com.fernwallet.widget.transaction.AddTransactionWidget" to "com.ivy.widget.transaction.AddTransactionWidget",
    "com.fernwallet.widget.transaction.AddTransactionWidgetCompact" to
        "com.ivy.widget.transaction.AddTransactionWidgetCompact",
    "com.fernwallet.widget.balance.WalletBalanceWidgetReceiver" to "com.ivy.widget.balance.WalletBalanceWidgetReceiver",
)

/** One update intent per receiver identity ([widgetReceiver] and its legacy counterpart), each with its own ids. */
fun widgetUpdateIntents(context: Context, widgetReceiver: Class<*>): List<Intent> {
    val manager = AppWidgetManager.getInstance(context)
    return listOfNotNull(widgetReceiver.name, LEGACY_RECEIVERS[widgetReceiver.name]).map { name ->
        val component = ComponentName(context, name)
        Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            .setComponent(component)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, manager.getAppWidgetIds(component))
    }
}

fun sendWidgetUpdates(context: Context, widgetReceiver: Class<*>) {
    widgetUpdateIntents(context, widgetReceiver).forEach(context::sendBroadcast)
}
