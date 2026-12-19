package com.fernwallet.transactions

import com.fernwallet.data.model.AccountId
import com.fernwallet.data.transfer.OrphanTransfers
import com.fernwallet.domain.account.AccountDeletionPreview
import com.fernwallet.ui.transfers.OrphanTransfersSummary
import io.kotest.matchers.shouldBe
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import java.util.UUID

class AccountDeletionSessionsTest {
    private val a = UUID(1, 1)
    private val b = UUID(1, 2)
    private val sessions = AccountDeletionSessions()

    private fun preview(account: UUID) = AccountDeletionPreview(
        account = AccountId(account),
        transactions = 0,
        plannedPaymentRules = 0,
        transfers = OrphanTransfers(emptyList(), emptyList(), emptySet(), emptyList()),
    )

    private fun ready(account: UUID) = AccountDeletionSessions.Load.Ready(preview(account))

    private fun ui(session: AccountDeletionSessions.Session, transfers: Boolean = false, failed: Boolean = false) =
        AccountDeletionUi(
            session = session.id,
            counts = null,
            transfers = OrphanTransfersSummary(1, 0, 0, persistentListOf()).takeIf { transfers },
            loadFailed = failed,
        )

    @Test
    fun `a credit card is ready without a preview and is never asked about transfers`() {
        val session = sessions.open(a)!!
        sessions.loaded(session, AccountDeletionSessions.Load.Ready(null))

        deleteStep(isAccount = true, deletion = ui(session)) shouldBe DeleteStep.CONFIRM_NAME
        sessions.take(session.id, a) shouldBe AccountDeletionSessions.Load.Ready(null)
    }

    @Test
    fun `a failed load can't be deleted from, but a new opening can retry`() {
        val first = sessions.open(a)!!
        sessions.loaded(first, AccountDeletionSessions.Load.Failed)

        deleteStep(isAccount = true, deletion = ui(first, failed = true)) shouldBe DeleteStep.FAILED
        sessions.take(first.id, a) shouldBe null

        val retry = sessions.open(a)!!
        sessions.loaded(retry, ready(a))
        sessions.take(retry.id, a) shouldBe ready(a)
    }

    @Test
    fun `confirmation is disabled until loaded, then asks about transfers only when there are some`() {
        val session = sessions.open(a)!!

        deleteStep(isAccount = true, deletion = null) shouldBe DeleteStep.LOADING
        deleteStep(isAccount = true, deletion = ui(session, transfers = true)) shouldBe DeleteStep.ASK_TRANSFERS
        deleteStep(isAccount = true, deletion = ui(session)) shouldBe DeleteStep.CONFIRM_NAME
        deleteStep(isAccount = false, deletion = null) shouldBe DeleteStep.CONFIRM_NAME // categories
    }

    @Test
    fun `nothing can be deleted before the preview loaded`() {
        val session = sessions.open(a)!!

        sessions.take(session.id, a) shouldBe null
    }

    @Test
    fun `a late preview from an earlier opening is ignored`() {
        val first = sessions.open(a)!!
        val second = sessions.open(a)!!

        sessions.loaded(first, ready(a))

        sessions.current shouldBe second
        sessions.take(first.id, a) shouldBe null
    }

    @Test
    fun `an answer is used once, only for its own session and account`() {
        val session = sessions.open(a)!!
        sessions.loaded(session, ready(a))

        sessions.take(session.id + 1, a) shouldBe null
        sessions.take(session.id, b) shouldBe null
        sessions.take(session.id, a) shouldBe ready(a)
        sessions.take(session.id, a) shouldBe null // duplicate submission
    }

    @Test
    fun `no second deletion starts while one runs`() {
        val first = sessions.open(a)!!
        sessions.loaded(first, ready(a))
        sessions.take(first.id, a)
        val second = sessions.open(b)!!
        sessions.loaded(second, ready(b))

        sessions.take(second.id, b) shouldBe null
        sessions.finished()
        sessions.take(second.id, b) shouldBe ready(b)
    }

    @Test
    fun `a screen whose account or category was just deleted is not reloaded`() = kotlinx.coroutines.test.runTest {
        screenExists(a, null, accountExists = { false }, categoryExists = { true }) shouldBe false
        screenExists(null, b, accountExists = { true }, categoryExists = { false }) shouldBe false
        screenExists(a, null, accountExists = { true }, categoryExists = { false }) shouldBe true
        screenExists(null, null, accountExists = { false }, categoryExists = { false }) shouldBe true
    }

    @Test
    fun `a failing existence check assumes the screen exists, and cancellation still propagates`() =
        kotlinx.coroutines.test.runTest {
            screenExistsOrAssume(a, null, accountExists = { error("db busy") }, categoryExists = { true }) shouldBe true

            val cancelled = runCatching {
                screenExistsOrAssume(
                    a,
                    null,
                    accountExists = { throw kotlinx.coroutines.CancellationException("left") },
                    categoryExists = { true },
                )
            }
            (cancelled.exceptionOrNull() is kotlinx.coroutines.CancellationException) shouldBe true
        }
}
