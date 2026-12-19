package com.fernwallet.uitests

import android.appwidget.AppWidgetManager
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.widget.transaction.AddTransactionWidget
import com.fernwallet.widget.transaction.AddTransactionWidgetCompact
import com.fernwallet.widget.transaction.R
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Section 15, "two add-transaction widgets": the two receivers share one implementation but stay two receivers with
 * their own names (a placed widget is identified by its receiver). Each draws its own layout and every income,
 * expense and transfer view of that layout is tappable.
 */
@RunWith(AndroidJUnit4::class)
class AddTransactionWidgetsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun updated(update: (Context, AppWidgetManager, IntArray) -> Unit): View {
        val manager = mockk<AppWidgetManager>(relaxed = true)
        update(context, manager, intArrayOf(42))
        val views = slot<RemoteViews>()
        verify { manager.updateAppWidget(42, capture(views)) }
        return views.captured.apply(context, FrameLayout(context))
    }

    private fun View.tappable(vararg ids: Int) = ids.map { findViewById<View>(it).hasOnClickListeners() }

    @Test
    fun `the full widget has an icon and a label for each action, all tappable`() {
        val widget = AddTransactionWidget()
        val view = updated { c, m, ids -> widget.onUpdate(c, m, ids) }

        view.tappable(
            R.id.ivIncome, R.id.tvIncome, R.id.ivExpense, R.id.tvExpense, R.id.ivTransfer, R.id.tvTransfer,
        ) shouldBe List(6) { true }
    }

    @Test
    fun `the compact widget has icons only, all tappable`() {
        val widget = AddTransactionWidgetCompact()
        val view = updated { c, m, ids -> widget.onUpdate(c, m, ids) }

        view.tappable(R.id.ivIncome, R.id.ivExpense, R.id.ivTransfer) shouldBe List(3) { true }
        (view.findViewById<View>(R.id.tvIncome) == null) shouldBe true
    }

    @Test
    fun `both receivers keep their own class names, which is how a placed widget is found`() {
        AddTransactionWidget::class.java.name shouldBe "com.fernwallet.widget.transaction.AddTransactionWidget"
        AddTransactionWidgetCompact::class.java.name shouldBe
            "com.fernwallet.widget.transaction.AddTransactionWidgetCompact"
    }

    @Test
    fun `widgets placed by builds before the package rename keep their provider names and draw the same layouts`() {
        val full = com.ivy.widget.transaction.AddTransactionWidget()
        val compact = com.ivy.widget.transaction.AddTransactionWidgetCompact()

        full.javaClass.name shouldBe "com.ivy.widget.transaction.AddTransactionWidget"
        compact.javaClass.name shouldBe "com.ivy.widget.transaction.AddTransactionWidgetCompact"
        val fullView = updated { c, m, ids -> full.onUpdate(c, m, ids) }
        fullView.tappable(
            R.id.ivIncome, R.id.tvIncome, R.id.ivExpense, R.id.tvExpense, R.id.ivTransfer, R.id.tvTransfer,
        ) shouldBe List(6) { true }
        updated { c, m, ids -> compact.onUpdate(c, m, ids) }
            .tappable(R.id.ivIncome, R.id.ivExpense, R.id.ivTransfer) shouldBe List(3) { true }
    }
}
