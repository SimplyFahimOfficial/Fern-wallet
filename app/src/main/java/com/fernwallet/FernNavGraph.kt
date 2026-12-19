package com.fernwallet

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import com.fernwallet.attributions.AttributionsScreenImpl
import com.fernwallet.balance.BalanceScreen
import com.fernwallet.budgets.BudgetScreen
import com.fernwallet.categories.CategoriesScreen
import com.fernwallet.creditcards.details.CreditCardDetailsScreenImpl
import com.fernwallet.creditcards.edit.EditCreditCardScreenImpl
import com.fernwallet.creditcards.pay.PayCreditCardScreenImpl
import com.fernwallet.creditcards.statement.CreditCardStatementScreenImpl
import com.fernwallet.disclaimer.DisclaimerScreenImpl
import com.fernwallet.exchangerates.ExchangeRatesScreen
import com.fernwallet.features.FeaturesScreenImpl
import com.fernwallet.importdata.csv.CSVScreen
import com.fernwallet.importdata.csvimport.ImportCSVScreen
import com.fernwallet.loans.loan.LoansScreen
import com.fernwallet.loans.loandetails.LoanDetailsScreen
import com.fernwallet.main.MainScreen
import com.fernwallet.navigation.AppearanceScreen
import com.fernwallet.navigation.AutoBackupScreen
import com.fernwallet.navigation.BackupDataScreen
import com.fernwallet.navigation.AttributionsScreen
import com.fernwallet.navigation.BalanceScreen
import com.fernwallet.navigation.BudgetScreen
import com.fernwallet.navigation.CSVScreen
import com.fernwallet.navigation.CategoriesScreen
import com.fernwallet.navigation.CreditCardDetailsScreen
import com.fernwallet.navigation.CreditCardStatementScreen
import com.fernwallet.navigation.DisclaimerScreen
import com.fernwallet.navigation.EditCreditCardScreen
import com.fernwallet.navigation.EditPlannedScreen
import com.fernwallet.navigation.EditTransactionScreen
import com.fernwallet.navigation.ExchangeRatesScreen
import com.fernwallet.navigation.FeaturesScreen
import com.fernwallet.navigation.FinancialPreferencesScreen
import com.fernwallet.navigation.HelpAboutScreen
import com.fernwallet.navigation.HelpSupportScreen
import com.fernwallet.navigation.ImportScreen
import com.fernwallet.navigation.LoanDetailsScreen
import com.fernwallet.navigation.LoansScreen
import com.fernwallet.navigation.MainScreen
import com.fernwallet.navigation.OnboardingScreen
import com.fernwallet.navigation.PayCreditCardScreen
import com.fernwallet.navigation.PieChartStatisticScreen
import com.fernwallet.navigation.PlannedPaymentsScreen
import com.fernwallet.navigation.ReleasesScreen
import com.fernwallet.navigation.ReportScreen
import com.fernwallet.navigation.Screen
import com.fernwallet.navigation.SearchScreen
import com.fernwallet.navigation.SecurityPrivacyScreen
import com.fernwallet.navigation.SettingsScreen
import com.fernwallet.navigation.SupportScreen
import com.fernwallet.navigation.TransactionsScreen
import com.fernwallet.onboarding.OnboardingScreen
import com.fernwallet.piechart.PieChartStatisticScreen
import com.fernwallet.planned.edit.EditPlannedScreen
import com.fernwallet.planned.list.PlannedPaymentsScreen
import com.fernwallet.releases.ReleasesScreenImpl
import com.fernwallet.reports.ReportScreen
import com.fernwallet.search.SearchScreen
import com.fernwallet.settings.SettingsScreen
import com.fernwallet.settings.BackupDataScreenImpl
import com.fernwallet.settings.FinancialPreferencesScreenImpl
import com.fernwallet.settings.HelpAboutScreenImpl
import com.fernwallet.settings.SecurityPrivacyScreenImpl
import com.fernwallet.settings.appearance.AppearanceScreenImpl
import com.fernwallet.settings.backup.AutoBackupScreenImpl
import com.fernwallet.settings.support.HelpSupportScreenImpl
import com.fernwallet.settings.support.SupportScreenImpl
import com.fernwallet.transaction.EditTransactionScreen
import com.fernwallet.transactions.TransactionsScreen

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
@Suppress("CyclomaticComplexMethod", "FunctionNaming")
fun BoxWithConstraintsScope.FernNavGraph(screen: Screen?) {
    when (screen) {
        null -> {
            // show nothing
        }

        is MainScreen -> MainScreen(screen = screen)
        is OnboardingScreen -> OnboardingScreen(screen = screen)
        is ExchangeRatesScreen -> ExchangeRatesScreen()
        is EditTransactionScreen -> EditTransactionScreen(screen = screen)
        is TransactionsScreen -> TransactionsScreen(screen = screen)
        is PieChartStatisticScreen -> PieChartStatisticScreen(screen = screen)
        is CategoriesScreen -> CategoriesScreen(screen = screen)
        is SettingsScreen -> SettingsScreen()
        is PlannedPaymentsScreen -> PlannedPaymentsScreen(screen = screen)
        is EditPlannedScreen -> EditPlannedScreen(screen = screen)
        is BalanceScreen -> BalanceScreen(screen = screen)
        is ImportScreen -> ImportCSVScreen(screen = screen)
        is ReportScreen -> ReportScreen(screen = screen)
        is BudgetScreen -> BudgetScreen(screen = screen)
        is LoansScreen -> LoansScreen(screen = screen)
        is LoanDetailsScreen -> LoanDetailsScreen(screen = screen)
        is SearchScreen -> SearchScreen(screen = screen)
        is CSVScreen -> CSVScreen(screen = screen)
        FeaturesScreen -> FeaturesScreenImpl()
        AttributionsScreen -> AttributionsScreenImpl()
        HelpSupportScreen -> HelpSupportScreenImpl()
        SupportScreen -> SupportScreenImpl()
        AppearanceScreen -> AppearanceScreenImpl()
        FinancialPreferencesScreen -> FinancialPreferencesScreenImpl()
        SecurityPrivacyScreen -> SecurityPrivacyScreenImpl()
        BackupDataScreen -> BackupDataScreenImpl()
        HelpAboutScreen -> HelpAboutScreenImpl()
        AutoBackupScreen -> AutoBackupScreenImpl()
        ReleasesScreen -> ReleasesScreenImpl()
        DisclaimerScreen -> DisclaimerScreenImpl()
        is CreditCardDetailsScreen -> CreditCardDetailsScreenImpl(screen = screen)
        is EditCreditCardScreen -> EditCreditCardScreenImpl(screen = screen)
        is PayCreditCardScreen -> PayCreditCardScreenImpl(screen = screen)
        is CreditCardStatementScreen -> CreditCardStatementScreenImpl(screen = screen)
    }
}
