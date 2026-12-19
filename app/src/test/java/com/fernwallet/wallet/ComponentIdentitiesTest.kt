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
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

/**
 * What an installed copy of a build from before the package rename holds by component name: placed widgets, the
 * Quick Settings tile, the chosen launcher icon, pinned shortcuts and pending intents. All of it is resolved
 * against the app's merged manifest, as the system does.
 */
@RunWith(AndroidJUnit4::class)
class ComponentIdentitiesTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()
    private val pm = app.packageManager
    private val resPackage get() = app.packageName
    private val anyState = PackageManager.MATCH_DISABLED_COMPONENTS

    private fun component(name: String) = ComponentName(app.packageName, name)

    private fun xml(name: String) = app.resources.getXml(app.resources.getIdentifier(name, "xml", resPackage))

    private fun androidAttr(name: String, parser: android.content.res.XmlResourceParser, default: Int = 0): Int {
        while (parser.eventType != XmlPullParser.START_TAG) parser.next()
        return parser.getAttributeIntValue("http://schemas.android.com/apk/res/android", name, default)
    }

    private val hideFromPicker = 0x2

    @Test
    fun `placed widgets keep their provider names and the new receivers sit next to them`() {
        val legacy = mapOf(
            "com.ivy.widget.transaction.AddTransactionWidget" to AddTransactionWidget::class.java,
            "com.ivy.widget.transaction.AddTransactionWidgetCompact" to AddTransactionWidgetCompact::class.java,
            "com.ivy.widget.balance.WalletBalanceWidgetReceiver" to WalletBalanceWidgetReceiver::class.java,
        )
        legacy.forEach { (old, current) ->
            val info = pm.getReceiverInfo(component(old), anyState)
            info.exported shouldBe true
            val shim = Class.forName(old)
            (shim != current && current.isAssignableFrom(shim)) shouldBe true
            pm.getReceiverInfo(component(current.name), anyState).name shouldBe current.name
        }
    }

    @Test
    fun `legacy widget providers are hidden from the picker and the current ones are not`() {
        listOf("add_transaction_widget", "add_transaction_widget_compact", "wallet_balance_widget").forEach {
            androidAttr("widgetFeatures", xml("legacy_${it}_info")) and hideFromPicker shouldBe hideFromPicker
            androidAttr("widgetFeatures", xml("${it}_info")) and hideFromPicker shouldBe 0
        }
    }

    @Test
    fun `the Quick Settings tile is declared once, under the name a user's added tile is stored by`() {
        val tile = pm.getServiceInfo(component("com.ivy.wallet.PaymentTileService"), anyState)
        tile.permission shouldBe "android.permission.BIND_QUICK_SETTINGS_TILE"
        tile.exported shouldBe true
        val shim = Class.forName("com.ivy.wallet.PaymentTileService")
        PaymentTileService::class.java.isAssignableFrom(shim) shouldBe true
        // A second declaration would list the tile twice in the tile editor.
        shouldThrow<PackageManager.NameNotFoundException> {
            pm.getServiceInfo(component(PaymentTileService::class.java.name), anyState)
        }
    }

    @Test
    fun `every launcher icon alias keeps its stored name and targets the main activity, only the default enabled`() {
        AppIcon.entries.map { it.aliasClassName } shouldBe listOf(
            "com.ivy.wallet.LauncherDefault",
            "com.ivy.wallet.LauncherMono",
            "com.ivy.wallet.LauncherGraphite",
            "com.ivy.wallet.LauncherMidnight",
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

    @Test
    fun `the legacy receivers are injected by Hilt like the current ones`() {
        val intent = Intent("com.fernwallet.app.test.UNRELATED")
        val full = com.ivy.widget.transaction.AddTransactionWidget().also { it.onReceive(app, intent) }
        val compact = com.ivy.widget.transaction.AddTransactionWidgetCompact().also { it.onReceive(app, intent) }
        // Glance is not on this module's test classpath, so the balance receiver is used by reflection.
        val balance = Class.forName("com.ivy.widget.balance.WalletBalanceWidgetReceiver")
            .getDeclaredConstructor().newInstance() as android.content.BroadcastReceiver
        balance.onReceive(app, intent)

        // A lateinit that Hilt did not set throws on first read.
        listOf(
            full.widgetClick,
            compact.widgetClick,
            balance.javaClass.getMethod("getAppStarter").invoke(balance),
            balance.javaClass.getMethod("getSharedPrefs").invoke(balance),
        ).forEach {
            it shouldNotBe null
        }
    }
}
