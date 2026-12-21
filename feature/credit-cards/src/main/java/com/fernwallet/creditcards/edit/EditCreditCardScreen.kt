package com.fernwallet.creditcards.edit

import android.widget.Toast
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import com.fernwallet.creditcards.ui.SecondaryButton
import com.fernwallet.creditcards.ui.accountColor
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.legacy.ui.component.account.AccountBackgroundSheet
import com.fernwallet.legacy.ui.component.account.rememberImagePicker
import com.fernwallet.ui.design.CardDesigns
import com.fernwallet.ui.design.DesignGroup
import com.fernwallet.ui.logo.AccountLogo
import com.fernwallet.ui.logo.BankCatalog
import com.fernwallet.ui.logo.BankSelectorSheet
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.ui.theme.Red
import com.fernwallet.wallet.ui.theme.modal.AppearanceBox
import com.fernwallet.wallet.ui.theme.modal.AppearanceBoxRow
import com.fernwallet.wallet.ui.theme.modal.CardBoxPreview
import com.fernwallet.wallet.ui.theme.modal.CurrencyModal
import com.fernwallet.wallet.ui.theme.modal.IconBoxPreview
import com.fernwallet.wallet.ui.theme.modal.IconLogoPickerModal
import com.fernwallet.wallet.ui.theme.modal.LogoOptions
import com.fernwallet.wallet.ui.theme.modal.PickerSelection
import com.fernwallet.wallet.ui.theme.modal.pickerSelectionOf
import com.fernwallet.wallet.ui.theme.modal.with
import java.util.Currency
import java.util.UUID
import com.fernwallet.ui.notifications.NotificationsOffNotice
import com.fernwallet.ui.notifications.rememberNotificationPermissionRequest
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.creditcards.ui.CardLoading
import com.fernwallet.creditcards.ui.CardScreen
import com.fernwallet.creditcards.ui.CardVisualData
import com.fernwallet.creditcards.ui.ChoiceChip
import com.fernwallet.creditcards.ui.CreditCardVisual
import com.fernwallet.creditcards.ui.Disclaimer
import com.fernwallet.creditcards.ui.FormField
import com.fernwallet.creditcards.ui.IssuerMonogram
import com.fernwallet.creditcards.ui.PrimaryButton
import com.fernwallet.creditcards.ui.SectionTitle
import com.fernwallet.creditcards.ui.VerticalSpace
import com.fernwallet.creditcards.ui.mediumDate
import com.fernwallet.creditcards.ui.palette
import com.fernwallet.data.creditcard.CatalogueBank
import com.fernwallet.data.creditcard.CatalogueProduct
import com.fernwallet.data.model.creditcard.CardAppearance
import com.fernwallet.data.model.creditcard.CardNetwork
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.navigation.EditCreditCardScreen
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.Fern
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun EditCreditCardScreenImpl(screen: EditCreditCardScreen) {
    val viewModel: EditCreditCardViewModel = viewModel()
    LaunchedEffect(screen) { viewModel.start(screen) }
    val requestNotifications = rememberNotificationPermissionRequest()
    EditCreditCardUi(
        state = viewModel.uiState(),
        onEvent = viewModel::onEvent,
        onRemindersTurnedOn = requestNotifications, // REL-01: asked when the user wants reminders
        notificationsNotice = { NotificationsOffNotice() },
    )
}

