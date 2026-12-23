package com.fernwallet.piechart

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** The native pie: plain, with a selected wedge, and with data that must not draw (zero and negative amounts). */
@RunWith(TestParameterInjector::class)
class PieChartPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    private fun category(name: String, color: Int) = Category(
        name = NotBlankTrimmedString.unsafe(name),
        color = ColorInt(color),
        icon = null,
        id = CategoryId(UUID.nameUUIDFromBytes(name.toByteArray())),
        orderNum = 0.0,
    )

    private val food = category("Food", 0xFF2E7D32.toInt())
    private val rent = category("Rent", 0xFFC62828.toInt())
    private val leisure = category("Fun", 0xFFF9A825.toInt())

    private val amounts = persistentListOf(
        CategoryAmount(rent, 750.0),
        CategoryAmount(food, 300.0),
        CategoryAmount(leisure, 150.0),
        CategoryAmount(null, 50.0),
    )

    @Test
    fun `plain, selected, and unusable data`() {
        snapshot(theme) {
          FernWalletPreview(if (theme == PaparazziTheme.Dark) Theme.DARK else Theme.LIGHT) {
            Column {
                PieChart(TransactionType.EXPENSE, amounts, selectedCategory = null)
                Spacer(Modifier.height(24.dp))
                PieChart(TransactionType.EXPENSE, amounts, selectedCategory = SelectedCategory(food))
                Spacer(Modifier.height(24.dp))
                PieChart(
                    TransactionType.INCOME,
                    persistentListOf(CategoryAmount(food, 0.0), CategoryAmount(rent, -20.0)),
                    selectedCategory = null,
                )
            }
          }
        }
    }
}
