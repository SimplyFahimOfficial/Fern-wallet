package com.fernwallet.wallet

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.home.HomeEvent
import com.fernwallet.home.HomeViewModel
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** The greeting's light/dark switch, through the real view model and database. */
@RunWith(AndroidJUnit4::class)
class HomeThemeToggleTest {
    private val app = ApplicationProvider.getApplicationContext<FernAndroidApp>()

    private fun stored() = runBlocking { app.db.settingsDao.findFirst().theme }

    private fun await(theme: Theme) {
        val end = System.nanoTime() + 20_000_000_000L
        while (stored() != theme) {
            check(System.nanoTime() < end) { "Stored theme stayed ${stored()}, expected $theme" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    @Test
    fun `light and back returns to AMOLED, also after a spell on Auto`() {
        runBlocking { app.db.writeSettingsDao.save(SettingsEntity(Theme.AMOLED_DARK, "USD", 0.0, "Test")) }
        val activity = Robolectric.buildActivity(RootActivity::class.java).create().get()
        val home = ViewModelProvider(activity)[HomeViewModel::class.java]

        home.onEvent(HomeEvent.SwitchTheme) // AMOLED -> Auto, from the menu
        await(Theme.AUTO)
        home.onEvent(HomeEvent.SetDarkMode(dark = false))
        await(Theme.LIGHT)
        home.onEvent(HomeEvent.SetDarkMode(dark = true))
        await(Theme.AMOLED_DARK)

        stored() shouldBe Theme.AMOLED_DARK
    }
}
