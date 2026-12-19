package com.fernwallet.wallet.domain.deprecated.logic.csv

import com.fernwallet.domain.usecase.csv.FernCsvRow
import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import io.kotest.matchers.shouldBe
import org.junit.Test

@OptIn(ExperimentalStdlibApi::class)
class CSVMapperTest {
    @Test
    fun `a Fern export with tags reads RFC 4180 and doesn't take the Tags column for colors`() {
        val mapping = CSVMapper().mapping(ImportType.FERN, FernCsvRow.Columns.joinToString(","))

        mapping.fernExport shouldBe true
        mapping.accountColor shouldBe null
        mapping.toAccountIcon shouldBe null
        mapping.description shouldBe FernCsvRow.Columns.indexOf("Description")
    }

    @Test
    fun `an old Ivy export keeps its color columns`() {
        val mapping = CSVMapper().mapping(ImportType.FERN, "Date,Title,Category,Account,Amount,Currency")

        mapping.accountColor shouldBe 15
        mapping.fernExport shouldBe false
    }
}
