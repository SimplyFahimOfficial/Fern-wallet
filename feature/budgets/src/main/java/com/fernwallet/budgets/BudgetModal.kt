package com.fernwallet.budgets

import com.fernwallet.ui.component.messageRes
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.design.system.motion.FernHaptics
import com.fernwallet.domain.forms.FormField
import com.fernwallet.domain.forms.FormValidators
import com.fernwallet.domain.forms.errorFor
import com.fernwallet.domain.legacy.ui.theme.components.ListItem
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.Budget
import com.fernwallet.legacy.legacy.ui.theme.modal.ModalNameInput
import com.fernwallet.legacy.utils.selectEndTextFieldValue
import com.fernwallet.domain.budget.BudgetPeriod
import com.fernwallet.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.fernwallet.ui.component.FernFieldError
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateBudgetData
import com.fernwallet.wallet.ui.theme.Green
import com.fernwallet.wallet.ui.theme.Purple1Dark
import com.fernwallet.wallet.ui.theme.Red3Light
import com.fernwallet.wallet.ui.theme.modal.DeleteModal
import com.fernwallet.wallet.ui.theme.modal.FernModal
import com.fernwallet.wallet.ui.theme.modal.ModalAddSave
import com.fernwallet.wallet.ui.theme.modal.ModalAmountSection
import com.fernwallet.wallet.ui.theme.modal.ModalDelete
import com.fernwallet.wallet.ui.theme.modal.ModalTitle
import com.fernwallet.wallet.ui.theme.modal.edit.AmountModal
import com.fernwallet.wallet.ui.theme.toComposeColor
import java.util.UUID

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
data class BudgetModalData(
    val budget: Budget?,

    val baseCurrency: String,
    val categories: List<Category>,
    val accounts: List<Account>,

    val id: UUID = UUID.randomUUID(),
    val autoFocusKeyboard: Boolean = true,
)

