package com.fernwallet.onboarding

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.fernwallet.design.system.motion.FernMotion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.data.model.Category
import com.fernwallet.legacy.data.model.AccountBalance
import com.fernwallet.legacy.utils.onScreenStart
import com.fernwallet.navigation.OnboardingScreen
import com.fernwallet.navigation.StepBackHandler
import com.fernwallet.onboarding.steps.OnboardingAccounts
import com.fernwallet.onboarding.steps.OnboardingCategories
import com.fernwallet.onboarding.steps.OnboardingSetCurrency
import com.fernwallet.onboarding.steps.OnboardingSplashLogin
import com.fernwallet.onboarding.steps.OnboardingType
import com.fernwallet.onboarding.viewmodel.OnboardingViewModel
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateCategoryData
import kotlinx.collections.immutable.ImmutableList

@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.OnboardingScreen(screen: OnboardingScreen) {
    val viewModel: OnboardingViewModel = viewModel()

    val state by viewModel.state
    val uiState = viewModel.uiState()

    // Every step but the first one handles back itself; the login step lets the system leave the app.
    StepBackHandler(enabled = state != OnboardingState.LOGIN) { viewModel.onBackStep() }

    val isSystemDarkTheme = isSystemInDarkTheme()
    onScreenStart {
        viewModel.start(
            screen = screen,
            isSystemDarkMode = isSystemDarkTheme
        )
    }

    UI(
        onboardingState = state,
        currency = uiState.currency,

        accountSuggestions = uiState.accountSuggestions,
        accounts = uiState.accounts,

        categorySuggestions = uiState.categorySuggestions,
        categories = uiState.categories,

        onEvent = viewModel::onEvent

    )
}

@ExperimentalFoundationApi
@Composable
private fun BoxWithConstraintsScope.UI(
    onboardingState: OnboardingState,
    currency: FernCurrency,

    accountSuggestions: ImmutableList<CreateAccountData>,
    accounts: ImmutableList<AccountBalance>,

    categorySuggestions: ImmutableList<CreateCategoryData>,
    categories: ImmutableList<Category>,

    onEvent: (OnboardingEvent) -> Unit = {}
) {
    // Steps move along the same horizontal axis as screen navigation: forward slides in from
    // the right, going back (e.g. system back to the previous step) from the left.
    AnimatedContent(
        targetState = onboardingState,
        transitionSpec = {
            FernMotion.sharedAxisX(forward = targetState.ordinal >= initialState.ordinal)
        },
        // Splash and login are one screen with its own internal animation.
        contentKey = { if (it == OnboardingState.LOGIN) OnboardingState.SPLASH else it },
        label = "onboarding_step",
    ) { state ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Step(
                onboardingState = state,
                currency = currency,
                accountSuggestions = accountSuggestions,
                accounts = accounts,
                categorySuggestions = categorySuggestions,
                categories = categories,
                onEvent = onEvent,
            )
        }
    }
}

@ExperimentalFoundationApi
@Suppress("LongParameterList")
@Composable
private fun BoxWithConstraintsScope.Step(
    onboardingState: OnboardingState,
    currency: FernCurrency,
    accountSuggestions: ImmutableList<CreateAccountData>,
    accounts: ImmutableList<AccountBalance>,
    categorySuggestions: ImmutableList<CreateCategoryData>,
    categories: ImmutableList<Category>,
    onEvent: (OnboardingEvent) -> Unit,
) {
    when (onboardingState) {
        OnboardingState.SPLASH, OnboardingState.LOGIN -> {
            OnboardingSplashLogin(
                onboardingState = onboardingState,
                onSkip = { onEvent(OnboardingEvent.LoginOfflineAccount) }
            )
        }

        OnboardingState.CHOOSE_PATH -> {
            OnboardingType(
                onStartImport = { onEvent(OnboardingEvent.StartImport) },
                onStartFresh = { onEvent(OnboardingEvent.StartFresh) }
            )
        }

        OnboardingState.CURRENCY -> {
            OnboardingSetCurrency(
                preselectedCurrency = currency,
                onSetCurrency = { onEvent(OnboardingEvent.SetBaseCurrency(it)) }
            )
        }

        OnboardingState.ACCOUNTS -> {
            OnboardingAccounts(
                baseCurrency = currency.code,
                suggestions = accountSuggestions,
                accounts = accounts,

                onCreateAccount = { onEvent(OnboardingEvent.CreateAccount(it)) },
                onEditAccount = { account, newBalance ->
                    onEvent(
                        OnboardingEvent.EditAccount(
                            account,
                            newBalance
                        )
                    )
                },

                onDoneClick = { onEvent(OnboardingEvent.OnAddAccountsDone) },
                onSkip = { onEvent(OnboardingEvent.OnAddAccountsSkip) }
            )
        }

        OnboardingState.CATEGORIES -> {
            OnboardingCategories(
                suggestions = categorySuggestions,
                categories = categories,

                onCreateCategory = { onEvent(OnboardingEvent.CreateCategory(it)) },
                onEditCategory = { onEvent(OnboardingEvent.EditCategory(it)) },

                onDoneClick = { onEvent(OnboardingEvent.OnAddCategoriesDone) },
                onSkip = { onEvent(OnboardingEvent.OnAddCategoriesSkip) }
            )
        }
    }
}
