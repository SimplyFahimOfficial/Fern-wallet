package com.ivy.domain.forms

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.Test

class FormValidatorsTest {
    @Test
    fun `a budget needs a name and a positive amount`() {
        FormValidators.budget("Food", 10.0).shouldBeEmpty()
        FormValidators.budget("", 10.0) shouldBe listOf(FormIssue(FormField.Name, FormError.NameRequired))
        FormValidators.budget("   ", 10.0).first().error shouldBe FormError.NameRequired
        FormValidators.budget("Food", 0.0) shouldBe listOf(FormIssue(FormField.Amount, FormError.AmountRequired))
    }

    @Test
    fun `a loan reports every problem in screen order`() {
        FormValidators.loan("", 0.0, hasAccount = false).map { it.field } shouldBe
            listOf(FormField.Name, FormField.Account, FormField.Amount)
        FormValidators.loan("Car", 5.0, hasAccount = false) shouldBe
            listOf(FormIssue(FormField.Account, FormError.AccountRequired))
        FormValidators.loan("Car", 5.0, hasAccount = true).shouldBeEmpty()
    }

    @Test
    fun `a loan record needs an account and a positive amount`() {
        FormValidators.loanRecord(0.0, hasAccount = false).map { it.field } shouldBe
            listOf(FormField.Account, FormField.Amount)
        FormValidators.loanRecord(1.0, hasAccount = true).shouldBeEmpty()
    }

    @Test
    fun `negative, zero and NaN amounts are all invalid`() {
        listOf(-1.0, -0.0, 0.0, Double.NaN).forEach {
            FormValidators.budget("Food", it).map { issue -> issue.field } shouldBe listOf(FormField.Amount)
        }
        FormValidators.budget("Food", Double.MIN_VALUE).shouldBeEmpty()
    }

    @Test
    fun `errorFor finds the message of one field`() {
        val issues = FormValidators.loan("", 1.0, hasAccount = false)
        issues.errorFor(FormField.Name) shouldBe FormError.NameRequired
        issues.errorFor(FormField.Account) shouldBe FormError.AccountRequired
        issues.errorFor(FormField.Amount) shouldBe null
    }
}