@Deprecated("Old design system. Use `:temp:old-design` and Material3")
@Composable
fun BoxWithConstraintsScope.BudgetModal(
    modal: BudgetModalData?,

    onCreate: (CreateBudgetData) -> Unit,
    onEdit: (Budget) -> Unit,
    onDelete: (Budget) -> Unit,
    dismiss: () -> Unit
) {
    val initialBudget = modal?.budget
    var nameTextFieldValue by remember(modal) {
        mutableStateOf(selectEndTextFieldValue(initialBudget?.name))
    }
    var amount by remember(modal) {
        mutableDoubleStateOf(initialBudget?.amount ?: 0.0)
    }
    var categoryIds by remember(modal) {
        mutableStateOf(modal?.budget?.parseCategoryIds() ?: emptyList())
    }
    var accountIds by remember(modal) {
        mutableStateOf(modal?.budget?.parseAccountIds() ?: emptyList())
    }

    var period by remember(modal) { mutableStateOf(BudgetPeriod.parse(initialBudget?.period)) }

    var amountModalVisible by remember(modal) { mutableStateOf(false) }
    var deleteModalVisible by remember(modal) { mutableStateOf(false) }

    // Save always answers: when something is missing it says what, and moves to the first such field (INT-03).
    var showErrors by remember(modal) { mutableStateOf(false) }
    val issues = FormValidators.budget(nameTextFieldValue.text, amount)
    val nameFocus = remember(modal) { FocusRequester() }
    val view = LocalView.current
    val nameError = issues.errorFor(FormField.Name)?.takeIf { showErrors }?.let { stringResource(it.messageRes()) }
    val amountError = issues.errorFor(FormField.Amount)?.takeIf { showErrors }?.let { stringResource(it.messageRes()) }

    FernModal(
        id = modal?.id,
        visible = modal != null,
        dismiss = dismiss,
        PrimaryAction = {
            ModalAddSave(item = modal?.budget) {
                if (issues.isNotEmpty()) {
                    showErrors = true
                    FernHaptics.error(view)
                    when (issues.first().field) {
                        FormField.Name -> nameFocus.requestFocus()
                        else -> amountModalVisible = true
                    }
                    return@ModalAddSave
                }
                if (initialBudget != null) {
                    onEdit(
                        initialBudget.copy(
                            name = nameTextFieldValue.text.trim(),
                            amount = amount,
                            categoryIdsSerialized = Budget.serialize(categoryIds),
                            accountIdsSerialized = Budget.serialize(accountIds),
                            period = period.name,
                        )
                    )
                } else {
                    onCreate(
                        CreateBudgetData(
                            name = nameTextFieldValue.text.trim(),
                            amount = amount,
                            categoryIdsSerialized = Budget.serialize(categoryIds),
                            accountIdsSerialized = Budget.serialize(accountIds),
                            period = period.name,
                        )
                    )
                }

                dismiss()
            }
        }
    ) {
        Spacer(Modifier.height(32.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModalTitle(
                text = if (modal?.budget != null) {
                    stringResource(
                        R.string.edit_budget
                    )
                } else {
                    stringResource(R.string.create_budget)
                }
            )

            if (initialBudget != null) {
                Spacer(Modifier.weight(1f))

                ModalDelete {
                    deleteModalVisible = true
                }

                Spacer(Modifier.width(24.dp))
            }
        }

        Spacer(Modifier.height(24.dp))

        ModalNameInput(
            hint = stringResource(R.string.budget_name),
            autoFocusKeyboard = modal?.autoFocusKeyboard ?: true,
            textFieldValue = nameTextFieldValue,
            setTextFieldValue = {
                nameTextFieldValue = it
            },
            focusRequester = nameFocus,
            error = nameError,
        )
        FernFieldError(nameError)

        Spacer(Modifier.height(24.dp))

        PeriodRow(period = period, onPeriod = { period = it })

        Spacer(Modifier.height(24.dp))

        CategoriesRow(
            categories = modal?.categories ?: emptyList(),
            budgetCategoryIds = categoryIds,
            onSetBudgetCategoryIds = {
                categoryIds = it
            }
        )

        Spacer(Modifier.height(24.dp))

        ModalAmountSection(
            label = stringResource(R.string.budget_amount_uppercase),
            currency = modal?.baseCurrency ?: "",
            amount = amount,
            amountPaddingTop = 24.dp,
            amountPaddingBottom = 0.dp,
            error = amountError,
        ) {
            amountModalVisible = true
        }
        FernFieldError(amountError)
    }

    val amountModalId = remember(modal, amount) {
        UUID.randomUUID()
    }
    AmountModal(
        id = amountModalId,
        visible = amountModalVisible,
        currency = modal?.baseCurrency ?: "",
        initialAmount = amount,
        dismiss = { amountModalVisible = false }
    ) {
        amount = it
    }

    DeleteModal(
        visible = deleteModalVisible,
        title = stringResource(R.string.confirm_deletion),
        description = stringResource(
            R.string.confirm_budget_deletion_warning,
            nameTextFieldValue.text
        ),
        dismiss = { deleteModalVisible = false }
    ) {
        if (initialBudget != null) {
            onDelete(initialBudget)
        }
        deleteModalVisible = false
        dismiss()
    }
}

/** How long the budget lasts (NEW-08). A month follows the start day of the month in Settings. */
@Composable
private fun PeriodRow(period: BudgetPeriod, onPeriod: (BudgetPeriod) -> Unit) {
    Column {
        Text(
            modifier = Modifier.padding(start = 32.dp).semantics { heading() },
            text = stringResource(R.string.budget_period),
            style = UI.typo.b1.style(fontWeight = FontWeight.Medium, color = UI.colors.pureInverse)
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BudgetPeriod.entries.forEach { option ->
                FilterChip(
                    modifier = Modifier.heightIn(min = 48.dp),
                    selected = option == period,
                    onClick = { onPeriod(option) },
                    label = { Text(stringResource(periodLabel(option))) },
                )
            }
        }
    }
}

internal fun periodLabel(period: BudgetPeriod): Int = when (period) {
    BudgetPeriod.MONTH -> R.string.budget_period_month
    BudgetPeriod.WEEK -> R.string.budget_period_week
    BudgetPeriod.YEAR -> R.string.budget_period_year
}

@Composable
private fun CategoriesRow(
    categories: List<Category>,
    budgetCategoryIds: List<UUID>,

    onSetBudgetCategoryIds: (List<UUID>) -> Unit,
) {
    Text(
        modifier = Modifier.padding(start = 32.dp),
        text = determineBudgetType(budgetCategoryIds.size),
        style = UI.typo.b1.style(
            fontWeight = FontWeight.Medium,
            color = UI.colors.pureInverse
        )
    )

    Spacer(Modifier.height(16.dp))

    LazyRow(
        modifier = Modifier.testTag("budget_categories_row")
    ) {
        item {
            Spacer(Modifier.width(24.dp))
        }

        items(items = categories) { category ->
            ListItem(
                icon = category.icon?.id,
                defaultIcon = R.drawable.ic_custom_category_s,
                text = category.name.value,
                selectedColor = category.color.value.toComposeColor().takeIf {
                    budgetCategoryIds.contains(category.id.value)
                }
            ) { selected ->
                if (selected) {
                    // remove category
                    onSetBudgetCategoryIds(budgetCategoryIds.filter { it != category.id.value })
                } else {
                    // add category
                    onSetBudgetCategoryIds(budgetCategoryIds.plus(category.id.value))
                }
            }
        }

        item {
            Spacer(Modifier.width(24.dp))
        }
    }
}

@Preview
@Composable
private fun Preview_create() {
    FernWalletPreview {
        val cat1 = Category(
            name = NotBlankTrimmedString.unsafe("Science"),
            color = ColorInt(Purple1Dark.toArgb()),
            icon = IconAsset.unsafe("atom"),
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )

        BudgetModal(
            modal = BudgetModalData(
                budget = null,
                baseCurrency = "BGN",
                categories = listOf(
                    cat1,
                    Category(
                        name = NotBlankTrimmedString.unsafe("Pet"),
                        color = ColorInt(Red3Light.toArgb()),
                        icon = IconAsset.unsafe("pet"),
                        id = CategoryId(UUID.randomUUID()),
                        orderNum = 0.0,
                    ),
                    Category(
                        name = NotBlankTrimmedString.unsafe("Home"),
                        color = ColorInt(Green.toArgb()),
                        icon = null,
                        id = CategoryId(UUID.randomUUID()),
                        orderNum = 0.0,
                    ),
                ),
                accounts = emptyList()
            ),
            onCreate = {},
            onEdit = {},
            onDelete = {}
        ) {
        }
    }
}

@Preview
@Composable
private fun Preview_edit() {
    FernWalletPreview {
        val cat1 = Category(
            name = NotBlankTrimmedString.unsafe("Science"),
            color = ColorInt(Purple1Dark.toArgb()),
            icon = IconAsset.unsafe("atom"),
            id = CategoryId(UUID.randomUUID()),
            orderNum = 0.0,
        )

        BudgetModal(
            modal = BudgetModalData(
                budget = Budget(
                    name = "Shopping",
                    amount = 1250.0,
                    accountIdsSerialized = null,
                    categoryIdsSerialized = null,
                    orderId = 0.0
                ),
                baseCurrency = "BGN",
                categories = listOf(
                    cat1,
                    Category(
                        name = NotBlankTrimmedString.unsafe("Pet"),
                        color = ColorInt(Red3Light.toArgb()),
                        icon = IconAsset.unsafe("pet"),
                        id = CategoryId(UUID.randomUUID()),
                        orderNum = 0.0,
                    ),
                    Category(
                        name = NotBlankTrimmedString.unsafe("Home"),
                        color = ColorInt(Green.toArgb()),
                        icon = null,
                        id = CategoryId(UUID.randomUUID()),
                        orderNum = 0.0,
                    ),
                ),
                accounts = emptyList()
            ),
            onCreate = {},
            onEdit = {},
            onDelete = {}
        ) {
        }
    }
}
