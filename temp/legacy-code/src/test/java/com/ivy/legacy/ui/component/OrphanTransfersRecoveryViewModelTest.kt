package com.ivy.legacy.ui.component

import com.ivy.data.DataObserver
import com.ivy.data.DataWriteEvent
import com.ivy.data.backup.BackupDataUseCase
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.data.transfer.OrphanTransfers
import com.ivy.base.model.TransactionType
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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
    private val useCase = mockk<BackupDataUseCase>()
    private val observer = DataObserver()
    private val row = TransactionEntity(UUID(1, 1), TransactionType.TRANSFER, 1.0, UUID(1, 2))
    private val found = OrphanTransfers(listOf(row), emptyList(), setOf(UUID(1, 2)), emptyList())
    private val none = OrphanTransfers(emptyList(), emptyList(), emptySet(), emptyList())

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        OrphanTransfersRecoveryViewModel.resetPostponement() // process-wide state
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = OrphanTransfersRecoveryViewModel(useCase, mockk(), mockk(), mockk(), observer)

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
}
