package com.fernwallet.wallet

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.domain.appicon.AppIcon
import com.fernwallet.widget.balance.WalletBalanceWidgetReceiver
import com.fernwallet.widget.transaction.AddTransactionWidget
import com.fernwallet.widget.transaction.AddTransactionWidgetCompact
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

/**
 * What an installed app holds by component name: placed widgets, the Quick Settings tile, the chosen launcher icon,
 * pinned shortcuts and pending intents. All of it is resolved against the app's merged manifest, as the system does.
 */
@RunWith(AndroidJUnit4::class)
class ComponentIdentitiesTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
    private val pm = app.packageManager
    private val resPackage get() = app.packageName
    private val anyState = PackageManager.MATCH_DISABLED_COMPONENTS

    private fun component(name: String) = ComponentName(app.packageName, name)

    private fun xml(name: String) = app.resources.getXml(app.resources.getIdentifier(name, "xml", resPackage))

    @Test
    fun `the widget receivers and the Quick Settings tile are declared`() {
        listOf(
            AddTransactionWidget::class.java,
            AddTransactionWidgetCompact::class.java,
            WalletBalanceWidgetReceiver::class.java,
        ).forEach { pm.getReceiverInfo(component(it.name), anyState).exported shouldBe true }
        val tile = pm.getServiceInfo(component(PaymentTileService::class.java.name), anyState)
        tile.permission shouldBe "android.permission.BIND_QUICK_SETTINGS_TILE"
        tile.exported shouldBe true
    }

    @Test
    fun `every launcher icon alias has the expected name and targets the main activity, only the default enabled`() {
        AppIcon.entries.map { it.aliasClassName } shouldBe listOf(
            "com.fernwallet.wallet.LauncherDefault",
            "com.fernwallet.wallet.LauncherMono",
            "com.fernwallet.wallet.LauncherGraphite",
            "com.fernwallet.wallet.LauncherMidnight",
        )
        AppIcon.entries.forEach { icon ->
            val alias = pm.getActivityInfo(component(icon.aliasClassName), anyState)
            alias.targetActivity shouldBe RootActivity::class.java.name
            alias.exported shouldBe true
            val enabled = pm.getComponentEnabledSetting(component(icon.aliasClassName))
            val declaredEnabled = enabled == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias.enabled
            declaredEnabled shouldBe (icon == AppIcon.Default)
        }
    }

    @Test
    fun `shortcuts carry only an action, so an installed or pinned shortcut survives class renames`() {
        val parser = xml("shortcuts")
        var intents = 0
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "intent") {
                intents++
                parser.getAttributeValue("http://schemas.android.com/apk/res/android", "targetClass") shouldBe null
                parser.getAttributeValue("http://schemas.android.com/apk/res/android", "action") shouldBe
                    "com.fernwallet.app.intent.action.ADD_TRANSACTION"
            }
        }
        intents shouldBe 3
        val handlers = pm.queryIntentActivities(
            Intent("com.fernwallet.app.intent.action.ADD_TRANSACTION").setPackage(app.packageName),
            PackageManager.MATCH_DEFAULT_ONLY,
        ).map { it.activityInfo.name }
        handlers shouldContain RootActivity::class.java.name
    }

    @Test
    fun `the targets of the app's own pending intents are declared components`() {
        pm.queryIntentActivities(Intent(app, RootActivity::class.java), 0).shouldNotBeEmpty()
        listOf(AddTransactionWidget::class.java, AddTransactionWidgetCompact::class.java).forEach {
            pm.queryBroadcastReceivers(Intent(app, it), 0).shouldNotBeEmpty()
        }
    }

    @Test
    fun `the brand colour is the Fern green, not another module's colour of the same name`() {
        val id = app.resources.getIdentifier("fern", "color", resPackage)
        app.getColor(id) shouldBe 0xFF13876A.toInt()
    }
}
