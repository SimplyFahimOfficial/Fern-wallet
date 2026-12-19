package com.fernwallet.legacy.ui.component

import com.fernwallet.data.DataObserver
import com.fernwallet.data.DataWriteEvent
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.backup.OrphanRepair
import com.fernwallet.data.db.dao.fake.FakeTransactionDao
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.transfer.OrphanTransfers
import com.fernwallet.base.model.TransactionType
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class OrphanTransfersRecoveryViewModelTest {
    private var now = 0L
    private val useCase = mockk<BackupDataUseCase>()
    private val transactionDao = FakeTransactionDao()
    private val observer = DataObserver()
    private val row = TransactionEntity(UUID(1, 1), TransactionType.TRANSFER, 1.0, UUID(1, 2))
    private val found = OrphanTransfers(listOf(row), emptyList(), setOf(UUID(1, 2)), emptyList())
    private val none = OrphanTransfers(emptyList(), emptyList(), emptySet(), emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        OrphanTransfersRecoveryViewModel.resetForTests() // process-wide state
        OrphanTransfersRecoveryViewModel.elapsedRealtimeMs = { now }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        OrphanTransfersRecoveryViewModel.resetForTests() // leave no clock or postponement behind
    }

    private fun viewModel() = OrphanTransfersRecoveryViewModel(
        useCase,
        mockk(),
        mockk(relaxed = true),
        mockk(relaxed = true),
        observer,
        transactionDao,
    )

    @Test
    fun `an open dialog closes when a write fixes the transfers, and doesn't come back`() = runTest {
        coEvery { useCase.findOrphanTransfers() } returns found
        val vm = viewModel()
        vm.attach(autoOpen = true)
        vm.dialogVisible shouldBe true

        coEvery { useCase.findOrphanTransfers() } returns none
        observer.post(DataWriteEvent.TransactionsChanged)
        vm.dialogVisible shouldBe false

        coEvery { useCase.findOrphanTransfers() } returns found
        observer.post(DataWriteEvent.TransactionsChanged)
        vm.dialogVisible shouldBe false
        vm.orphans shouldBe found
    }

    @Test
    fun `Later holds on a later visit with nothing new to load, and one scan serves the visit`() = runTest {
        coEvery { useCase.findOrphanTransfers() } returns found
        val vm = viewModel()
        vm.attach(autoOpen = true)
        vm.postpone()
        vm.detach()

        vm.attach(autoOpen = true) // cached result: no scan, and no prompt while postponed

        vm.dialogVisible shouldBe false
        coVerify(exactly = 1) { useCase.findOrphanTransfers() }
    }

    @Test
    fun `a visit without a postponement opens the prompt from the cached result`() = runTest {
        coEvery { useCase.findOrphanTransfers() } returns found
        val vm = viewModel()
        vm.attach(autoOpen = false) // e.g. Settings loaded it first
        vm.dialogVisible shouldBe false

        vm.attach(autoOpen = true) // the main screen later

        vm.dialogVisible shouldBe true
        coVerify(exactly = 1) { useCase.findOrphanTransfers() }
    }

    private val dayMs = 24 * 60 * 60 * 1000L

    @Test
    fun `Later ends after a day on the injected clock`() = runTest {
        coEvery { useCase.findOrphanTransfers() } returns found
        val vm = viewModel()
        vm.attach(autoOpen = true)
        vm.postpone()
        vm.detach()

        now = dayMs - 1
        vm.attach(autoOpen = true)
        vm.dialogVisible shouldBe false
        vm.detach()

        now = dayMs
        vm.attach(autoOpen = true)
        vm.dialogVisible shouldBe true
    }

    @Test
    fun `a check that finishes after the screen left does not open the dialog`() = runTest {
        val gate = CompletableDeferred<OrphanTransfers>()
        coEvery { useCase.findOrphanTransfers() } coAnswers { gate.await() }
        val vm = viewModel()
        vm.attach(autoOpen = true)
        vm.detach()

        gate.complete(found)

        vm.dialogVisible shouldBe false
    }

    @Test
    fun `a second answer while a repair runs is ignored, and the prompt stays closed meanwhile`() = runTest {
        coEvery { useCase.findOrphanTransfers() } returns found
        val gate = CompletableDeferred<OrphanRepair?>()
        coEvery { useCase.resolveOrphanTransfers(any(), any(), any()) } coAnswers { gate.await() }
        val vm = viewModel()
        vm.attach(autoOpen = true)

        vm.answer(keep = true)
        vm.answer(keep = false)
        vm.open()
        vm.detach()
        vm.attach(autoOpen = true)

        vm.dialogVisible shouldBe false
        coVerify(exactly = 1) { useCase.resolveOrphanTransfers(any(), any(), any()) }
        gate.complete(null)
    }
}
