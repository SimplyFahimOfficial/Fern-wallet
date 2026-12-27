package com.fernwallet.importdata.csvimport.flow

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.fernwallet.ui.dialog.FernAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fernwallet.data.backup.ImportFailure
import com.fernwallet.data.backup.ImportResult
import com.fernwallet.design.l0_system.UI
import com.fernwallet.design.l0_system.style
import com.fernwallet.importdata.csv.Spacer8
import com.fernwallet.legacy.utils.format
import com.fernwallet.navigation.CSVScreen
import com.fernwallet.navigation.LocalBackAction
import com.fernwallet.navigation.navigation
import com.fernwallet.ui.R
import com.fernwallet.wallet.ui.theme.GradientFern
import com.fernwallet.wallet.ui.theme.Gray
import com.fernwallet.wallet.ui.theme.Green
import com.fernwallet.wallet.ui.theme.Red
import com.fernwallet.wallet.ui.theme.White
import com.fernwallet.wallet.ui.theme.components.BackButton
import com.fernwallet.wallet.ui.theme.components.FernDividerLine
import com.fernwallet.wallet.ui.theme.components.OnboardingButton
import kotlinx.collections.immutable.persistentListOf

@SuppressLint("ComposeModifierMissing")
@Composable
fun ImportResultUI(
    result: ImportResult,
    launchedFromOnboarding: Boolean,
    showManualCsvHint: Boolean = true,
    onTryAgain: (() -> Unit)? = null,
    onUndoImport: (() -> Unit)? = null,
    onFinish: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
    ) {
        Spacer(Modifier.height(16.dp))

        val back = LocalBackAction.current
        BackButton(
            modifier = Modifier.padding(start = 20.dp)
        ) {
            back()
        }

        Spacer(Modifier.height(24.dp))

        val failure = result.failure
        val importSuccess = failure == null && (
            result.transactionsImported > 0 && result.transactionsImported > result.rowsFound / 2 ||
                result.rowsFound == 0 && result.accountsImported > 0
            )
        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = if (importSuccess) stringResource(R.string.success) else stringResource(R.string.failure),
            style = UI.typo.h2.style(
                fontWeight = FontWeight.Black,
                color = if (importSuccess) UI.colors.pureInverse else Red
            )
        )

        Spacer(Modifier.height(32.dp))

        if (failure != null) {
            Text(
                modifier = Modifier.padding(horizontal = 32.dp),
                text = stringResource(failure.messageRes()),
                style = UI.typo.b1.style(color = UI.colors.pureInverse)
            )
        } else {
            listOf(
                R.string.import_orphans_kept to result.orphanTransfersKept,
                R.string.import_orphans_deleted to result.orphanTransfersRemoved,
            ).filter { (_, count) -> count > 0 }.forEach { (message, count) ->
                Text(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    text = stringResource(message, count),
                    style = UI.typo.b2.style(color = UI.colors.pureInverse),
                )
                Spacer(Modifier.height(16.dp))
            }
            BudgetNotes(result)
            ImportCounts(
                result = result,
                showManualCsvHint = showManualCsvHint,
                launchedFromOnboarding = launchedFromOnboarding,
            )
        }

        if (onUndoImport != null && result.canUndo) {
            UndoImportSection(onUndoImport = onUndoImport)
        }

        Spacer(Modifier.weight(1f))

        Spacer8()

        OnboardingButton(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            text = stringResource(R.string.finish),
            textColor = White,
            backgroundGradient = GradientFern,
            hasNext = true,
            enabled = true
        ) {
            onFinish()
        }

        if (onTryAgain != null) {
            Spacer(Modifier.height(12.dp))

            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                onClick = onTryAgain,
                enabled = true
            ) {
                Text(text = stringResource(R.string.try_again))
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

private fun ImportFailure.messageRes(): Int = when (this) {
    ImportFailure.NOT_A_BACKUP -> R.string.backup_error_not_a_backup
    ImportFailure.CORRUPTED -> R.string.backup_error_corrupted
    ImportFailure.TOO_LARGE -> R.string.backup_error_too_large
    ImportFailure.NEWER_VERSION -> R.string.backup_error_newer_version
    ImportFailure.SAVE_FAILED -> R.string.backup_error_save_failed
    ImportFailure.CANCELLED -> R.string.backup_error_cancelled
    ImportFailure.CHANGED -> R.string.backup_error_changed
    ImportFailure.PASSWORD_REQUIRED -> R.string.backup_error_password_required
    ImportFailure.WRONG_PASSWORD_OR_CORRUPTED -> R.string.backup_error_wrong_password
}

@Composable
private fun UndoImportSection(onUndoImport: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Column {
        Spacer(Modifier.height(24.dp))
        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.undo_import_hint),
            style = UI.typo.nB2.style(color = Gray)
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            onClick = { confirm = true }
        ) {
            Text(text = stringResource(R.string.undo_import))
        }
    }
    if (confirm) {
        FernAlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.undo_import_confirm_title)) },
            text = { Text(stringResource(R.string.undo_import_confirm_text)) },
            confirmButton = {
                // The undo runs at the tap and a second tap is ignored, so it runs once.
                TextButton(onClick = {
                    close {
                        confirm = false
                        onUndoImport()
                    }
                }) { Text(stringResource(R.string.undo_import)) }
            },
            dismissButton = {
                TextButton(onClick = { dismiss() }) { Text(stringResource(R.string.cc_cancel)) }
            }
        )
    }
}

