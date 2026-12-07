package com.ivy.wallet.domain.deprecated.logic.csv

import com.ivy.domain.usecase.csv.IvyCsvRow
import com.ivy.legacy.domain.deprecated.logic.csv.model.ImportType
import io.kotest.matchers.shouldBe
import org.junit.Test

@OptIn(ExperimentalStdlibApi::class)
class CSVMapperTest {
    @Test
    fun `a Fern export with tags reads RFC 4180 and doesn't take the Tags column for colors`() {
        val mapping = CSVMapper().mapping(ImportType.IVY, IvyCsvRow.Columns.joinToString(","))

        mapping.fernExport shouldBe true
        mapping.accountColor shouldBe null
        mapping.toAccountIcon shouldBe null
        mapping.description shouldBe IvyCsvRow.Columns.indexOf("Description")
    }

    @Test
    fun `an old Ivy export keeps its color columns`() {
        val mapping = CSVMapper().mapping(ImportType.IVY, "Date,Title,Category,Account,Amount,Currency")

        mapping.accountColor shouldBe 15
        mapping.fernExport shouldBe false
    }
}
