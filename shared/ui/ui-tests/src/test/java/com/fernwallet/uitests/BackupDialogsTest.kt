package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.backup.BackupCrypto
import com.fernwallet.data.backup.BackupSummary
import com.fernwallet.data.backup.auto.AutoBackupConfig
import com.fernwallet.data.backup.auto.AutoBackupFailure
import com.fernwallet.data.backup.auto.AutoBackupState
import com.fernwallet.data.backup.auto.AutoBackupStatus
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.settings.backup.AutoBackupActions
import com.fernwallet.settings.backup.AutoBackupUi
import com.fernwallet.settings.backup.BackupExportDialog
import com.fernwallet.settings.backup.BackupRequest
import com.fernwallet.settings.backup.BackupSavedDialog
import com.fernwallet.ui.R
import com.fernwallet.ui.backup.RestorePasswordDialog
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PR-11: the password prompts and the automatic backup screen as rendered composables. Paparazzi can't draw dialog
 * windows, so these assert behaviour: nothing continues without a valid password, a stored password needs
 * consent, going back to plain files needs confirmation, and each failure says what happened and what to do.
 */
@RunWith(AndroidJUnit4::class)
class BackupDialogsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    // region manual backup

    private fun exportDialog(onChoose: (BackupRequest) -> Unit = {}, onDismiss: () -> Unit = {}) = rule.setContent {
        FernWalletPreview(Theme.LIGHT) { BackupExportDialog(onDismiss = onDismiss, onChoose = onChoose) }
    }

    @Test
    fun aPlainBackupCanBeChosenAtOnce() {
        var request: BackupRequest? = null
        exportDialog(onChoose = { request = it })

        rule.onNodeWithText(text(R.string.backup_export_action)).assertIsEnabled().performClick()

        request!!.password shouldBe null
        request!!.previousFormat shouldBe false
    }

    @Test
    fun withAPasswordNothingContinuesUntilBothFieldsMatchAndAreLongEnough() {
        var request: BackupRequest? = null
        exportDialog(onChoose = { request = it })
        rule.onNodeWithTag("backup_protect_switch").performClick()
        val choose = rule.onNodeWithText(text(R.string.backup_export_action))
        choose.assertIsNotEnabled()

        rule.onNodeWithTag("backup_password").performTextInput("short")
        rule.onNodeWithText(text(R.string.backup_password_too_short, BackupCrypto.MIN_PASSWORD_LENGTH)).assertExists()
        choose.assertIsNotEnabled()

        rule.onNodeWithTag("backup_password").performTextInput("-and-longer")
        rule.onNodeWithTag("backup_password_repeat").performTextInput("something else")
        rule.onNodeWithText(text(R.string.backup_password_mismatch)).assertExists()
        choose.assertIsNotEnabled()
    }

    @Test
    fun matchingPasswordsGiveTheRequestTheirCharacters() {
        var request: BackupRequest? = null
        exportDialog(onChoose = { request = it })
        rule.onNodeWithTag("backup_protect_switch").performClick()

        rule.onNodeWithTag("backup_password").performTextInput("correct horse")
        rule.onNodeWithTag("backup_password_repeat").performTextInput("correct horse")
        rule.onNodeWithText(text(R.string.backup_export_action)).assertIsEnabled().performClick()

        String(request!!.password!!) shouldBe "correct horse"
    }

    @Test
    fun theNoRecoveryWarningIsShownBeforeAPasswordIsSet() {
        exportDialog()
        rule.onNodeWithTag("backup_protect_switch").performClick()

        rule.onNodeWithText(text(R.string.backup_password_no_recovery)).assertExists()
    }

    @Test
    fun theSavedBackupDialogSaysWhatIsInItAndWhetherItIsProtected() {
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                BackupSavedDialog(
                    summary = BackupSummary(
                        formatVersion = 4,
                        accounts = 3,
                        transactions = 120,
                        mediaFiles = 2,
                        encrypted = true
                    ),
                    previousFormat = false,
                    onShare = {},
                    onDismiss = {},
                )
            }
        }

        rule.onNodeWithText(text(R.string.backup_export_done_counts, 3, 120, 2)).assertExists()
        rule.onNodeWithText(text(R.string.backup_export_done_encrypted)).assertExists()
        rule.onNodeWithText(text(R.string.backup_export_done_plain)).assertDoesNotExist()
    }

    // endregion

    // region restore

    @Test
    fun theRestorePromptNeedsAPasswordAndHandsItOverOnce() {
        var given: CharArray? = null
        rule.setContent {
            FernWalletPreview(
                Theme.LIGHT
            ) { RestorePasswordDialog(wrong = false, onSubmit = { given = it }, onCancel = {}) }
        }
        val restore = rule.onNodeWithText(text(R.string.backup_import_password_action))
        restore.assertIsNotEnabled()

        rule.onNodeWithTag("restore_password").performTextInput("my password")
        restore.assertIsEnabled().performClick()

        String(given!!) shouldBe "my password"
    }

    @Test
    fun aWrongPasswordIsExplainedWithoutBlamingOnlyThePassword() {
        rule.setContent {
            FernWalletPreview(
                Theme.LIGHT
            ) { RestorePasswordDialog(wrong = true, onSubmit = {}, onCancel = {}) }
        }

        rule.onNodeWithText(text(R.string.backup_import_password_wrong)).assertExists()
        rule.onNodeWithText(text(R.string.backup_import_password_message)).assertDoesNotExist()
    }

    @Test
    fun cancellingTheRestorePromptSubmitsNothing() {
        var given: CharArray? = null
        var cancelled = 0
        rule.setContent {
            FernWalletPreview(
                Theme.LIGHT
            ) { RestorePasswordDialog(wrong = false, onSubmit = { given = it }, onCancel = { cancelled++ }) }
        }

        rule.onNodeWithText(text(R.string.auto_backup_cancel)).performClick()

        given shouldBe null
        cancelled shouldBe 1
    }

    // endregion

    // region automatic backups

    private class Calls {
        var enabled: Boolean? = null
        var password: String? = null
        var plain = 0
        var runNow = 0
        var chooseFolder = 0
    }

    private fun state(
        config: AutoBackupConfig = AutoBackupConfig(
            enabled = true,
            folderUri = "content://tree/b",
            folderName = "Backups"
        ),
        status: AutoBackupStatus = AutoBackupStatus(
            lastSuccessAt = NOW - 3_600_000,
            lastFileName = "FernWalletAuto_x.zip",
            lastFileBytes = 2048
        ),
        folderAccessible: Boolean = true,
        passwordReadable: Boolean = true,
    ) = AutoBackupState(config, status, folderAccessible, passwordReadable, nowMillis = NOW)

    private fun screen(state: AutoBackupState?, calls: Calls = Calls(), running: Boolean = false) = rule.setContent {
        FernWalletPreview(Theme.LIGHT) {
            AutoBackupUi(
                state = state,
                running = running,
                onBack = {},
                actions = AutoBackupActions(
                    onChooseFolder = { calls.chooseFolder++ },
                    onEnabled = { calls.enabled = it },
                    onInterval = {},
                    onKeep = {},
                    onEnableEncryption = { calls.password = String(it) },
                    onDisableEncryption = { calls.plain++ },
                    onRunNow = { calls.runNow++ },
                ),
            )
        }
    }

    @Test
    fun aHealthyScheduleShowsWhenTheLastBackupWasAndOffersBackUpNow() {
        val calls = Calls()
        screen(state(), calls)

        rule.onNodeWithTag("auto_backup_status").assertExists()
        rule.onNodeWithText(text(R.string.auto_backup_failure_title)).assertDoesNotExist()
        rule.onNodeWithTag("auto_backup_run_now").assertIsEnabled().performScrollTo().performClick()
        calls.runNow shouldBe 1
    }

    @Test
    fun whileARunIsGoingBackUpNowIsDisabled() {
        screen(state(), running = true)

        rule.onNodeWithTag("auto_backup_run_now").assertIsNotEnabled()
    }

    @Test
    fun everyFailureSaysWhatHappenedAndWhatToDo() {
        var shown by mutableStateOf(AutoBackupFailure.entries.first())
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                AutoBackupUi(
                    state = state(status = AutoBackupStatus(lastFailure = shown, lastSuccessAt = NOW - 1000)),
                    running = false,
                    onBack = {},
                    actions = AutoBackupActions({}, {}, {}, {}, {}, {}, {}),
                )
            }
        }

        AutoBackupFailure.entries.forEach { failure ->
            shown = failure
            rule.waitForIdle()
            rule.onNodeWithText(text(R.string.auto_backup_failure_title)).assertExists()
            rule.onNodeWithText(text(failureMessageIds.getValue(failure))).assertExists()
        }
    }

    @Test
    fun aRevokedFolderOffersToChooseItAgain() {
        val calls = Calls()
        screen(state(folderAccessible = false), calls)

        rule.onNodeWithText(text(R.string.auto_backup_folder_lost)).assertExists()
        rule.onNodeWithText(text(R.string.auto_backup_choose_folder)).performScrollTo().performClick()
        calls.chooseFolder shouldBe 1
    }

    @Test
    fun anUnreadablePasswordSaysNothingPlainWillBeSavedInstead() {
        screen(
            state(
                config = AutoBackupConfig(enabled = true, folderUri = "u", encrypted = true),
                passwordReadable = false
            )
        )

        rule.onNodeWithText(text(R.string.auto_backup_failure_credentials)).assertExists()
        rule.onNodeWithText(text(R.string.auto_backup_set_password_again)).assertExists()
    }

    @Test
    fun anOldLastBackupIsCalledOut() {
        screen(state(status = AutoBackupStatus(lastSuccessAt = NOW - 10L * 24 * 3_600_000)))

        rule.onNodeWithText(text(R.string.auto_backup_status_stale)).assertExists()
    }

    @Test
    fun turningPasswordProtectionOnAsksForConsentAndAPassword() {
        val calls = Calls()
        screen(state(), calls)

        rule.onNodeWithTag("auto_backup_encryption_switch").performScrollTo().performClick()

        rule.onNodeWithText(text(R.string.auto_backup_consent_title)).assertExists()
        rule.onNodeWithText(text(R.string.auto_backup_consent_confirm)).assertIsNotEnabled()
        rule.onNodeWithTag("backup_password").performTextInput("a long enough password")
        rule.onNodeWithTag("backup_password_repeat").performTextInput("a long enough password")
        rule.onNodeWithText(text(R.string.auto_backup_consent_confirm)).assertIsEnabled().performClick()

        calls.password shouldBe "a long enough password"
    }

    @Test
    fun decliningTheConsentChangesNothing() {
        val calls = Calls()
        screen(state(), calls)
        rule.onNodeWithTag("auto_backup_encryption_switch").performScrollTo().performClick()

        rule.onNodeWithText(text(R.string.auto_backup_cancel)).performClick()

        calls.password shouldBe null
        rule.onNodeWithText(text(R.string.auto_backup_consent_title)).assertDoesNotExist()
    }

    @Test
    fun goingBackToPlainFilesNeedsAConfirmation() {
        val calls = Calls()
        screen(state(config = AutoBackupConfig(enabled = true, folderUri = "u", encrypted = true)), calls)

        rule.onNodeWithTag("auto_backup_encryption_switch").performScrollTo().performClick()
        calls.plain shouldBe 0
        rule.onNodeWithText(text(R.string.auto_backup_plain_title)).assertExists()
        rule.onNodeWithText(text(R.string.auto_backup_plain_confirm)).performClick()
        rule.waitForIdle() // the confirmation runs once the dialog's exit has played

        calls.plain shouldBe 1
    }

    @Test
    fun theCloudHintShowsOnlyWhileFilesArePlain() {
        screen(state(config = AutoBackupConfig(enabled = true, folderUri = "u", encrypted = true)))
        rule.onNodeWithText(text(R.string.auto_backup_encryption_cloud_hint)).assertDoesNotExist()
    }

    @Test
    fun turningItOnWithoutAFolderLeavesTheFolderChoiceToTheCaller() {
        val calls = Calls()
        screen(state(config = AutoBackupConfig()), calls)

        rule.onNodeWithTag("auto_backup_switch").performScrollTo().performClick()

        calls.enabled shouldBe true
        rule.onNode(hasTestTag("auto_backup_run_now")).assertDoesNotExist()
    }

    // endregion

    private companion object {
        const val NOW = 1_800_000_000_000L
        val failureMessageIds = mapOf(
            AutoBackupFailure.PERMISSION_REVOKED to R.string.auto_backup_failure_permission_revoked,
            AutoBackupFailure.STORAGE_FULL to R.string.auto_backup_failure_storage_full,
            AutoBackupFailure.WRITE_FAILED to R.string.auto_backup_failure_write_failed,
            AutoBackupFailure.VERIFICATION_FAILED to R.string.auto_backup_failure_verification_failed,
            AutoBackupFailure.CREDENTIALS_UNAVAILABLE to R.string.auto_backup_failure_credentials,
            AutoBackupFailure.OUT_OF_MEMORY to R.string.auto_backup_failure_out_of_memory,
            AutoBackupFailure.TOO_LARGE to R.string.auto_backup_failure_too_large,
            AutoBackupFailure.WALLET_BUSY to R.string.auto_backup_failure_wallet_busy,
            AutoBackupFailure.UNKNOWN to R.string.auto_backup_failure_unknown,
        )
    }
}