@Composable
private fun ImportCounts(
    result: ImportResult,
    showManualCsvHint: Boolean,
    launchedFromOnboarding: Boolean,
) {
    val nav = navigation()
    Column {
        val successPercent = if (result.rowsFound > 0) {
            (result.transactionsImported / result.rowsFound.toDouble()) * 100
        } else {
            0.0
        }

        SuccessSectionUI(
            result = result,
            successPercent = successPercent,
        )

        // A file without transaction rows has no success or failure rate.
        if (result.rowsFound > 0) {
            FernDividerLine(
                modifier = Modifier.padding(horizontal = 24.dp)
            )

            FailedSectionUI(
                result = result,
                successPercent = successPercent,
            )
        }

        if (showManualCsvHint) {
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                text = stringResource(R.string.csv_import_failed),
                color = UI.colors.pureInverse,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 16.dp),
                onClick = {
                    nav.navigateTo(CSVScreen(launchedFromOnboarding = launchedFromOnboarding))
                }
            ) {
                Text(
                    text = stringResource(id = R.string.manual_csv_import),
                    style = UI.typo.b2.style(
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                )
            }
        }
    }
}

@Composable
private fun SuccessSectionUI(
    result: ImportResult,
    successPercent: Double,
) {
    Column {
        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.imported),
            style = UI.typo.b1.style(
                color = Green,
                fontWeight = FontWeight.Black
            )
        )

        Spacer(Modifier.height(8.dp))

        if (result.rowsFound > 0) {
            Text(
                modifier = Modifier.padding(horizontal = 32.dp),
                text = "${successPercent.format(2)}%",
                style = UI.typo.nH2.style(
                    fontWeight = FontWeight.Normal
                )
            )
        }

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.transactions_imported, result.transactionsImported),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = Gray
            )
        )

        Spacer(Modifier.height(4.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.accounts_imported, result.accountsImported),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = Gray
            )
        )

        Spacer(Modifier.height(4.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.categories_imported, result.categoriesImported),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = Gray
            )
        )

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun FailedSectionUI(
    result: ImportResult,
    successPercent: Double,
) {
    Column {
        Spacer(Modifier.height(32.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(R.string.failed),
            style = UI.typo.b1.style(
                fontWeight = FontWeight.Black,
                color = Red
            )
        )

        Spacer(Modifier.height(8.dp))

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = "${(100 - successPercent).format(2)}%",
            style = UI.typo.nH2.style(
                fontWeight = FontWeight.Normal
            )
        )

        Text(
            modifier = Modifier.padding(horizontal = 32.dp),
            text = stringResource(
                R.string.rows_from_csv_not_recognized,
                result.rowsFound - result.transactionsImported
            ),
            style = UI.typo.nB2.style(
                fontWeight = FontWeight.Bold,
                color = Gray
            )
        )
    }
}

/** The budgets of a restored backup that list categories the data doesn't have, so nothing is silently different. */
@Composable
private fun BudgetNotes(result: ImportResult) {
    val (none, some) = result.budgetsMissingCategories.partition { it.noCategoryLeft }
    val notes = listOf(
        R.string.import_budgets_no_category to none,
        R.string.import_budgets_some_categories to some,
    ).filter { (_, budgets) -> budgets.isNotEmpty() }
    if (notes.isEmpty()) return
    Column {
        // Bounded and scrollable: every name stays reachable, but a long list can't push Finish off a screen that
        // doesn't scroll (a small phone, a large font).
        Column(
            Modifier
                .heightIn(max = BUDGET_NOTES_MAX_HEIGHT)
                .verticalScroll(rememberScrollState())
        ) {
            notes.forEachIndexed { index, (message, budgets) ->
                if (index > 0) Spacer(Modifier.height(16.dp))
                Text(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    text = stringResource(message, budgets.joinToString { it.budgetName }),
                    style = UI.typo.b2.style(color = UI.colors.pureInverse),
                )
            }
        }
        Spacer(Modifier.height(16.dp)) // outside the scrolled part, so clipped text never touches what follows
    }
}

private val BUDGET_NOTES_MAX_HEIGHT = 168.dp

@Preview(device = "id:pixel_3", showBackground = true, showSystemUi = true)
@Composable
private fun Preview() {
    com.fernwallet.legacy.FernWalletPreview {
        ImportResultUI(
            result = ImportResult(
                rowsFound = 356,
                transactionsImported = 320,
                accountsImported = 4,
                categoriesImported = 13,
                failedRows = persistentListOf()
            ),
            launchedFromOnboarding = false,
        ) {
        }
    }
}