@Composable
fun EditCreditCardUi(
    state: EditCardState,
    onEvent: (EditCardEvent) -> Unit,
    onRemindersTurnedOn: () -> Unit = {},
    notificationsNotice: @Composable () -> Unit = {},
) {
    val nav = navigation()
    val form = state.form
    var bankSheet by remember { mutableStateOf(false) }
    var currencyModal by remember { mutableStateOf(false) }
    var iconPicker by remember { mutableStateOf(false) }
    var backgroundSheet by remember { mutableStateOf(false) }
    val currencyId = remember { UUID.randomUUID() }
    val pickerId = remember { UUID.randomUUID() }
    val pickImage = rememberImagePicker { uri -> onEvent(EditCardEvent.ImportImage(uri)) }
    val context = LocalContext.current
    if (state.imageImportFailed) {
        LaunchedEffect(Unit) {
            Toast.makeText(context, R.string.logo_upload_failed, Toast.LENGTH_SHORT).show()
            onEvent(EditCardEvent.ImageFailureShown)
        }
    }
    // The picker and the currency list are modals of the app, which need a box to open in.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        CardScreen(
            title = stringResource(if (state.isEdit) R.string.cc_edit_card else R.string.cc_add_card),
            onBack = { nav.back() },
            backDescription = stringResource(R.string.cc_back),
            bottomBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SecondaryButton(
                        modifier = Modifier.weight(1f).testTag("card_cancel"),
                        text = stringResource(R.string.cc_cancel),
                        onClick = { nav.back() }
                    )
                    PrimaryButton(
                        modifier = Modifier.weight(1f).testTag("card_save"),
                        text = stringResource(if (state.isEdit) R.string.cc_save_changes else R.string.cc_add_card),
                        enabled = !state.loading && !state.saving,
                        onClick = { onEvent(EditCardEvent.Save) }
                    )
                }
            }
        ) {
            if (state.loading) {
                CardLoading()
                return@CardScreen
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                CreditCardVisual(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    data = CardVisualData(
                        nickname = form.nickname.ifBlank {
                            state.selectedProduct?.name
                                ?: form.customProductName.ifBlank { stringResource(R.string.cc_new_card) }
                        },
                        issuerName = state.selectedBank?.displayName ?: form.customBankName.takeIf { it.isNotBlank() },
                        productName = state.selectedProduct?.name ?: form.customProductName.takeIf { it.isNotBlank() },
                        network = form.network,
                        lastFour = form.lastFour.takeIf { it.length == LastFourLength },
                        appearance = form.appearance,
                        art = form.art,
                        icon = form.icon,
                    )
                )
                Disclaimer(stringResource(R.string.cc_illustration_note))

                NameSection(state, onEvent)
                BankSection(state, onEvent) { bankSheet = true }
                ProductSection(state, onEvent)
                MoneySection(state, onEvent) { currencyModal = true }
                DetailsSection(state, onEvent)
                BillingSection(state, onEvent)
                OpeningSection(state, onEvent)
                DesignSection(
                    form = form,
                    onIcon = { iconPicker = true },
                    onBackground = { backgroundSheet = true },
                )
                PreferencesSection(state, onEvent, onRemindersTurnedOn, notificationsNotice)
                VerticalSpace(24.dp)
            }
        }

        CurrencyModal(
            title = stringResource(R.string.choose_currency),
            initialCurrency = FernCurrency.fromCode(form.currency),
            visible = currencyModal,
            dismiss = { currencyModal = false },
            id = currencyId,
        ) { code -> update(onEvent) { it.copy(currency = code) } }

        IconLogoPickerModal(
            visible = iconPicker,
            initial = pickerSelectionOf(form.icon, form.art),
            color = form.appearance.accountColor(),
            logos = LogoOptions(
                accountName = form.nickname,
                customImagePath = state.importedImage,
                fallback = pickerSelectionOf(form.icon, form.art.copy(customLogoPath = null)),
                onPickImage = pickImage,
                onRemoveImage = { onEvent(EditCardEvent.RemoveImage) },
            ),
            dismiss = {
                iconPicker = false
                onEvent(EditCardEvent.SyncImage)
            },
            id = pickerId,
        ) { chosen ->
            if (chosen != null) {
                update(onEvent) {
                    it.copy(
                        art = it.art.with(chosen),
                        icon = (chosen as? PickerSelection.Icon)?.id ?: it.icon,
                        artManual = true,
                    )
                }
            }
        }
    }

    if (bankSheet) {
        BankSelectorSheet(
            onSelect = { bank ->
                bankSheet = false
                onEvent(EditCardEvent.SelectListedBank(bank))
            },
            onNotListed = { typed ->
                bankSheet = false
                onEvent(EditCardEvent.UseCustomBank(typed))
            },
            onDismiss = { bankSheet = false },
        )
    }
    if (backgroundSheet) {
        // A card without a design of its own is one of the classic looks: show that one as selected.
        val shown = if (form.art.backgroundDesign == null && form.art.backgroundStyle != AccountBackgroundStyle.Gradient) {
            form.art.copy(backgroundDesign = CardDesigns.classic(form.appearance.name)?.id)
        } else {
            form.art
        }
        AccountBackgroundSheet(
            appearance = shown,
            accountName = form.nickname.ifBlank { stringResource(R.string.cc_new_card) },
            accountColor = form.appearance.accountColor(),
            surface = UI.colors.medium,
            onChange = { changed -> update(onEvent) { it.withBackground(changed) } },
            onPickImage = null,
            onDismiss = { backgroundSheet = false },
            plainStyles = false,
        )
    }
}

