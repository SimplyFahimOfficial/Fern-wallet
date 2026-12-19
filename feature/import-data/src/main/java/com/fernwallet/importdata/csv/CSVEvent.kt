package com.fernwallet.importdata.csv

import android.net.Uri
import com.fernwallet.onboarding.viewmodel.OnboardingViewModel

sealed interface CSVEvent {
    data class FilePicked(val uri: Uri) : CSVEvent

    data class MapAmount(val index: Int, val name: String) : CSVEvent
    data class AmountMultiplier(val multiplier: Int) : CSVEvent
    data class MapType(val index: Int, val name: String) : CSVEvent
    data class TypeMetaChange(val meta: TrnTypeMetadata) :
        CSVEvent

    data class MapDate(val index: Int, val name: String) : CSVEvent
    data class DataMetaChange(val meta: DateMetadata) :
        CSVEvent

    data class MapAccount(val index: Int, val name: String) : CSVEvent
    data class MapAccountCurrency(val index: Int, val name: String) :
        CSVEvent

    data class MapToAccount(val index: Int, val name: String) : CSVEvent
    data class MapToAccountCurrency(val index: Int, val name: String) :
        CSVEvent

    data class MapToAmount(val index: Int, val name: String) : CSVEvent
    data class ToAmountMetaChange(val multiplier: Int) : CSVEvent

    data class MapCategory(val index: Int, val name: String) : CSVEvent
    data class MapTitle(val index: Int, val name: String) : CSVEvent
    data class MapDescription(val index: Int, val name: String) : CSVEvent

    data object Continue : CSVEvent
    data object ResetState : CSVEvent

    /** Include or exclude a row of the review. */
    data class ToggleRow(val line: Int) : CSVEvent
    data object ConfirmImport : CSVEvent

    /** Back from the review to the column mapping; the review is rebuilt on the next Continue. */
    data object BackToMapping : CSVEvent
    data object CancelImport : CSVEvent

    data class FinishImport(
        val launchedFromOnboarding: Boolean,
        val onboardingViewModel: OnboardingViewModel
    ) : CSVEvent
}
