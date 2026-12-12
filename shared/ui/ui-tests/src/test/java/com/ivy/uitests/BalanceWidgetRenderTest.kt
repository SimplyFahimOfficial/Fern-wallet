package com.ivy.uitests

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
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.ui.R
import com.ivy.widget.balance.PrefsKey
import com.ivy.widget.balance.WalletBalanceWidget
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** The balance widget (Glance) renders to real RemoteViews: amounts, and nothing but a notice when hidden. */
@RunWith(AndroidJUnit4::class)
class BalanceWidgetRenderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun texts(hidden: Boolean, locked: Boolean = false): List<String> = runBlocking {
        val widget = WalletBalanceWidget(getAppStarter = { error("not clicked") }, hidesAmounts = flowOf(hidden))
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
    fun hiddenAmountsShowOnlyTheNotice() {
        val all = texts(hidden = true)
        all shouldContain context.getString(R.string.widget_balance_hidden)
        all shouldNotContain "EUR"
        all shouldNotContain "12.5"
    }

    @Test
    fun appLockHidesTheAmountsToo() {
        texts(hidden = false, locked = true) shouldContain context.getString(R.string.widget_balance_hidden)
    }
}