/** The form after the background sheet changed [art]: a classic look is the card's own enum, any other is its art. */
internal fun CardForm.withBackground(changed: AccountAppearance): CardForm {
    val design = CardDesigns.find(changed.backgroundDesign)
    val classic = design?.takeIf { it.group == DesignGroup.Classic }
        ?.let { d -> CardAppearance.entries.firstOrNull { "classic_" + it.name.lowercase() == d.id } }
    return if (classic != null) {
        copy(
            appearance = classic,
            art = changed.copy(
                backgroundStyle = AccountBackgroundStyle.Solid,
                backgroundColors = emptyList(),
                backgroundDesign = null,
            ),
        )
    } else {
        copy(art = changed)
    }
}

private fun update(onEvent: (EditCardEvent) -> Unit, transform: (CardForm) -> CardForm): Unit =
    onEvent(EditCardEvent.Update(transform))

@StringRes
private fun errorRes(state: EditCardState, field: CardFormField): Int? = state.errors[field]?.let {
    when (it) {
        CardFormError.NICKNAME_REQUIRED -> R.string.cc_error_nickname
        CardFormError.CURRENCY_INVALID -> R.string.cc_error_currency
        CardFormError.BANK_REQUIRED -> R.string.cc_error_bank
        CardFormError.LAST_FOUR_INVALID -> R.string.cc_error_last_four
        CardFormError.LIMIT_INVALID -> R.string.cc_error_limit
        CardFormError.DUE_RULE_INVALID -> R.string.cc_error_due_rule
        CardFormError.DUE_RULE_NEEDS_STATEMENT_DAY -> R.string.cc_error_due_needs_statement
        CardFormError.OPENING_INVALID -> R.string.cc_error_opening
        CardFormError.OPENING_DATE_IN_FUTURE -> R.string.cc_error_opening_date
    }
}

@Composable
private fun NameSection(state: EditCardState, onEvent: (EditCardEvent) -> Unit) {
    SectionTitle(stringResource(R.string.cc_card_details))
    FormField(
        value = state.form.nickname,
        onValueChange = { v -> update(onEvent) { it.copy(nickname = v) } },
        label = stringResource(R.string.cc_nickname),
        supportingText = stringResource(R.string.cc_nickname_hint),
        error = errorRes(state, CardFormField.NICKNAME)?.let { stringResource(it) },
    )
}

