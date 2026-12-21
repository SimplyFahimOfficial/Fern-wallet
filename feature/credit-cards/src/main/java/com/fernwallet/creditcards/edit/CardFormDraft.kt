package com.fernwallet.creditcards.edit

import android.os.Bundle
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.data.model.creditcard.CardAppearance
import com.fernwallet.data.model.creditcard.CardNetwork
import com.fernwallet.data.model.creditcard.CardStatus
import java.time.LocalDate

/**
 * The card form for a `SavedStateHandle` (ARCH-03). The form already holds the text as typed, so
 * amounts stay exact; enums and the date are saved by name and ISO text, and anything unreadable
 * falls back to the empty form's value instead of being guessed.
 */
fun CardForm.toBundle(): Bundle = Bundle().apply {
    putString("bankId", bankId)
    putString("customBankName", customBankName)
    putBoolean("useCustomBank", useCustomBank)
    putString("productId", productId)
    putString("customProductName", customProductName)
    putBoolean("useCustomProduct", useCustomProduct)
    putString("nickname", nickname)
    putString("currency", currency)
    putString("network", network?.name)
    putString("lastFour", lastFour)
    putString("creditLimit", creditLimit)
    putInt("statementDay", statementDay ?: NoValue)
    putString("dueRuleKind", dueRuleKind.name)
    putString("dueRuleValue", dueRuleValue)
    putString("openingOutstanding", openingOutstanding)
    putBoolean("openingIsCreditBalance", openingIsCreditBalance)
    putString("openingDate", openingDate.toString())
    putString("appearance", appearance.name)
    putBoolean("artManual", artManual)
    putString("icon", icon)
    putString("logoKey", art.logoKey)
    putString("customLogoPath", art.customLogoPath)
    putString("backgroundStyle", art.backgroundStyle.name)
    putIntArray("backgroundColors", art.backgroundColors.toIntArray())
    putFloat("gradientAngle", art.gradientAngle)
    putString("backgroundDesign", art.backgroundDesign)
    putBoolean("includeInBalance", includeInBalance)
    putBoolean("remindersEnabled", remindersEnabled)
    putInt("reminderDaysBefore", reminderDaysBefore)
    putString("status", status.name)
}

const val CardFormDraftKey = "edit_credit_card_draft"
const val NewCardIdKey = "edit_credit_card_new_id"
private const val NoValue = Int.MIN_VALUE

fun cardFormFromBundle(bundle: Bundle?): CardForm? {
    bundle ?: return null
    val empty = CardForm()
    return CardForm(
        bankId = bundle.getString("bankId"),
        customBankName = bundle.getString("customBankName").orEmpty(),
        useCustomBank = bundle.getBoolean("useCustomBank"),
        productId = bundle.getString("productId"),
        customProductName = bundle.getString("customProductName").orEmpty(),
        useCustomProduct = bundle.getBoolean("useCustomProduct"),
        nickname = bundle.getString("nickname").orEmpty(),
        currency = bundle.getString("currency").orEmpty(),
        network = bundle.getString("network")?.let { name -> CardNetwork.entries.find { it.name == name } },
        lastFour = bundle.getString("lastFour").orEmpty(),
        creditLimit = bundle.getString("creditLimit").orEmpty(),
        statementDay = bundle.getInt("statementDay", NoValue).takeIf { it != NoValue },
        dueRuleKind = bundle.getString("dueRuleKind")?.let { name -> DueRuleKind.entries.find { it.name == name } }
            ?: empty.dueRuleKind,
        dueRuleValue = bundle.getString("dueRuleValue").orEmpty(),
        openingOutstanding = bundle.getString("openingOutstanding").orEmpty(),
        openingIsCreditBalance = bundle.getBoolean("openingIsCreditBalance"),
        openingDate = bundle.getString("openingDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: empty.openingDate,
        appearance = bundle.getString("appearance")?.let { name -> CardAppearance.entries.find { it.name == name } }
            ?: empty.appearance,
        artManual = bundle.getBoolean("artManual"),
        icon = bundle.getString("icon"),
        art = AccountAppearance(
            logoKey = bundle.getString("logoKey"),
            customLogoPath = bundle.getString("customLogoPath"),
            backgroundStyle = bundle.getString("backgroundStyle")
                ?.let { name -> AccountBackgroundStyle.entries.find { it.name == name } }
                ?: empty.art.backgroundStyle,
            backgroundColors = bundle.getIntArray("backgroundColors")?.toList().orEmpty(),
            gradientAngle = bundle.getFloat("gradientAngle", empty.art.gradientAngle),
            backgroundDesign = bundle.getString("backgroundDesign"),
        ),
        includeInBalance = bundle.getBoolean("includeInBalance", empty.includeInBalance),
        remindersEnabled = bundle.getBoolean("remindersEnabled", empty.remindersEnabled),
        reminderDaysBefore = bundle.getInt("reminderDaysBefore", empty.reminderDaysBefore),
        status = bundle.getString("status")?.let { name -> CardStatus.entries.find { it.name == name } }
            ?: empty.status,
    )
}
