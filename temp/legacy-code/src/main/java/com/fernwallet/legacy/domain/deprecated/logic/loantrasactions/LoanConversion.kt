package com.fernwallet.legacy.domain.deprecated.logic.loantrasactions

/**
 * A loan record is in another currency than its loan and there is no usable exchange rate between them (FIN-03).
 * Saving such a record without a converted amount would count it at face value, so the save is refused instead.
 * Only currency codes are carried: they are shown to the user.
 */
class MissingLoanRateException(val from: String, val to: String) :
    Exception("No exchange rate between $from and $to")

/** What to do about a loan record's converted amount. */
internal sealed interface ConversionStep {
    /** Same currency as the loan: nothing is stored. */
    data object None : ConversionStep

    /** Convert again with the saved rates. */
    data object Convert : ConversionStep

    /** Keep this amount (the old one, or the old one scaled to the new amount). */
    data class Use(val amount: Double) : ConversionStep
}

/**
 * The rule behind `LoanTransactionsCore.computeConvertedAmount`, without the database. An edit that only changes the
 * amount scales the stored conversion, but only when that is meaningful: an old amount that is zero, negative or not
 * finite would divide into infinity or NaN, so the amount is converted again instead.
 */
internal fun conversionStep(
    sameCurrency: Boolean,
    recalculate: Boolean,
    currenciesChanged: Boolean,
    oldConverted: Double?,
    oldAmount: Double,
    newAmount: Double,
): ConversionStep = when {
    sameCurrency -> ConversionStep.None
    recalculate || currenciesChanged || oldConverted == null || !oldConverted.isFinite() -> ConversionStep.Convert
    oldAmount == newAmount -> ConversionStep.Use(oldConverted)
    !oldAmount.isFinite() || oldAmount <= 0.0 -> ConversionStep.Convert
    else -> (newAmount * (oldConverted / oldAmount)).takeIf { it.isFinite() }
        ?.let { ConversionStep.Use(it) }
        ?: ConversionStep.Convert
}
