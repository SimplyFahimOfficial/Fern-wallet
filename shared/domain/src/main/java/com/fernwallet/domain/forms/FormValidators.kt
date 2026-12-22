package com.fernwallet.domain.forms

import java.util.UUID

/** The fields an editor can mark invalid, in the order they appear on screen (INT-03). */
enum class FormField { Name, Account, Amount, ToAccount, Rate, Schedule }

enum class FormError {
    NameRequired,
    AccountRequired,
    AmountRequired,
    SameTransferAccounts,
    ToAccountRequired,
    ExchangeRateRequired,
    ScheduleRequired,
}

data class FormIssue(val field: FormField, val error: FormError)

/**
 * What stops a legacy editor from saving, as data instead of a disabled button: each issue names the field to
 * mark and the message to show. The result is ordered like the screen, so `first()` is the field to focus. An
 * empty list means the form can be saved. Pure, so it is tested without a screen.
 */
object FormValidators {
    fun budget(name: String, amount: Double): List<FormIssue> = listOfNotNull(
        nameIssue(name),
        amountIssue(amount),
    )

    fun loan(name: String, amount: Double, hasAccount: Boolean): List<FormIssue> = listOfNotNull(
        nameIssue(name),
        accountIssue(hasAccount),
        amountIssue(amount),
    )

    fun loanRecord(amount: Double, hasAccount: Boolean): List<FormIssue> = listOfNotNull(
        accountIssue(hasAccount),
        amountIssue(amount),
    )

    /**
     * A transaction, in the order the editor shows it. A transfer's accounts come first, and a missing account is
     * said before "the same account" (two accounts that are both missing are not the same account, they are
     * missing). Then the amount, then the rate a transfer between currencies needs (without one the destination
     * amount would be 1:1). Accounts are compared by id: two loads of one account are one account.
     */
    fun transaction(
        amount: Double,
        isTransfer: Boolean,
        fromAccountId: UUID?,
        toAccountId: UUID?,
        rateMissing: Boolean,
    ): List<FormIssue> = listOfNotNull(
        if (isTransfer && fromAccountId == null) FormIssue(FormField.Account, FormError.AccountRequired) else null,
        if (isTransfer && toAccountId == null) FormIssue(FormField.ToAccount, FormError.ToAccountRequired) else null,
        if (isTransfer && fromAccountId != null && fromAccountId == toAccountId) {
            FormIssue(FormField.ToAccount, FormError.SameTransferAccounts)
        } else {
            null
        },
        amountIssue(amount),
        if (isTransfer && rateMissing) FormIssue(FormField.Rate, FormError.ExchangeRateRequired) else null,
    )

    /** A planned payment needs an amount and a schedule (a start date, and an interval when it repeats). */
    fun plannedPayment(amount: Double, hasSchedule: Boolean): List<FormIssue> = listOfNotNull(
        amountIssue(amount),
        if (!hasSchedule) FormIssue(FormField.Schedule, FormError.ScheduleRequired) else null,
    )

    private fun nameIssue(name: String): FormIssue? =
        if (name.isBlank()) FormIssue(FormField.Name, FormError.NameRequired) else null

    private fun accountIssue(hasAccount: Boolean): FormIssue? =
        if (!hasAccount) FormIssue(FormField.Account, FormError.AccountRequired) else null

    // Finite and strictly positive: NaN and infinity are not amounts (positive infinity passes `> 0`).
    private fun amountIssue(amount: Double): FormIssue? =
        if (!(amount.isFinite() && amount > 0.0)) FormIssue(FormField.Amount, FormError.AmountRequired) else null
}

fun List<FormIssue>.errorFor(field: FormField): FormError? = firstOrNull { it.field == field }?.error
