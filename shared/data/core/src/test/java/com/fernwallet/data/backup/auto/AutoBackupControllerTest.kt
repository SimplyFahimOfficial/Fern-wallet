package com.fernwallet.data.backup.auto

import io.kotest.matchers.shouldBe
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** The rules Settings relies on: consent for stored passwords, no silent change to plain files, and a clean wipe. */
class AutoBackupControllerTest {
    private val store = FakeAutoBackupStore(
        AutoBackupConfig(enabled = true, folderUri = "content://tree/b", folderName = "B")
    )
    private val vault = FakeVault()
    private val scheduler = mockk<AutoBackupScheduler>(relaxed = true)
    private val folders = FakeFolders(FakeBackupFolder())
    init {
        vault.store = store
    }

    private val controller = AutoBackupController(store, vault, folders, scheduler, FakeTime(), PlainWriteGate())

    @Test
    fun `a short password is refused and changes nothing`() {
        controller.enableEncryption("short".toCharArray()) shouldBe AutoBackupError.PASSWORD_TOO_SHORT

        store.config().encrypted shouldBe false
        vault.hasCredential() shouldBe false
    }

    @Test
    fun `encryption is turned on with a good password, which is saved only wrapped`() {
        controller.enableEncryption(GoodPassword.copyOf()) shouldBe null

        store.config().encrypted shouldBe true
        store.wrappedCredential()!!.startsWith("v1:") shouldBe true
    }

    @Test
    fun `turning encryption off is its own call and deletes the saved password`() {
        controller.enableEncryption(GoodPassword.copyOf())

        controller.disableEncryption()

        store.config().encrypted shouldBe false
        vault.hasCredential() shouldBe false
    }

    @Test
    fun `changing the schedule or the number kept does not touch encryption`() {
        controller.enableEncryption(GoodPassword.copyOf())

        controller.setInterval(AutoBackupInterval.WEEKLY)
        controller.setKeep(10)
        controller.setEnabled(false)
        controller.setEnabled(true)

        store.config().encrypted shouldBe true
        store.config().interval shouldBe AutoBackupInterval.WEEKLY
        store.config().keep shouldBe 10
        vault.hasCredential() shouldBe true
    }

    @Test
    fun `choosing a folder keeps access to it, lets go of the old one and starts a backup`() {
        controller.chooseFolder("content://tree/new")

        folders.kept shouldBe setOf("content://tree/new")
        folders.released shouldBe setOf("content://tree/b")
        store.config().folderUri shouldBe "content://tree/new"
        store.config().enabled shouldBe true
        verify { scheduler.runNow() }
    }

    @Test
    fun `choosing the same folder again does not give its permission back`() {
        controller.chooseFolder("content://tree/b")

        folders.released shouldBe emptySet()
    }

    @Test
    fun `the number kept stays within bounds`() {
        controller.setKeep(0)
        store.config().keep shouldBe AutoBackupConfig.MIN_KEEP
        controller.setKeep(10_000)
        store.config().keep shouldBe AutoBackupConfig.MAX_KEEP
    }

    @Test
    fun `without a folder it can't be turned on`() {
        store.saveConfig(AutoBackupConfig())

        controller.setEnabled(true)

        store.config().enabled shouldBe false
        verify(exactly = 0) { scheduler.runNow() }
    }

    @Test
    fun `forgetting everything cancels work, gives back the folder, and deletes password and settings`() {
        controller.enableEncryption(GoodPassword.copyOf())

        controller.forgetEverything()

        verify { scheduler.cancelAll() }
        folders.released shouldBe setOf("content://tree/b")
        store.cleared shouldBe true
        store.config() shouldBe AutoBackupConfig()
        vault.hasCredential() shouldBe false
    }

    @Test
    fun `state reports an unreadable password so Settings can ask for it again`() = runBlocking<Unit> {
        controller.enableEncryption(GoodPassword.copyOf())
        vault.unreadable = true

        controller.state().passwordReadable shouldBe false
    }
}
