package com.fernwallet.wallet.ui.theme.modal.edit

import androidx.compose.foundation.layout.size
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.legacy.ui.component.account.AccountBackgroundSheet
import com.fernwallet.legacy.ui.component.account.IconBackgroundSheet
import android.widget.Toast
import com.fernwallet.legacy.ui.component.account.rememberImagePicker
import androidx.compose.runtime.rememberCoroutineScope
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.legacy.ui.component.account.LocalAccountMediaStore
import com.fernwallet.ui.logo.AccountLogo
import com.fernwallet.ui.logo.hasAccountLogo
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.ui.component.account.AccountBackgroundSheet
import com.fernwallet.legacy.ui.component.account.LocalAccountMediaStore
import com.fernwallet.legacy.ui.component.account.accountBackground
import com.fernwallet.legacy.ui.component.account.accountPaint
import com.fernwallet.legacy.ui.component.account.rememberImagePicker
import com.fernwallet.legacy.utils.isNotNullOrBlank
import com.fernwallet.legacy.utils.onScreenStart
import com.fernwallet.legacy.utils.selectEndTextFieldValue
import com.fernwallet.legacy.utils.toLowerCaseLocal
import com.fernwallet.legacy.utils.toUpperCaseLocal
import com.fernwallet.ui.R
import com.fernwallet.ui.logo.ImportLogoFromUrlSheet
import com.fernwallet.ui.logo.ImportTarget
import com.fernwallet.ui.logo.Logos
import com.fernwallet.wallet.domain.data.FernCurrency
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.dynamicContrast
import com.fernwallet.wallet.ui.theme.Fern
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.components.FernCheckboxWithText
import com.fernwallet.wallet.ui.theme.modal.AppearanceBox
import com.fernwallet.wallet.ui.theme.modal.AppearanceBoxRow
import com.fernwallet.wallet.ui.theme.modal.CardBoxPreview
import com.fernwallet.wallet.ui.theme.modal.ColorBoxPreview
import com.fernwallet.wallet.ui.theme.modal.IconBoxPreview
import com.fernwallet.wallet.ui.theme.modal.IconLogoPickerModal
import com.fernwallet.wallet.ui.theme.modal.LogoOptions
import com.fernwallet.wallet.ui.theme.modal.PickerSelection
import com.fernwallet.wallet.ui.theme.modal.pickerSelectionOf
import com.fernwallet.wallet.ui.theme.modal.with
import com.fernwallet.wallet.ui.theme.modal.CurrencyModal
import com.fernwallet.wallet.ui.theme.modal.FernModal
import com.fernwallet.wallet.ui.theme.modal.ModalAddSave
import com.fernwallet.wallet.ui.theme.modal.ModalAmountSection
import com.fernwallet.wallet.ui.theme.modal.ModalTitle
import kotlinx.coroutines.launch
import java.util.UUID

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
data class AccountModalData(
    val account: Account?,
    val baseCurrency: String,
    val balance: Double,
    val adjustBalanceMode: Boolean = false,
    val forceNonZeroBalance: Boolean = false,
    val autoFocusKeyboard: Boolean = true,
    val id: UUID = UUID.randomUUID()
)

