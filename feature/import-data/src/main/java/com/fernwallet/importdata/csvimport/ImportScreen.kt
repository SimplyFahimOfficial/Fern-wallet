package com.fernwallet.importdata.csvimport

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fernwallet.importdata.csvimport.flow.ImportFrom
import com.fernwallet.importdata.csvimport.flow.ImportProcessing
import com.fernwallet.importdata.csvimport.flow.ImportResultUI
import com.fernwallet.importdata.csvimport.flow.instructions.ImportInstructions
import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import com.fernwallet.navigation.ImportScreen
import com.fernwallet.navigation.StepBackHandler
import com.fernwallet.onboarding.viewmodel.OnboardingViewModel
import com.fernwallet.data.backup.ImportResult
import com.fernwallet.ui.R
import com.fernwallet.ui.backup.RestorePasswordDialog
import com.fernwallet.ui.transfers.OrphanTransfersDialog

@OptIn(ExperimentalStdlibApi::class)
@ExperimentalFoundationApi
@Composable
fun BoxWithConstraintsScope.ImportCSVScreen(screen: ImportScreen) {
    val viewModel: ImportViewModel = viewModel()

    val importStep by viewModel.importStep.observeAsState(ImportStep.IMPORT_FROM)
    val importType by viewModel.importType.observeAsState()
    val importProgressPercent by viewModel.importProgressPercent.observeAsState(0)
    val importResult by viewModel.importResult.observeAsState()
    val restoredBackup by viewModel.restoredBackup.observeAsState(false)
    val orphanQuestion by viewModel.orphanQuestion.observeAsState()
    val passwordPrompt by viewModel.passwordPrompt.observeAsState()

    val onboardingViewModel: OnboardingViewModel = viewModel()

    // The instruction and result steps go back to the first one; loading ignores back; the first leaves.
    StepBackHandler(enabled = importStep != ImportStep.IMPORT_FROM) { viewModel.onBackStep() }
    val context = LocalContext.current

    UI(
        screen = screen,
        importStep = importStep,
        importType = importType,
        importProgressPercent = importProgressPercent,
        importResult = importResult,
        restoredBackup = restoredBackup,

        onChooseImportType = viewModel::setImportType,
        onUploadCSVFile = { viewModel.uploadFile(context) },
        onSkip = {
            viewModel.skip(
                screen = screen,
                onboardingViewModel = onboardingViewModel
            )
        },
        onFinish = {
            viewModel.finish(
                screen = screen,
                onboardingViewModel = onboardingViewModel
            )
        },
        onUndoImport = {
            viewModel.undoImport(
                screen = screen,
                onboardingViewModel = onboardingViewModel
            )
        },
    )

    passwordPrompt?.let { prompt ->
        RestorePasswordDialog(
            wrong = prompt.wrong,
            onSubmit = { viewModel.submitPassword(context, it) },
            onCancel = viewModel::cancelPassword,
        )
    }

    orphanQuestion?.summary?.let { summary ->
        OrphanTransfersDialog(
            title = stringResource(R.string.import_orphans_title),
            message = stringResource(
                R.string.import_orphans_message,
                summary.settled + summary.planned + summary.stranded
            ),
            summary = summary,
            confirmText = stringResource(R.string.orphan_transfers_continue),
            dismissText = stringResource(R.string.cc_cancel),
            onConfirm = viewModel::answerOrphanTransfers,
            onDismiss = { viewModel.answerOrphanTransfers(null) },
        )
    }
}

@ExperimentalFoundationApi
@Composable
private fun BoxWithConstraintsScope.UI(
    screen: ImportScreen,

    importStep: ImportStep,
    importType: ImportType?,
    importProgressPercent: Int,
    importResult: ImportResult?,
    restoredBackup: Boolean = false,

    onChooseImportType: (ImportType) -> Unit = {},
    onUploadCSVFile: () -> Unit = {},
    onSkip: () -> Unit = {},
    onFinish: () -> Unit = {},
    onUndoImport: () -> Unit = {},
) {
    when (importStep) {
        ImportStep.IMPORT_FROM -> {
            ImportFrom(
                hasSkip = screen.launchedFromOnboarding,
                launchedFromOnboarding = screen.launchedFromOnboarding,
                onSkip = onSkip,
                onImportFrom = onChooseImportType
            )
        }

        ImportStep.INSTRUCTIONS -> {
            ImportInstructions(
                hasSkip = screen.launchedFromOnboarding,
                importType = importType!!,
                onSkip = onSkip,
                onUploadClick = onUploadCSVFile
            )
        }

        ImportStep.LOADING -> {
            ImportProcessing(
                progressPercent = importProgressPercent
            )
        }

        ImportStep.RESULT -> {
            ImportResultUI(
                result = importResult!!,
                launchedFromOnboarding = screen.launchedFromOnboarding,
                showManualCsvHint = !restoredBackup,
                onUndoImport = onUndoImport,
            ) {
                onFinish()
            }
        }
    }
}

@ExperimentalFoundationApi
@Preview
@Composable
private fun Preview() {
    com.fernwallet.legacy.FernWalletPreview {
        UI(
            screen = ImportScreen(launchedFromOnboarding = true),
            importStep = ImportStep.IMPORT_FROM,
            importType = null,
            importProgressPercent = 0,
            importResult = null
        )
    }
}
