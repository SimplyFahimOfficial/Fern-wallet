package com.fernwallet.home

import com.fernwallet.base.legacy.Transaction
import com.fernwallet.home.customerjourney.CustomerJourneyCardModel
import com.fernwallet.legacy.data.model.TimePeriod

sealed interface HomeEvent {
    data class SetUpcomingExpanded(val expanded: Boolean) : HomeEvent
    data class SetOverdueExpanded(val expanded: Boolean) : HomeEvent

    data object BalanceClick : HomeEvent
    data class SetExpanded(val expanded: Boolean) : HomeEvent

    data object SwitchTheme : HomeEvent

    /** The greeting's light/dark switch; [SwitchTheme] cycles through all four themes. */
    data class SetDarkMode(val dark: Boolean) : HomeEvent

    data class SetBuffer(val buffer: Double) : HomeEvent

    data class SetCurrency(val currency: String) : HomeEvent

    data class SetPeriod(val period: TimePeriod) : HomeEvent

    data class PayOrGetPlanned(val transaction: Transaction) : HomeEvent
    data class SkipPlanned(val transaction: Transaction) : HomeEvent
    data class SkipAllPlanned(val transactions: List<Transaction>) : HomeEvent

    data class DismissCustomerJourneyCard(val card: CustomerJourneyCardModel) : HomeEvent

    data object SelectNextMonth : HomeEvent
    data object SelectPreviousMonth : HomeEvent

    /** Swiped away on Home: deleted at once, with Undo. */
    data class DeleteTransaction(val transaction: Transaction) : HomeEvent

    /** The eye next to the balance: hide or show it, remembered like the Settings switch. */
    data object ToggleHideBalance : HomeEvent

    /** The savings-goal celebration played: don't play it again for this goal amount. */
    data object SavingsGoalCelebrated : HomeEvent

    /** The one-time Help & Support card was dismissed: hidden until the next install or update. */
    data object DismissHelpCard : HomeEvent

    /** The one-time Support My Work card was dismissed: hidden until the next install or update. */
    data object DismissSupportCard : HomeEvent

    /** The tab is shown again after another tab: reload its data. */
    data object Refresh : HomeEvent
}
