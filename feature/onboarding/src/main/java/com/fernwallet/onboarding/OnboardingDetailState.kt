package com.fernwallet.onboarding

import androidx.compose.runtime.Immutable
import com.fernwallet.data.model.Category
import com.fernwallet.legacy.data.model.AccountBalance
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateCategoryData
import kotlinx.collections.immutable.ImmutableList

@Immutable
data class OnboardingDetailState(
    val currency: FernCurrency,
    val accounts: ImmutableList<AccountBalance>,
    val accountSuggestions: ImmutableList<CreateAccountData>,
    val categories: ImmutableList<Category>,
    val categorySuggestions: ImmutableList<CreateCategoryData>
)