@Deprecated("Old design system. Use `:shared:ui:core` and Material3")
@Suppress("CyclomaticComplexMethod", "LongMethod") // one form; the branches are its fields
@Composable
fun BoxWithConstraintsScope.AccountModal(
    modal: AccountModalData?,
    onCreateAccount: (CreateAccountData) -> Unit,
    onEditAccount: (Account, balance: Double) -> Unit,
    dismiss: () -> Unit,
) {
    val account = modal?.account
    var nameTextFieldValue by remember(modal) {
        mutableStateOf(selectEndTextFieldValue(account?.name))
    }
    var color by remember(modal) {
        mutableStateOf(account?.color?.let { Color(it) } ?: Fern)
    }
    var amount by remember(modal) {
        mutableStateOf(modal?.balance ?: 0.0)
    }
    var currencyCode by remember(modal) {
        mutableStateOf(account?.currency ?: modal?.baseCurrency ?: "")
    }
    var icon by remember(modal) {
        mutableStateOf(account?.icon)
    }
    var includeInBalance by remember(modal) {
        mutableStateOf(account?.includeInBalance ?: true)
    }
    var appearance by remember(modal) {
        mutableStateOf(account?.appearance ?: AccountAppearance.Default)
    }
    // Images imported while this modal is open; the ones not kept are deleted when it closes.
    val importedFiles = remember(modal) { mutableListOf<String>() }
    // The image imported in the picker, kept only if the user saves the picker with it chosen.
    var pendingImage by remember(modal) { mutableStateOf(appearance.customLogoPath) }
    var backgroundSheetVisible by remember(modal) { mutableStateOf(false) }
    var iconBackgroundSheetVisible by remember(modal) { mutableStateOf(false) }
    var urlImportTarget by remember(modal) { mutableStateOf<ImportTarget?>(null) }

    var amountModalVisible by remember { mutableStateOf(false) }
    var currencyModalVisible by remember { mutableStateOf(false) }
    var chooseIconModalVisible by remember(modal) {
        mutableStateOf(false)
    }

    val forceNonZeroBalance = modal?.forceNonZeroBalance ?: false

    val mediaStore = LocalAccountMediaStore.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Unsaved imports are deleted, saved ones replaced later are deleted by the repository.
    val close = { saved: AccountAppearance? ->
        val unused = importedFiles.filterNot { saved?.files?.contains(it) == true }
        importedFiles.clear()
        if (unused.isNotEmpty() && mediaStore != null) scope.launch { mediaStore.delete(unused) }
        dismiss()
    }
    val pickLogo = rememberImagePicker { uri ->
        if (mediaStore != null) {
            scope.launch {
                val path = mediaStore.importLogo(uri)
                if (path == null) {
                    Toast.makeText(context, R.string.logo_upload_failed, Toast.LENGTH_SHORT).show()
                } else {
                    importedFiles += path
                    pendingImage = path
                }
            }
        }
    }

    val pickBackground = rememberImagePicker { uri ->
        if (mediaStore != null) {
            scope.launch {
                val path = mediaStore.importBackground(uri)
                if (path == null) {
                    Toast.makeText(context, R.string.logo_upload_failed, Toast.LENGTH_SHORT).show()
                } else {
                    importedFiles += path
                    appearance = appearance.copy(
                        backgroundStyle = AccountBackgroundStyle.Image,
                        backgroundImagePath = path,
                    )
                }
            }
        }
    }

    FernModal(
        id = modal?.id,
        visible = modal != null,
        dismiss = { close(null) },
        shiftIfKeyboardShown = false,
        PrimaryAction = {
            ModalAddSave(
                item = modal?.account,
                enabled = nameTextFieldValue.text.isNotNullOrBlank() && (!forceNonZeroBalance || amount > 0)
            ) {
                save(
                    account = account,
                    nameTextFieldValue = nameTextFieldValue,
                    currency = currencyCode,
                    color = color,
                    icon = icon,
                    amount = amount,
                    includeInBalance = includeInBalance,
                    appearance = appearance,

                    onCreateAccount = onCreateAccount,
                    onEditAccount = onEditAccount,
                    dismiss = { close(appearance) }
                )
            }
        }
    ) {
        onScreenStart {
            if (modal?.adjustBalanceMode == true) {
                amountModalVisible = true
            }
        }

        Spacer(Modifier.height(32.dp))

        ModalTitle(
            text = if (modal?.account != null) {
                stringResource(
                    R.string.edit_account
                )
            } else {
                stringResource(R.string.new_account)
            },
        )

        Spacer(Modifier.height(24.dp))

        IconNameRow(
            hint = stringResource(R.string.account_name),
            defaultIcon = R.drawable.ic_custom_account_m,
            color = color,
            icon = icon,

            autoFocusKeyboard = modal?.autoFocusKeyboard ?: true,

            nameTextFieldValue = nameTextFieldValue,
            setNameTextFieldValue = { nameTextFieldValue = it },
            showChooseIconModal = {
                chooseIconModalVisible = true
            },
            mark = if (hasAccountLogo(appearance.logoKey, appearance.customLogoPath)) {
                {
                    AccountLogo(
                        logoKey = appearance.logoKey,
                        customLogoPath = appearance.customLogoPath,
                        name = nameTextFieldValue.text,
                        color = color,
                        size = 48.dp,
                        contentDescription = stringResource(R.string.account_logo_description, nameTextFieldValue.text),
                    )
                }
            } else {
                null
            },
        )

        Spacer(Modifier.height(16.dp))

        AppearanceBoxRow {
            AppearanceBox(
                label = stringResource(R.string.card_icon),
                testTag = "account_modal_icon",
                onClick = { chooseIconModalVisible = true },
            ) {
                IconBoxPreview(
                    appearance = appearance,
                    name = nameTextFieldValue.text,
                    color = color,
                    iconName = icon,
                    tint = color.dynamicContrast(),
                    defaultIcon = R.drawable.ic_custom_account_s,
                )
            }
            AppearanceBox(
                label = stringResource(R.string.icon_background),
                testTag = "account_modal_icon_background",
                onClick = { iconBackgroundSheetVisible = true },
            ) { ColorBoxPreview(color) }
            AppearanceBox(
                label = stringResource(R.string.card_background),
                testTag = "account_modal_background",
                onClick = { backgroundSheetVisible = true },
            ) { CardBoxPreview(appearance, color) }
        }

        Spacer(modifier = Modifier.height(24.dp))

        ModalAmountSection(
            Header = {
                Spacer(Modifier.height(16.dp))

                AccountCurrency(
                    currencyCode = currencyCode
                ) {
                    currencyModalVisible = true
                }

                Spacer(modifier = Modifier.height(16.dp))

                FernCheckboxWithText(
                    modifier = Modifier
                        .padding(start = 16.dp)
                        .align(Alignment.Start),
                    text = stringResource(R.string.include_account),
                    checked = includeInBalance
                ) {
                    includeInBalance = it
                }
            },
            label = stringResource(R.string.enter_account_balance).uppercase(),
            currency = currencyCode,
            amount = amount,
            amountPaddingTop = 40.dp,
            amountPaddingBottom = 40.dp,
        ) {
            amountModalVisible = true
        }
    }

    val amountModalId = remember(modal, amount) {
        UUID.randomUUID()
    }
    AmountModal(
        id = amountModalId,
        visible = amountModalVisible,
        currency = currencyCode,
        initialAmount = amount,
        showPlusMinus = true,
        dismiss = { amountModalVisible = false }
    ) { newAmount ->
        amount = newAmount

        if (modal?.adjustBalanceMode == true) {
            save(
                account = account,
                nameTextFieldValue = nameTextFieldValue,
                currency = currencyCode,
                color = color,
                icon = icon,
                amount = newAmount,
                includeInBalance = includeInBalance,
                appearance = appearance,

                onCreateAccount = onCreateAccount,
                onEditAccount = onEditAccount,
                dismiss = { close(appearance) }
            )
        }
    }

    if (backgroundSheetVisible) {
        AccountBackgroundSheet(
            appearance = appearance,
            accountName = nameTextFieldValue.text,
            accountColor = color,
            surface = UI.colors.medium,
            onChange = { appearance = it },
            onPickImage = pickBackground,
            onImportUrl = if (mediaStore != null) {
                {
                    backgroundSheetVisible = false // one sheet at a time; it comes back when the import ends
                    urlImportTarget = ImportTarget.Background
                }
            } else {
                null
            },
            onDismiss = { backgroundSheetVisible = false },
        )
    }

    if (iconBackgroundSheetVisible) {
        IconBackgroundSheet(
            color = color,
            onColorSelected = { picked ->
                // The card follows the account colour until it has a background of its own; keep it as it is.
                if (appearance.backgroundStyle == AccountBackgroundStyle.Solid && appearance.backgroundDesign == null) {
                    appearance = appearance.copy(
                        backgroundStyle = AccountBackgroundStyle.Gradient,
                        backgroundColors = listOf(color.toArgb(), color.toArgb()),
                    )
                }
                color = picked
            },
            onDismiss = { iconBackgroundSheetVisible = false },
        )
    }

    // One-time import of a logo or background from a website; started from the picker or the background sheet.
    urlImportTarget?.let { target ->
        ImportLogoFromUrlSheet(
            target = target,
            accountName = nameTextFieldValue.text,
            accountColor = color,
            onConfirm = { bytes ->
                urlImportTarget = null
                scope.launch {
                    val path = if (target == ImportTarget.Logo) {
                        mediaStore?.importLogo(bytes)
                    } else {
                        mediaStore?.importBackground(bytes)
                    }
                    if (path == null) {
                        Toast.makeText(context, R.string.logo_url_save_failed, Toast.LENGTH_SHORT).show()
                    } else if (target == ImportTarget.Logo) {
                        importedFiles += path
                        pendingImage = path // offered in the picker like a picked image, kept when it is chosen
                    } else {
                        importedFiles += path
                        appearance = appearance.copy(
                            backgroundStyle = AccountBackgroundStyle.Image,
                            backgroundImagePath = path,
                        )
                    }
                }
                if (target == ImportTarget.Background) backgroundSheetVisible = true
            },
            onDismiss = {
                urlImportTarget = null
                if (target == ImportTarget.Background) backgroundSheetVisible = true
            },
        )
    }

    CurrencyModal(
        title = stringResource(R.string.choose_currency),
        initialCurrency = FernCurrency.fromCode(currencyCode),
        visible = currencyModalVisible,
        dismiss = { currencyModalVisible = false }
    ) {
        currencyCode = it

//        if (FernCurrency.fromCode(it)?.isCrypto == true) {
//            if (getCustomIconId(context = context, iconName = it, size = "m") != null) {
//                icon = it
//            }
//        }
    }

    // One picker for the account's icon, logo, initials and image; choosing one replaces the others.
    val pickerId = remember(modal) { UUID.randomUUID() }
    IconLogoPickerModal(
        visible = chooseIconModalVisible,
        initial = pickerSelectionOf(icon ?: "account", appearance),
        color = color,
        logos = LogoOptions(
            accountName = nameTextFieldValue.text,
            customImagePath = pendingImage,
            fallback = pickerSelectionOf(icon ?: "account", appearance.copy(customLogoPath = null)),
            onPickImage = pickLogo,
            onRemoveImage = { pendingImage = null },
            onImportUrl = if (mediaStore != null) ({ urlImportTarget = ImportTarget.Logo }) else null,
        ),
        dismiss = {
            chooseIconModalVisible = false
            pendingImage = appearance.customLogoPath
        },
        id = pickerId,
    ) { chosen ->
        if (chosen is PickerSelection.Icon) icon = chosen.id
        if (chosen != null) appearance = appearance.with(chosen)
    }
}

