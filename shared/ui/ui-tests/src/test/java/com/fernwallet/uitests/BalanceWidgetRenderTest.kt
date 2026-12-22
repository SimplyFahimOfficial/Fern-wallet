package com.fernwallet.uitests

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.fernwallet.ui.R
import com.fernwallet.widget.balance.PrefsKey
import com.fernwallet.widget.balance.WalletBalanceWidget
import com.fernwallet.widget.balance.balanceWidgetIds
import com.fernwallet.widget.balance.publishHidden
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.util.Locale

/** The balance widget (Glance) renders to real RemoteViews: amounts, and nothing but a notice when hidden. */
@RunWith(AndroidJUnit4::class)
class BalanceWidgetRenderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val defaultLocale = Locale.getDefault()

    // The widget formats amounts with the default locale ("12.5" is "12,5" in German).
    @Before
    fun pinLocale() = Locale.setDefault(Locale.US)

    @After
    fun restoreLocale() = Locale.setDefault(defaultLocale)

    private fun texts(
        hidden: Boolean,
        locked: Boolean = false,
        incomeHidden: Boolean = false,
    ): List<String> = runBlocking {
        val widget = WalletBalanceWidget(
            getAppStarter = { error("not clicked") },
            hidesAmounts = flowOf(hidden),
            hidesIncome = flowOf(incomeHidden),
        )
        val state = preferencesOf(
            booleanPreferencesKey(PrefsKey.APP_LOCKED) to locked,
            doublePreferencesKey(PrefsKey.BALANCE) to 12.5,
            stringPreferencesKey(PrefsKey.CURRENCY) to "EUR",
            doublePreferencesKey(PrefsKey.INCOME) to 200.0,
            doublePreferencesKey(PrefsKey.EXPENSE) to 50.0,
        )
        val views = widget.compose(context, size = DpSize(250.dp, 120.dp), state = state)
        val root = views.apply(context, FrameLayout(context))
        buildList { collect(root) }
    }

    private fun MutableList<String>.collect(view: View) {
        if (view is TextView) add(view.text.toString())
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i))
    }

    @Test
    fun showsBalanceIncomeAndExpense() {
        val all = texts(hidden = false)
        all shouldContain "EUR"
        all shouldContain "12.5"
        all shouldContain "200 EUR"
        all shouldContain "50 EUR"
    }

    @Test
    fun hiddenIncomeShowsDotsAndKeepsTheBalanceAndTheExpenses() {
        val all = texts(hidden = false, incomeHidden = true)

        all shouldContain "12.5"
        all shouldContain "50 EUR"
        all shouldContain "\u2022\u2022\u2022\u2022 EUR"
        all.forEach { it shouldNotContain "200" }
    }

    @Test
    fun hiddenAmountsShowOnlyTheNotice() = assertOnlyTheNotice(texts(hidden = true))

    @Test
    fun appLockHidesTheAmountsToo() = assertOnlyTheNotice(texts(hidden = false, locked = true))

    // No text may contain any part of a financial value: balance, income, expense or the currency.
    private fun assertOnlyTheNotice(all: List<String>) {
        all shouldContain context.getString(R.string.widget_balance_hidden)
        all.forEach { text -> listOf("12.5", "200", "50", "EUR").forEach { text shouldNotContain it } }
    }

    @Test
    fun `a balance widget placed by a build before the package rename is still found for updates`() {
        // Bound directly: the Robolectric helper that creates a widget also runs the (Hilt) receiver.
        val legacyId = AppWidgetHost(context, 1).allocateAppWidgetId()
        val info = AppWidgetProviderInfo().apply {
            provider = ComponentName(context, com.ivy.widget.balance.WalletBalanceWidgetReceiver::class.java)
        }
        shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(legacyId, info)

        runBlocking { balanceWidgetIds(context) } shouldContain GlanceAppWidgetManager(context).getGlanceIdBy(legacyId)
    }

    @Test
    fun `hiding the balance reaches a widget placed by a build before the package rename`() {
        val legacyId = AppWidgetHost(context, 1).allocateAppWidgetId()
        val info = AppWidgetProviderInfo().apply {
            provider = ComponentName(context, com.ivy.widget.balance.WalletBalanceWidgetReceiver::class.java)
        }
        shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(legacyId, info)
        WorkManagerTestInitHelper.initializeTestWorkManager(context) // Glance's session runs as unique work
        val widget = WalletBalanceWidget(getAppStarter = { error("not clicked") }, hidesAmounts = flowOf(true))
        val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(legacyId)

        runBlocking {
            publishHidden(context, widget)

            val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
            state[booleanPreferencesKey(PrefsKey.APP_LOCKED)] shouldBe true
        }
    }
}
