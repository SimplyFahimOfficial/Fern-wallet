package com.fernwallet.settings.backup

import com.fernwallet.data.backup.auto.AutoBackupConfig
import com.fernwallet.data.backup.auto.AutoBackupFailure
import com.fernwallet.data.backup.auto.AutoBackupInterval
import com.fernwallet.data.backup.auto.AutoBackupState
import com.fernwallet.data.backup.auto.AutoBackupStatus
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.util.concurrent.TimeUnit

class AutoBackupStatusUiTest {
    private val now = 1_800_000_000_000L
    private val hour = TimeUnit.HOURS.toMillis(1)

    private fun state(
        config: AutoBackupConfig = AutoBackupConfig(enabled = true, folderUri = "content://tree/b"),
        status: AutoBackupStatus = AutoBackupStatus(),
        accessible: Boolean = true,
        passwordReadable: Boolean = true,
    ) = AutoBackupState(config, status, accessible, passwordReadable, now)

    @Test
    fun `off, or on without a folder, is off`() {
        state(config = AutoBackupConfig(enabled = false, folderUri = "u")).statusUi() shouldBe BackupStatusUi.Off
        state(config = AutoBackupConfig(enabled = true, folderUri = null)).statusUi() shouldBe BackupStatusUi.Off
    }

    @Test
    fun `a revoked folder wins over everything else, then an unreadable password, then the last failure`() {
        val failed = AutoBackupStatus(lastFailure = AutoBackupFailure.WRITE_FAILED)
        val encrypted = AutoBackupConfig(enabled = true, folderUri = "u", encrypted = true)

        state(status = failed, accessible = false).statusUi() shouldBe BackupStatusUi.FolderLost
        state(config = encrypted, status = failed, passwordReadable = false).statusUi() shouldBe
            BackupStatusUi.PasswordLost
        state(status = failed.copy(lastSuccessAt = 5)).statusUi() shouldBe
            BackupStatusUi.Failed(AutoBackupFailure.WRITE_FAILED, 5)
    }

    @Test
    fun `no backup yet, a recent one, and one that is too old for the schedule`() {
        state().statusUi() shouldBe BackupStatusUi.NeverRun
        state(status = AutoBackupStatus(lastSuccessAt = now - 5 * hour)).statusUi() shouldBe
            BackupStatusUi.Ok(now - 5 * hour, stale = false)
        // Daily: more than two days is late. Weekly: more than two weeks.
        state(status = AutoBackupStatus(lastSuccessAt = now - 49 * hour)).statusUi().let {
            (it as BackupStatusUi.Ok).stale
        } shouldBe true
        state(
            config = AutoBackupConfig(enabled = true, folderUri = "u", interval = AutoBackupInterval.WEEKLY),
            status = AutoBackupStatus(lastSuccessAt = now - 49 * hour),
        ).statusUi().let { (it as BackupStatusUi.Ok).stale } shouldBe false
    }

    @Test
    fun `only the states that need the user or lateness ask for attention`() {
        BackupStatusUi.Off.needsAttention shouldBe false
        BackupStatusUi.NeverRun.needsAttention shouldBe false
        BackupStatusUi.Ok(1, stale = false).needsAttention shouldBe false
        BackupStatusUi.Ok(1, stale = true).needsAttention shouldBe true
        BackupStatusUi.FolderLost.needsAttention shouldBe true
        BackupStatusUi.PasswordLost.needsAttention shouldBe true
        BackupStatusUi.Failed(AutoBackupFailure.UNKNOWN, null).needsAttention shouldBe true
    }

    @Test
    fun `every failure has its own message`() {
        val ids = AutoBackupFailure.entries.map { it.messageRes() }

        ids.toSet().size shouldBe ids.size
        ids.all { it != 0 } shouldBe true
    }
}
