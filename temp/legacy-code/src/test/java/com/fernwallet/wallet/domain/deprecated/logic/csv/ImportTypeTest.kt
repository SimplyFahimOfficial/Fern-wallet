package com.fernwallet.wallet.domain.deprecated.logic.csv

import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import io.kotest.matchers.collections.shouldContainOnly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.Test

class ImportTypeTest {
    @Test
    fun `Fern's own import has no Play listing to open, every other source app has one`() {
        ImportType.FERN.appId() shouldBe null
        ImportType.entries.filter { it != ImportType.FERN }.forEach { it.appId() shouldNotBe null }
    }

    @Test
    fun `Fern is listed under its own name`() {
        listOf(ImportType.FERN.listName(), ImportType.FERN.appName()) shouldContainOnly listOf("Fern Wallet")
    }
}
