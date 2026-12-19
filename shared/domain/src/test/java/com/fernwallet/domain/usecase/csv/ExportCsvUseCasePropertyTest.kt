package com.fernwallet.domain.usecase.csv

import arrow.core.Some
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.time.impl.TestTimeConverter
import com.fernwallet.data.file.FileSystem
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.Tag
import com.fernwallet.data.model.TagAssociation
import com.fernwallet.data.model.TagId
import com.fernwallet.data.model.primitive.AssociationId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.model.testing.expense
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.util.Locale
import java.util.UUID
import com.fernwallet.data.model.getFromAccount
import com.fernwallet.data.model.getToAccount
import com.fernwallet.data.model.testing.account
import com.fernwallet.data.model.testing.category
import com.fernwallet.data.model.testing.transaction
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.data.repository.TagRepository
import com.fernwallet.data.repository.TransactionRepository
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.next
import io.kotest.property.checkAll
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class ExportCsvUseCasePropertyTest {

    private val accountRepository = mockk<AccountRepository>()
    private val categoryRepository = mockk<CategoryRepository>(relaxed = true)
    private val transactionRepository = mockk<TransactionRepository>()
    private val fileSystem = mockk<FileSystem>()
    private val tagRepository = mockk<TagRepository>(relaxed = true)
    private val timeConverter = TestTimeConverter()

    private lateinit var useCase: ExportCsvUseCase

    @Before
    fun setup() {
        useCase = ExportCsvUseCase(
            accountRepository = accountRepository,
            categoryRepository = categoryRepository,
            transactionRepository = transactionRepository,
            dispatchers = TestDispatchersProvider,
            fileSystem = fileSystem,
            timeConverter = timeConverter,
            tagRepository = tagRepository,
        )
    }

    @Test
    fun `property - num of row and columns matches the format`() = runTest {
        checkAll(Arb.list(Arb.transaction())) { trns ->
            // given
            val accounts = trns.flatMap {
                listOfNotNull(it.getFromAccount(), it.getToAccount())
            }.map {
                Arb.account(accountId = Some(it)).next()
            }
            coEvery { accountRepository.findAll() } returns accounts
            val categories = trns
                .mapNotNull(Transaction::category)
                .map {
                    Arb.category(categoryId = Some(it)).next()
                }.run {
                    if (isNotEmpty()) {
                        drop(Arb.int(indices).bind()).shuffled()
                    } else {
                        this
                    }
                }
            coEvery { categoryRepository.findAll() } returns categories

            // when
            val csv = useCase.exportCsv { trns }

            // then
            val rows = ReadCsvUseCase().readCsv(csv)
            rows.size shouldBe trns.size + 1 // +1 for the header
            rows.forEach { row ->
                // Matches the expected # of columns
                val hasExpectedNumOfColumns = row.size == FernCsvRow.Columns.size
                if (!hasExpectedNumOfColumns) {
                    println("(${row.size} cols) $row")
                }
                hasExpectedNumOfColumns shouldBe true
            }
        }
    }

    @Test
    fun `property - text cells and amounts read back exactly`() = runTest {
        checkAll(Arb.list(Arb.expense())) { trns ->
            coEvery { accountRepository.findAll() } returns emptyList()

            val rows = ReadCsvUseCase().readCsv(useCase.exportCsv { trns }).drop(1)

            rows.zip(trns).forEach { (row, trn) ->
                ExportCsvUseCase.unescapeSpreadsheetSafe(row[1]) shouldBe trn.title?.value.orEmpty()
                ExportCsvUseCase.unescapeSpreadsheetSafe(row[12]) shouldBe trn.description?.value.orEmpty()
                DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale.ENGLISH)).parse(row[4]).toDouble() shouldBe
                    trn.value.amount.value
            }
        }
    }

    @Test
    fun `backslashes, quotes and tags survive, and formula cells are neutralised`() = runTest {
        val account = Arb.account().next().copy(name = NotBlankTrimmedString.unsafe("=HYPERLINK(\"x\")"))
        val trn = Arb.expense(accountId = Some(account.id)).next().copy(
            title = NotBlankTrimmedString.unsafe("C:\\Users\\me, \"quoted\""),
            description = NotBlankTrimmedString.unsafe("-5 refund\nsecond line"),
        )
        val tag = Tag(
            id = TagId(UUID.randomUUID()),
            name = NotBlankTrimmedString.unsafe("@home"),
            description = null,
            color = ColorInt(0),
            icon = null,
            orderNum = 0.0,
            creationTimestamp = Instant.EPOCH,
        )
        coEvery { accountRepository.findAll() } returns listOf(account)
        coEvery { tagRepository.findAll() } returns listOf(tag)
        coEvery { tagRepository.findByAllTagsForAssociations() } returns
            mapOf(AssociationId(trn.id.value) to listOf(TagAssociation(tag.id, AssociationId(trn.id.value))))

        val row = ReadCsvUseCase().readCsv(useCase.exportCsv { listOf(trn) })[1]

        row[1] shouldBe "C:\\Users\\me, \"quoted\""
        row[3] shouldBe "'=HYPERLINK(\"x\")"
        row[12] shouldBe "'-5 refund\nsecond line"
        row[15] shouldBe "'@home"
        row.map(ExportCsvUseCase::unescapeSpreadsheetSafe).let {
            it[3] shouldBe account.name.value
            it[12] shouldBe trn.description!!.value
            it[15] shouldBe "@home"
        }
    }

    @Test
    fun `the spreadsheet prefix is undone exactly once`() {
        ExportCsvUseCase.unescapeSpreadsheetSafe("''=1") shouldBe "'=1"
        ExportCsvUseCase.unescapeSpreadsheetSafe("'=1") shouldBe "=1"
        ExportCsvUseCase.unescapeSpreadsheetSafe("'quoted'") shouldBe "'quoted'"
        ExportCsvUseCase.unescapeSpreadsheetSafe("=1") shouldBe "=1"
    }
}
