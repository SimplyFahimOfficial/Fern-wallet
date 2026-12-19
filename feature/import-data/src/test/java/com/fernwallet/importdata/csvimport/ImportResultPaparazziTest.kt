package com.fernwallet.importdata.csvimport

import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.backup.ImportResult
import com.fernwallet.data.db.BudgetCategoryLoss
import com.fernwallet.importdata.csvimport.flow.ImportResultUI
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.ui.testing.PaparazziScreenshotTest
import com.fernwallet.ui.testing.PaparazziTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith

/** A restored backup that brought budgets listing categories the data doesn't have: they are named, not hidden. */
@RunWith(TestParameterInjector::class)
class ImportResultPaparazziTest(
    @param:TestParameter
    private val theme: PaparazziTheme,
) : PaparazziScreenshotTest() {
    // FernWalletPreview applies its own theme over the harness's: pass it, or "Dark" renders light.
    private val legacyTheme get() = if (theme == PaparazziTheme.Dark) Theme.DARK else Theme.LIGHT

    private fun result(vararg losses: BudgetCategoryLoss) = ImportResult(
        rowsFound = 356,
        transactionsImported = 356,
        accountsImported = 4,
        categoriesImported = 13,
        failedRows = persistentListOf(),
        budgetsMissingCategories = persistentListOf(*losses),
    )

    private fun render(result: ImportResult) = snapshot(theme) {
        FernWalletPreview(theme = legacyTheme) {
            ImportResultUI(result = result, launchedFromOnboarding = false) {}
        }
    }

    @Test
    fun `restore result without affected budgets`() = render(result())

    @Test
    fun `restore result names budgets missing categories`() = render(
        result(
            BudgetCategoryLoss("Groceries and household shopping", noCategoryLeft = true),
            BudgetCategoryLoss("Eating out", noCategoryLeft = true),
            BudgetCategoryLoss("Travel", noCategoryLeft = false),
        )
    )

    @Test
    fun `a long list of affected budgets keeps the screen usable`() = render(
        result(*Array(24) { BudgetCategoryLoss("Budget number ${it + 1}", noCategoryLeft = it % 3 != 0) })
    )
}
