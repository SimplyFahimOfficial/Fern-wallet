package com.fernwallet.widget.transaction

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.annotation.IdRes
import androidx.annotation.LayoutRes
import com.fernwallet.widget.transaction.AddTransactionWidgetClick.Companion.ACTION_ADD_EXPENSE
import com.fernwallet.widget.transaction.AddTransactionWidgetClick.Companion.ACTION_ADD_INCOME
import com.fernwallet.widget.transaction.AddTransactionWidgetClick.Companion.ACTION_ADD_TRANSFER
import com.fernwallet.widgets.WidgetBase
import javax.inject.Inject

/**
 * The two layouts of the add-transaction widget and which view starts which action (section 15: one implementation
 * for the two widgets). The launcher identifies a placed widget by its receiver class, so [AddTransactionWidget] and
 * [AddTransactionWidgetCompact] both stay as they are, registered in the manifest under their own names; only the
 * code they share lives here.
 */
internal enum class AddTransactionLayout(
    @LayoutRes val layout: Int,
    val clicks: List<Pair<Int, String>>,
) {
    Full(
        R.layout.widget_add_transaction,
        listOf(
            R.id.ivIncome to ACTION_ADD_INCOME,
            R.id.tvIncome to ACTION_ADD_INCOME,
            R.id.ivExpense to ACTION_ADD_EXPENSE,
            R.id.tvExpense to ACTION_ADD_EXPENSE,
            R.id.ivTransfer to ACTION_ADD_TRANSFER,
            R.id.tvTransfer to ACTION_ADD_TRANSFER,
        ),
    ),
    Compact(
        R.layout.widget_add_transaction_compact,
        listOf(
            R.id.ivIncome to ACTION_ADD_INCOME,
            R.id.ivExpense to ACTION_ADD_EXPENSE,
            R.id.ivTransfer to ACTION_ADD_TRANSFER,
        ),
    ),
    ;

    /** The views of this layout with their taps wired, for [appWidgetId]. */
    fun remoteViews(context: Context, appWidgetId: Int): RemoteViews {
        val views = RemoteViews(context.packageName, layout)
        val setup = AddTransactionWidgetClick.Setup(context, views, appWidgetId)
        clicks.forEach { (@IdRes viewId, action) -> setup.clickListener(viewId, action) }
        return views
    }
}

abstract class AddTransactionWidgetBase internal constructor(
    private val layout: AddTransactionLayout,
) : AppWidgetProvider() {

    @Inject
    lateinit var widgetClick: AddTransactionWidgetClick

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetBase.updateBroadcast(context, javaClass)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(appWidgetId, layout.remoteViews(context, appWidgetId))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        widgetClick.handleClick(intent)
    }
}
