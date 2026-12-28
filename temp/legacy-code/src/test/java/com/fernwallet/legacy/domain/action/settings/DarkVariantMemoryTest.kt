package com.fernwallet.legacy.domain.action.settings

import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.write.WriteSettingsDao
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.legacy.datamodel.Settings
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.math.BigDecimal
import java.util.UUID

class DarkVariantMemoryTest {
    private val prefs = mockk<SharedPrefs>(relaxed = true)

    private fun save(from: Theme, to: Theme) = runBlocking {
        val read = mockk<SettingsDao> {
            coEvery { findFirstOrNull() } returns SettingsEntity(from, "USD", 0.0, "")
        }
        UpdateSettingsAct(mockk<WriteSettingsDao>(relaxed = true), read, prefs)(
            Settings(theme = to, baseCurrency = "USD", bufferAmount = BigDecimal.ZERO, name = "", id = UUID(0, 1))
        )
    }

    @Test
    fun `leaving AMOLED for light remembers AMOLED, also for a choice made before it was recorded`() {
        save(from = Theme.AMOLED_DARK, to = Theme.LIGHT)

        verify { prefs.putBoolean(SharedPrefs.DARK_WAS_AMOLED, true) }
    }

    @Test
    fun `the newly chosen dark theme wins over the one it replaces`() {
        save(from = Theme.AMOLED_DARK, to = Theme.DARK)

        verify { prefs.putBoolean(SharedPrefs.DARK_WAS_AMOLED, false) }
    }
}