/** The issuing bank as one compact field: its logo and name, or a prompt; it opens the searchable list of banks. */
@Composable
private fun BankSection(state: EditCardState, onEvent: (EditCardEvent) -> Unit, onOpen: () -> Unit) {
    val form = state.form
    val name = state.selectedBank?.displayName ?: form.customBankName.takeIf { form.useCustomBank && it.isNotBlank() }
    val error = errorRes(state, CardFormField.BANK)?.let { stringResource(it) }
    Text(
        modifier = Modifier.padding(start = 24.dp, end = 16.dp, top = 12.dp),
        text = stringResource(R.string.cc_issuing_bank),
        style = UI.typo.nC.style(color = if (error != null) Red else UI.colors.gray, fontWeight = FontWeight.Bold)
    )
    val listed = name?.let(BankCatalog::match)
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(UI.shapes.r4)
            .background(UI.colors.medium)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(12.dp)
            .testTag("card_bank_field"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (listed != null) {
            AccountLogo(logoKey = listed.id, customLogoPath = null, name = listed.name, color = Fern, size = 40.dp)
            Spacer(Modifier.width(12.dp))
        }
        Text(
            modifier = Modifier.weight(1f),
            text = name ?: stringResource(R.string.bank_field_empty),
            style = UI.typo.b2.style(
                color = if (name != null) UI.colors.pureInverse else UI.colors.gray,
                fontWeight = FontWeight.Bold
            ),
        )
        Text(
            text = stringResource(R.string.cc_change),
            style = UI.typo.b2.style(color = Fern, fontWeight = FontWeight.Bold)
        )
    }
    error?.let { Text(modifier = Modifier.padding(horizontal = 24.dp), text = it, style = UI.typo.nC.style(color = Red)) }
    if (form.useCustomBank) {
        FormField(
            value = form.customBankName,
            onValueChange = { v -> update(onEvent) { it.copy(customBankName = v) } },
            label = stringResource(R.string.cc_bank_name),
        )
    }
}

@Composable
private fun ProductSection(state: EditCardState, onEvent: (EditCardEvent) -> Unit) {
    val form = state.form
    if (state.selectedBank == null && !form.useCustomBank) return
    SectionTitle(stringResource(R.string.cc_card_product))
    when {
        state.selectedProduct != null -> SelectedRow(
            title = state.selectedProduct.name,
            subtitle = listOfNotNull(
                state.selectedProduct.coBrandPartner,
                stringResource(R.string.cc_verified_on, state.selectedProduct.verifiedOn ?: state.catalogueVerifiedOn),
            ).joinToString(" · "),
            monogramOf = null,
            changeLabel = stringResource(R.string.cc_change),
            onChange = { onEvent(EditCardEvent.ChangeProduct) },
        )

        form.useCustomProduct || !state.bankHasProducts -> {
            FormField(
                value = form.customProductName,
                onValueChange = { v -> update(onEvent) { it.copy(customProductName = v) } },
                label = stringResource(R.string.cc_product_name_optional),
                supportingText = stringResource(R.string.cc_product_name_hint),
            )
            if (state.bankHasProducts) {
                TextButton(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    onClick = { onEvent(EditCardEvent.ChangeProduct) }
                ) { Text(stringResource(R.string.cc_search_catalogue), color = Fern) }
            }
        }

        else -> {
            FormField(
                value = state.productQuery,
                onValueChange = { onEvent(EditCardEvent.ProductQuery(it)) },
                label = stringResource(R.string.cc_search_product),
                imeAction = ImeAction.Search,
            )
            state.productResults.forEach { product ->
                ProductRow(product) { onEvent(EditCardEvent.SelectProduct(product)) }
            }
            OptionRow(
                text = stringResource(R.string.cc_product_not_listed),
                onClick = { onEvent(EditCardEvent.UseCustomProduct) }
            )
        }
    }
}

/** Currency (a list, never typed) and credit limit (optional: empty stays empty, never zero). */
@Composable
private fun MoneySection(state: EditCardState, onEvent: (EditCardEvent) -> Unit, onCurrency: () -> Unit) {
    val form = state.form
    val locked = state.isEdit && state.hasTransactions
    CurrencyField(
        code = form.currency,
        enabled = !locked,
        supportingText = if (locked) stringResource(R.string.cc_currency_locked) else null,
        error = errorRes(state, CardFormField.CURRENCY)?.let { stringResource(it) },
        onClick = onCurrency,
    )
    FormField(
        value = form.creditLimit,
        onValueChange = { v -> update(onEvent) { it.copy(creditLimit = v) } },
        label = stringResource(R.string.cc_credit_limit),
        error = errorRes(state, CardFormField.LIMIT)?.let { stringResource(it) },
        keyboardType = KeyboardType.Decimal,
        prefix = form.currency.takeIf { it.isNotBlank() }?.let { "$it " },
    )
}

