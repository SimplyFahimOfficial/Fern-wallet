package com.fernwallet.wallet

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.widgetUpdateIntent
import com.fernwallet.widget.balance.WalletBalanceWidgetReceiver
import com.fernwallet.widget.transaction.AddTransactionWidget
import com.fernwallet.widget.transaction.AddTransactionWidgetCompact
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * Privacy: "Hide balance", the app lock, a wipe and every other widget refresh go through one function, which must
 * name each receiver explicitly and carry its placed widgets' ids.
 */
@RunWith(AndroidJUnit4::class)
class WidgetRefreshTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()

    private val receivers = listOf(
        WalletBalanceWidgetReceiver::class.java,
        AddTransactionWidget::class.java,
        AddTransactionWidgetCompact::class.java,
    )

    @Test
    fun `an update is an explicit APPWIDGET_UPDATE to a declared receiver, with its placed ids`() {
        receivers.forEachIndexed { id, receiver ->
            val info = AppWidgetProviderInfo().apply { provider = ComponentName(app.packageName, receiver.name) }
            shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(id, info)

            val intent = widgetUpdateIntent(app, receiver)

            intent.action shouldBe AppWidgetManager.ACTION_APPWIDGET_UPDATE
            intent.component!!.className shouldBe receiver.name
            intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)!!.toList() shouldBe listOf(id)
            app.packageManager.getReceiverInfo(intent.component!!, PackageManager.MATCH_DISABLED_COMPONENTS)
                .exported shouldBe true
        }
    }
}
