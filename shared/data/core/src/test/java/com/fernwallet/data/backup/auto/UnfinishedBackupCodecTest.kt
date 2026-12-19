package com.fernwallet.data.backup.auto

import io.kotest.matchers.shouldBe
import org.junit.Test

class UnfinishedBackupCodecTest {
    @Test
    fun `entries survive the text they are kept as, whatever characters the provider's ids have`() {
        val entries = listOf(
            UnfinishedBackup("FernWalletAuto_20261214-103000.zip", markerId = "content://a/tree/x%3A/document/m y~"),
            UnfinishedBackup(
                "FernWalletAuto_20261214-103000.zip.part",
                fileId = "content://a/document/f\nnew line",
                fileMayExist = true,
            ),
            UnfinishedBackup("n", fileId = "f", markerId = "m"),
        )

        UnfinishedBackupCodec.decode(UnfinishedBackupCodec.encode(entries)) shouldBe entries
    }

    @Test
    fun `nothing and damaged lines decode to no entries`() {
        UnfinishedBackupCodec.decode(null) shouldBe emptyList()
        UnfinishedBackupCodec.decode("") shouldBe emptyList()
        UnfinishedBackupCodec.decode("garbage\nonly two") shouldBe emptyList()
    }
}
