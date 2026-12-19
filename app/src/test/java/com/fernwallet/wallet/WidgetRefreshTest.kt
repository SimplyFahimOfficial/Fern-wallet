package com.fernwallet.wallet

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.sendWidgetUpdates
import com.fernwallet.base.legacy.widgetUpdateIntents
import com.fernwallet.widget.balance.WalletBalanceWidgetReceiver
import com.fernwallet.widget.transaction.AddTransactionWidget
import com.fernwallet.widget.transaction.AddTransactionWidgetCompact
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * Privacy: "Hide balance", the app lock, a wipe and every other widget refresh go through one function. A widget
 * placed by a build from before the package rename is bound to the legacy receiver, so a refresh that only
 * reached the current receiver would leave its amounts on the home screen. Legacy-only, new-only and mixed
 * installations all get every widget's own ids.
 */
@RunWith(AndroidJUnit4::class)
class WidgetRefreshTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
    private var nextId = 100

    private val receivers = mapOf(
        WalletBalanceWidgetReceiver::class.java to "com.ivy.widget.balance.WalletBalanceWidgetReceiver",
        AddTransactionWidget::class.java to "com.ivy.widget.transaction.AddTransactionWidget",
        AddTransactionWidgetCompact::class.java to "com.ivy.widget.transaction.AddTransactionWidgetCompact",
    )

    private fun place(receiver: String): Int {
        val id = nextId++
        val info = AppWidgetProviderInfo().apply { provider = ComponentName(app.packageName, receiver) }
        shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(id, info)
        return id
    }

    private fun Intent.idsPerReceiver() = component!!.className to
        getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)!!.toList()

    private fun sent(receiver: Class<*>): List<Intent> {
        val broadcasts = mutableListOf<Intent>()
        val capturing = object : ContextWrapper(app) {
            override fun sendBroadcast(intent: Intent) {
                broadcasts += intent
            }
        }
        sendWidgetUpdates(capturing as Context, receiver)
        return broadcasts
    }

    @Test
    fun `a legacy-only installation gets the update on the legacy receiver with its ids`() {
        receivers.forEach { (current, legacy) ->
            val id = place(legacy)

            sent(current).map { it.idsPerReceiver() } shouldBe
                listOf(current.name to emptyList(), legacy to listOf(id))
        }
    }

    @Test
    fun `a new-only installation is updated as before, and the legacy receiver gets no ids`() {
        receivers.forEach { (current, legacy) ->
            val id = place(current.name)

            sent(current).map { it.idsPerReceiver() } shouldBe
                listOf(current.name to listOf(id), legacy to emptyList())
        }
    }

    @Test
    fun `a mixed installation updates every widget of both receivers`() {
        receivers.forEach { (current, legacy) ->
            val old = place(legacy)
            val new = place(current.name)

            sent(current).map { it.idsPerReceiver() } shouldBe
                listOf(current.name to listOf(new), legacy to listOf(old))
        }
    }

    @Test
    fun `every update is an explicit APPWIDGET_UPDATE to one declared receiver`() {
        receivers.forEach { (current, legacy) ->
            val intents = widgetUpdateIntents(app, current)

            intents.map { it.action }.toSet() shouldBe setOf(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            intents.map { it.component!!.className } shouldBe listOf(current.name, legacy)
            intents.forEach {
                val info = app.packageManager.getReceiverInfo(it.component!!, PackageManager.MATCH_DISABLED_COMPONENTS)
                info.exported shouldBe true
            }
        }
    }
}
