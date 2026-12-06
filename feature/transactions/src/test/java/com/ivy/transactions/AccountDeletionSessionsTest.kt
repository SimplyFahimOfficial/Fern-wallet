package com.ivy.transactions

import com.ivy.data.model.AccountId
import com.ivy.data.transfer.OrphanTransfers
import com.ivy.domain.account.AccountDeletionPreview
import io.kotest.matchers.shouldBe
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

    @Test
    fun `nothing can be deleted before the preview loaded`() {
        val session = sessions.open(a)!!

        sessions.take(session.id, a) shouldBe null
    }

    @Test
    fun `a late preview from an earlier opening is ignored`() {
        val first = sessions.open(a)!!
        val second = sessions.open(a)!!

        sessions.loaded(first, preview(a))

        sessions.current shouldBe second
        sessions.take(first.id, a) shouldBe null
    }

    @Test
    fun `an answer is used once, only for its own session and account`() {
        val session = sessions.open(a)!!
        sessions.loaded(session, preview(a))

        sessions.take(session.id + 1, a) shouldBe null
        sessions.take(session.id, b) shouldBe null
        sessions.take(session.id, a) shouldBe preview(a)
        sessions.take(session.id, a) shouldBe null // duplicate submission
    }

    @Test
    fun `no second deletion starts while one runs`() {
        val first = sessions.open(a)!!
        sessions.loaded(first, preview(a))
        sessions.take(first.id, a)
        val second = sessions.open(b)!!
        sessions.loaded(second, preview(b))

        sessions.take(second.id, b) shouldBe null
        sessions.finished()
        sessions.take(second.id, b) shouldBe preview(b)
    }
}
