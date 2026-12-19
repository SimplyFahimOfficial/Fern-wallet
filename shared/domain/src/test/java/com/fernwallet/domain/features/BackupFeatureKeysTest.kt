package com.fernwallet.domain.features

import com.fernwallet.data.backup.DataStoreBackupPreferences
import io.kotest.matchers.shouldBe
import org.junit.Test

class BackupFeatureKeysTest {
    @Test
    fun `every feature switch is on the backup allow-list, and nothing else is`() {
        // `allFeatures` leaves one switch out on purpose, so read every switch the interface declares.
        val features = FernFeatures()
        val keys = Features::class.java.methods
            .filter { it.returnType == BoolFeature::class.java }
            .map { (it.invoke(features) as BoolFeature).key }
            .toSet()

        // A new switch fails this test until someone decides it travels in backups (and adds it to the list).
        keys shouldBe DataStoreBackupPreferences.FEATURE_KEYS.toSet()
    }
}