/** The whole field opens the currency list; it shows the code and the currency's name in the user's language. */
@Composable
private fun CurrencyField(
    code: String,
    enabled: Boolean,
    supportingText: String?,
    error: String?,
    onClick: () -> Unit,
) {
    val name = remember(code) { currencyName(code) }
    Text(
        modifier = Modifier.padding(start = 24.dp, end = 16.dp, top = 12.dp),
        text = stringResource(R.string.cc_currency),
        style = UI.typo.nC.style(color = if (error != null) Red else UI.colors.gray, fontWeight = FontWeight.Bold)
    )
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(UI.shapes.r4)
            .background(UI.colors.medium)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(16.dp)
            .testTag("card_currency_field"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = code.uppercase().ifBlank { stringResource(R.string.cc_currency) },
            style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.ExtraBold)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            modifier = Modifier.weight(1f),
            text = name.orEmpty(),
            style = UI.typo.b2.style(color = UI.colors.gray, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    (error ?: supportingText)?.let {
        Text(
            modifier = Modifier.padding(horizontal = 24.dp),
            text = it,
            style = UI.typo.nC.style(color = if (error != null) Red else UI.colors.gray)
        )
    }
}

/** A currency's name in the device's language ("Indian Rupee"); the app's own name for one the platform lacks. */
private fun currencyName(code: String): String? =
    runCatching { Currency.getInstance(code.uppercase()).displayName }.getOrNull()
        ?: FernCurrency.fromCode(code)?.name

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsSection(state: EditCardState, onEvent: (EditCardEvent) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        val form = state.form
        FormField(
            value = form.lastFour,
            onValueChange = { v ->
                update(onEvent) { it.copy(lastFour = v.filter(Char::isDigit).take(LastFourLength)) }
            },
            label = stringResource(R.string.cc_last_four),
            supportingText = stringResource(R.string.cc_last_four_hint),
            error = errorRes(state, CardFormField.LAST_FOUR)?.let { stringResource(it) },
            keyboardType = KeyboardType.NumberPassword,
        )
        Text(
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp),
            text = stringResource(R.string.cc_network),
            style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Bold)
        )
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CardNetwork.entries.forEach { network ->
                ChoiceChip(
                    text = network.displayName,
                    selected = form.network == network,
                    onClick = {
                        update(onEvent) { it.copy(network = if (it.network == network) null else network) }
                    }
                )
            }
        }
    }
}

@Composable
private fun BillingSection(state: EditCardState, onEvent: (EditCardEvent) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        val form = state.form
        SectionTitle(stringResource(R.string.cc_billing))
        Disclaimer(stringResource(R.string.cc_billing_hint))
        Text(
            modifier = Modifier.padding(start = 24.dp, top = 4.dp, bottom = 4.dp),
            text = stringResource(R.string.cc_statement_day),
            style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Bold)
        )
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ChoiceChip(
                text = stringResource(R.string.cc_not_set),
                selected = form.statementDay == null,
                onClick = { update(onEvent) { it.copy(statementDay = null) } }
            )
            for (day in 1..CardForm.MAX_DAY_OF_MONTH) {
                val dayDescription = stringResource(R.string.cc_statement_day_description, day)
                ChoiceChip(
                    modifier = Modifier.semantics { contentDescription = dayDescription },
                    text = day.toString(),
                    selected = form.statementDay == day,
                    onClick = { update(onEvent) { it.copy(statementDay = day) } }
                )
            }
        }
        if ((form.statementDay ?: 0) > ShortMonthDay) {
            Disclaimer(stringResource(R.string.cc_statement_day_short_months))
        }
        Text(
            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 4.dp),
            text = stringResource(R.string.cc_due_date_rule),
            style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Bold)
        )
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChoiceChip(
                text = stringResource(R.string.cc_not_set),
                selected = form.dueRuleKind == DueRuleKind.NONE,
                onClick = { update(onEvent) { it.copy(dueRuleKind = DueRuleKind.NONE) } }
            )
            ChoiceChip(
                text = stringResource(R.string.cc_days_after_statement),
                selected = form.dueRuleKind == DueRuleKind.DAYS_AFTER_STATEMENT,
                onClick = { update(onEvent) { it.copy(dueRuleKind = DueRuleKind.DAYS_AFTER_STATEMENT) } }
            )
            ChoiceChip(
                text = stringResource(R.string.cc_day_of_month),
                selected = form.dueRuleKind == DueRuleKind.DAY_OF_MONTH,
                onClick = { update(onEvent) { it.copy(dueRuleKind = DueRuleKind.DAY_OF_MONTH) } }
            )
        }
        if (form.dueRuleKind != DueRuleKind.NONE) {
            FormField(
                value = form.dueRuleValue,
                onValueChange = { v -> update(onEvent) { it.copy(dueRuleValue = v.filter(Char::isDigit).take(2)) } },
                label = stringResource(
                    if (form.dueRuleKind == DueRuleKind.DAYS_AFTER_STATEMENT) R.string.cc_days else R.string.cc_day
                ),
                supportingText = stringResource(R.string.cc_due_hint),
                error = errorRes(state, CardFormField.DUE_RULE)?.let { stringResource(it) },
                keyboardType = KeyboardType.Number,
            )
        } else {
            errorRes(state, CardFormField.DUE_RULE)?.let { stringResource(it) }?.let { Disclaimer(it) }
        }
    }
}