private fun save(
    account: Account?,
    nameTextFieldValue: TextFieldValue,
    currency: String,
    color: Color,
    icon: String?,
    amount: Double,
    includeInBalance: Boolean,
    appearance: AccountAppearance,

    onCreateAccount: (CreateAccountData) -> Unit,
    onEditAccount: (Account, balance: Double) -> Unit,
    dismiss: () -> Unit
) {
    if (account != null) {
        onEditAccount(
            account.copy(
                name = nameTextFieldValue.text.trim(),
                currency = currency,
                includeInBalance = includeInBalance,
                icon = icon,
                color = color.toArgb(),
                appearance = appearance,
            ),
            amount
        )
    } else {
        onCreateAccount(
            CreateAccountData(
                name = nameTextFieldValue.text.trim(),
                currency = currency,
                color = color,
                icon = icon,
                balance = amount,
                includeBalance = includeInBalance,
                appearance = appearance,
            )
        )
    }

    dismiss()
}

@Composable
private fun AccountCurrency(
    currencyCode: String,

    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .background(UI.colors.medium, UI.shapes.r4)
            .clip(UI.shapes.r4)
            .clickable {
                onClick()
            }
            .padding(vertical = 24.dp)
            .testTag("account_modal_currency"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(32.dp))

        Text(
            text = currencyCode.toUpperCaseLocal(),
            style = UI.typo.b1.style(
                fontWeight = FontWeight.ExtraBold
            )
        )

        Spacer(Modifier.weight(1f))

        val currencyName = FernCurrency.fromCode(currencyCode)?.name ?: ""
        Text(
            text = "-$currencyName".toLowerCaseLocal(),
            style = UI.typo.b2.style(
                fontWeight = FontWeight.SemiBold,
                color = Gray
            )
        )

        Spacer(Modifier.width(24.dp))
    }
}

@Preview
@Composable
private fun Preview() {
    FernWalletPreview {
        AccountModal(
            modal = AccountModalData(
                account = null,
                baseCurrency = "BGN",
                balance = 0.0
            ),
            onCreateAccount = { },
            onEditAccount = { _, _ -> }
        ) {
        }
    }
}
