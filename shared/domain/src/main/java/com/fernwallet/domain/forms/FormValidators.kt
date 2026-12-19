package com.fernwallet.domain.forms

/** The fields an editor can mark invalid, in the order they appear on screen (INT-03). */
enum class FormField { Name, Account, Amount }

enum class FormError { NameRequired, AccountRequired, AmountRequired }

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

    private fun nameIssue(name: String): FormIssue? =
        if (name.isBlank()) FormIssue(FormField.Name, FormError.NameRequired) else null

    private fun accountIssue(hasAccount: Boolean): FormIssue? =
        if (!hasAccount) FormIssue(FormField.Account, FormError.AccountRequired) else null

    // Finite and strictly positive: NaN and infinity are not amounts (positive infinity passes `> 0`).
    private fun amountIssue(amount: Double): FormIssue? =
        if (!(amount.isFinite() && amount > 0.0)) FormIssue(FormField.Amount, FormError.AmountRequired) else null
}

fun List<FormIssue>.errorFor(field: FormField): FormError? = firstOrNull { it.field == field }?.error