@Composable
private fun OpeningSection(state: EditCardState, onEvent: (EditCardEvent) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        val form = state.form
        SectionTitle(stringResource(R.string.cc_opening_balance))
        Disclaimer(stringResource(R.string.cc_opening_hint))
        FormField(
            value = form.openingOutstanding,
            onValueChange = { v -> update(onEvent) { it.copy(openingOutstanding = v) } },
            label = stringResource(R.string.cc_opening_amount),
            error = errorRes(state, CardFormField.OPENING)?.let { stringResource(it) },
            keyboardType = KeyboardType.Decimal,
            prefix = form.currency.takeIf { it.isNotBlank() }?.let { "$it " },
        )
        SwitchRow(
            text = stringResource(R.string.cc_opening_is_credit),
            checked = form.openingIsCreditBalance,
            onChange = { c -> update(onEvent) { it.copy(openingIsCreditBalance = c) } },
        )
        DateRow(
            label = stringResource(R.string.cc_opening_date),
            date = form.openingDate,
            maxDate = state.today,
            error = errorRes(state, CardFormField.OPENING_DATE)?.let { stringResource(it) },
            onDate = { d -> update(onEvent) { it.copy(openingDate = d) } },
        )
    }
}

/** Icon and card background, side by side; each opens its own picker and changes only itself. */
@Composable
private fun DesignSection(form: CardForm, onIcon: () -> Unit, onBackground: () -> Unit) {
    SectionTitle(stringResource(R.string.cc_appearance))
    val palette = form.appearance.palette()
    val color = palette.end
    AppearanceBoxRow {
        AppearanceBox(
            label = stringResource(R.string.card_icon),
            testTag = "card_icon_box",
            onClick = onIcon,
        ) {
            IconBoxPreview(
                appearance = form.art,
                name = form.nickname,
                color = color,
                iconName = form.icon,
                tint = Color.White,
                defaultIcon = R.drawable.ic_custom_account_s,
            )
        }
        AppearanceBox(
            label = stringResource(R.string.card_background),
            testTag = "card_background_box",
            onClick = onBackground,
        ) {
            // A card without a design of its own shows its classic look.
            val own = form.art.backgroundDesign != null || form.art.backgroundStyle == AccountBackgroundStyle.Gradient
            val shown = if (own) form.art else form.art.copy(backgroundDesign = CardDesigns.classic(form.appearance.name)?.id)
            CardBoxPreview(shown, color)
        }
    }
}

