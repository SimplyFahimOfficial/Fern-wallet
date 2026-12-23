package com.fernwallet.uitests

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.backup.BackupCrypto
import com.fernwallet.data.backup.auto.AutoBackupConfig
import com.fernwallet.data.backup.auto.AutoBackupError
import com.fernwallet.data.backup.auto.AutoBackupState
import com.fernwallet.data.backup.auto.AutoBackupStatus
import com.fernwallet.legacy.FernWalletPreview
import com.fernwallet.settings.backup.AutoBackupActions
import com.fernwallet.settings.backup.AutoBackupUi
import com.fernwallet.settings.backup.BackupExportDialog
import com.fernwallet.settings.backup.BackupRequest
import com.fernwallet.ui.R
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Who owns a password, and when it is wiped. The dialogs wipe their own arrays as they leave the screen, which is
 * before the
 * file picker returns or the background change runs; what they hand over must be a copy that survives that.
 */
@RunWith(AndroidJUnit4::class)
class BackupPasswordOwnershipTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun text(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    @Test
    fun theBackupRequestStillHasThePasswordAfterTheDialogHasGone() {
        var request: BackupRequest? = null
        var visible by mutableStateOf(true)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                if (visible) {
                    BackupExportDialog(onDismiss = {}, onChoose = {
                        request = it
                        visible = false
                    })
                }
            }
        }
        rule.onNodeWithTag("backup_protect_switch").performScrollTo().performClick()
        rule.onNodeWithTag("backup_password").performScrollTo().performTextInput("correct horse")
        rule.onNodeWithTag("backup_password_repeat").performScrollTo().performTextInput("correct horse")

        rule.onNodeWithText(text(R.string.backup_export_action)).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.backup_export_action)).assertDoesNotExist() // the dialog left the screen
        String(request!!.password!!) shouldBe "correct horse"
        request!!.wipe()
        request!!.password!!.all { it == '\u0000' } shouldBe true
    }

    @Test
    fun theSavedPasswordOfAScheduleStillHasItsCharactersAfterTheConsentDialogHasGone() {
        var given: CharArray? = null
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                AutoBackupUi(
                    state = AutoBackupState(
                        AutoBackupConfig(enabled = true, folderUri = "content://tree/b"),
                        AutoBackupStatus(),
                        true,
                        true,
                        0L,
                    ),
                    running = false,
                    onBack = {},
                    actions = AutoBackupActions({}, {}, {}, {}, { given = it }, {}, {}),
                )
            }
        }
        rule.onNodeWithTag("auto_backup_encryption_switch").performScrollTo().performClick()
        rule.onNodeWithTag("backup_password").performScrollTo().performTextInput("a long enough password")
        rule.onNodeWithTag("backup_password_repeat").performScrollTo().performTextInput("a long enough password")

        rule.onNodeWithText(text(R.string.auto_backup_consent_confirm)).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.auto_backup_consent_title)).assertDoesNotExist()
        String(given!!) shouldBe "a long enough password"
    }

    @Test
    fun aPasswordLongerThanTheCryptoAcceptsIsRefusedInTheDialog() {
        var request: BackupRequest? = null
        rule.setContent {
            FernWalletPreview(
                Theme.LIGHT
            ) { BackupExportDialog(onDismiss = {}, onChoose = { request = it }) }
        }
        rule.onNodeWithTag("backup_protect_switch").performScrollTo().performClick()
        val tooLong = "x".repeat(BackupCrypto.MAX_PASSWORD_LENGTH + 1)

        rule.onNodeWithTag("backup_password").performScrollTo().performTextInput(tooLong)
        rule.onNodeWithTag("backup_password_repeat").performScrollTo().performTextInput(tooLong)

        rule.onNodeWithText(text(R.string.backup_password_too_long, BackupCrypto.MAX_PASSWORD_LENGTH)).assertExists()
        rule.onNodeWithText(text(R.string.backup_export_action)).assertIsNotEnabled().performClick()
        request shouldBe null
    }

    @Test
    fun aPasswordOfTheLongestAcceptedLengthIsAccepted() {
        var request: BackupRequest? = null
        rule.setContent {
            FernWalletPreview(
                Theme.LIGHT
            ) { BackupExportDialog(onDismiss = {}, onChoose = { request = it }) }
        }
        rule.onNodeWithTag("backup_protect_switch").performScrollTo().performClick()
        val longest = "x".repeat(BackupCrypto.MAX_PASSWORD_LENGTH)

        rule.onNodeWithTag("backup_password").performScrollTo().performTextInput(longest)
        rule.onNodeWithTag("backup_password_repeat").performScrollTo().performTextInput(longest)
        rule.onNodeWithText(text(R.string.backup_export_action)).assertIsEnabled().performClick()

        request!!.password!!.size shouldBe BackupCrypto.MAX_PASSWORD_LENGTH
    }

    @Test
    fun anEncryptedFileInThePreviousFormatSaysOlderVersionsCannotOpenIt() {
        rule.setContent { FernWalletPreview(Theme.LIGHT) { BackupExportDialog(onDismiss = {}, onChoose = {}) } }

        rule.onNodeWithTag("backup_protected_previous_note").assertDoesNotExist()
        rule.onNodeWithTag("backup_previous_switch").performScrollTo().performClick()
        rule.onNodeWithTag("backup_protected_previous_note").assertDoesNotExist() // the format alone is fine
        rule.onNodeWithTag("backup_protect_switch").performScrollTo().performClick()

        rule.onNodeWithText(text(R.string.backup_export_protected_previous_note)).assertExists()
    }

    @Test
    fun aChangeThatWasNotMadeIsExplainedOnTheScreen() {
        var dismissed = 0
        var error by mutableStateOf<AutoBackupError?>(AutoBackupError.FOLDER_ACCESS)
        rule.setContent {
            FernWalletPreview(Theme.LIGHT) {
                AutoBackupUi(
                    state = AutoBackupState(AutoBackupConfig(), AutoBackupStatus(), true, true, 0L),
                    running = false,
                    onBack = {},
                    actions = AutoBackupActions({}, {}, {}, {}, {}, {}, {}),
                    error = error,
                    onDismissError = {
                        dismissed++
                        error = null
                    },
                )
            }
        }

        rule.onNodeWithText(text(R.string.auto_backup_error_folder_access)).assertExists()
        rule.onNodeWithText(text(R.string.auto_backup_error_dismiss)).performClick()
        rule.waitForIdle()

        dismissed shouldBe 1
        rule.onNodeWithTag("auto_backup_error").assertDoesNotExist()
    }
}