@Composable
private fun PreferencesSection(
    state: EditCardState,
    onEvent: (EditCardEvent) -> Unit,
    onRemindersTurnedOn: () -> Unit,
    notificationsNotice: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        val form = state.form
        SectionTitle(stringResource(R.string.cc_preferences))
        SwitchRow(
            text = stringResource(R.string.cc_include_in_balance),
            description = stringResource(R.string.cc_include_in_balance_hint),
            checked = form.includeInBalance,
            onChange = { c -> update(onEvent) { it.copy(includeInBalance = c) } },
        )
        SwitchRow(
            text = stringResource(R.string.cc_reminders),
            description = stringResource(R.string.cc_reminders_hint),
            checked = form.remindersEnabled,
            onChange = { c ->
                update(onEvent) { it.copy(remindersEnabled = c) }
                if (c) onRemindersTurnedOn()
            },
        )
        if (form.remindersEnabled) {
            notificationsNotice()
            Text(
                modifier = Modifier.padding(start = 24.dp, top = 4.dp, bottom = 4.dp),
                text = stringResource(R.string.cc_remind_days_before),
                style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Bold)
            )
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReminderDayOptions.forEach { days ->
                    ChoiceChip(
                        text = if (days == 0) stringResource(R.string.cc_only_on_due_date) else days.toString(),
                        selected = form.reminderDaysBefore == days,
                        onClick = { update(onEvent) { it.copy(reminderDaysBefore = days) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectedRow(
    title: String,
    subtitle: String?,
    monogramOf: String?,
    changeLabel: String,
    onChange: () -> Unit,
) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(UI.shapes.r4)
            .background(UI.colors.medium)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        monogramOf?.let {
            IssuerMonogram(name = it, size = 40.dp, onDark = false)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold))
            subtitle?.let { Text(it, style = UI.typo.nC.style(color = UI.colors.gray)) }
        }
        TextButton(onClick = onChange) { Text(changeLabel, color = Fern) }
    }
}

@Composable
private fun BankRow(bank: CatalogueBank, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IssuerMonogram(name = bank.displayName, size = 36.dp, onDark = false)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                bank.displayName,
                style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold)
            )
            Text(
                text = if (bank.creditCardIssuer) {
                    stringResource(R.string.cc_issues_credit_cards)
                } else {
                    stringResource(R.string.cc_no_cards_reported)
                },
                style = UI.typo.nC.style(color = UI.colors.gray)
            )
        }
    }
}

@Composable
private fun ProductRow(product: CatalogueProduct, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Text(product.name, style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold))
        val meta = listOfNotNull(
            product.networks.takeIf { it.isNotEmpty() }?.joinToString { n ->
                CardNetwork.entries.firstOrNull { it.name == n }?.displayName ?: n
            },
            product.coBrandPartner,
        )
        if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = UI.typo.nC.style(color = UI.colors.gray))
    }
}

@Composable
private fun OptionRow(text: String, onClick: () -> Unit) {
    Text(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        text = text,
        style = UI.typo.b2.style(color = Fern, fontWeight = FontWeight.Bold)
    )
}

@Composable
internal fun SwitchRow(
    text: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    description: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { onChange(!checked) }
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.SemiBold))
            description?.let { Text(it, style = UI.typo.nC.style(color = UI.colors.gray)) }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null, // the whole row is the toggle
            colors = SwitchDefaults.colors(checkedTrackColor = Fern)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateRow(
    label: String,
    date: LocalDate?,
    onDate: (LocalDate) -> Unit,
    maxDate: LocalDate? = null,
    error: String? = null,
    placeholder: String = "",
) {
    var open by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = label) { open = true }
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Text(label, style = UI.typo.c.style(color = UI.colors.gray, fontWeight = FontWeight.Bold))
        Text(
            text = date?.mediumDate() ?: placeholder,
            style = UI.typo.b2.style(color = UI.colors.pureInverse, fontWeight = FontWeight.Bold)
        )
        error?.let { Text(it, style = UI.typo.nC.style(color = com.fernwallet.wallet.ui.theme.Red)) }
    }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onDate(if (maxDate != null && picked.isAfter(maxDate)) maxDate else picked)
                    }
                    open = false
                }) { Text(stringResource(R.string.cc_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.cc_cancel)) }
            }
        ) { DatePicker(state = state) }
    }
}

private const val CurrencyLength = 3
private const val ShortMonthDay = 28
private const val LastFourLength = 4
private val ReminderDayOptions = listOf(0, 1, 2, 3, 5, 7, 10)
