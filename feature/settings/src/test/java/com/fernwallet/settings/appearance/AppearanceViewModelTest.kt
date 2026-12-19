package com.fernwallet.settings.appearance

import com.fernwallet.domain.features.BoolFeature
import com.fernwallet.domain.features.Features
import com.fernwallet.domain.features.FernFeatures
import io.mockk.every
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.appContext
import com.fernwallet.data.datasource.AppearanceDataSource
import com.fernwallet.data.datasource.SupportCardsDataSource
import com.fernwallet.data.datasource.SupportCardsPrefs
import com.fernwallet.design.system.appearance.AppearancePreset
import com.fernwallet.design.system.appearance.AppearanceSettings
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.decodeAppearance
import com.fernwallet.design.system.appearance.withColor
import com.fernwallet.design.system.appearance.withPreset
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.datamodel.Settings
import com.fernwallet.legacy.domain.action.settings.UpdateSettingsAct
import com.fernwallet.wallet.domain.action.settings.SettingsAct
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceViewModelTest {
    private val fernContext = run {
        // FernWalletCtx reads month names through the legacy global context.
        @Suppress("DEPRECATION")
        appContext = mockk<Context>(relaxed = true)
        FernWalletCtx()
    }
    private var stored: String? = null
    private val dataSource = mockk<AppearanceDataSource> {
        coEvery { set(any()) } answers { stored = firstArg() }
        coEvery { get() } answers { stored }
    }
    private val settings = mockk<Settings>(relaxed = true)
    private val settingsAct = mockk<SettingsAct> { coEvery { getSettings() } returns settings }
    private val updateSettingsAct = mockk<UpdateSettingsAct>(relaxed = true)
    private val accountColorsFlag = mockk<BoolFeature>(relaxed = true)
    private val compactRowsFlag = mockk<BoolFeature>(relaxed = true)
    private val features = mockk<Features> {
        every { showAccountColorsInTransactions } returns accountColorsFlag
        every { compactTransactionRows } returns compactRowsFlag
    }

    /** Defaults of a fresh install; [SupportCardsPrefs] itself has none. */
    private fun prefs(permanentSupportCard: Boolean = true) = SupportCardsPrefs(permanentSupportCard, null, null)

    private val supportCardsPrefs = MutableStateFlow(prefs())
    private val supportCards = mockk<SupportCardsDataSource>(relaxed = true) {
        every { prefs } returns supportCardsPrefs
    }
    private val mainDispatcher = UnconfinedTestDispatcher()
    private lateinit var applicationScope: CoroutineScope
    private lateinit var viewModel: AppearanceViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        applicationScope = CoroutineScope(mainDispatcher + SupervisorJob())
        viewModel = AppearanceViewModel(
            fernContext,
            dataSource,
            settingsAct,
            updateSettingsAct,
            applicationScope,
            features,
            mockk(relaxed = true),
            supportCards,
        )
    }

    @After
    fun tearDown() {
        applicationScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `a change applies immediately and survives a restart`() {
        viewModel.update { it.withPreset(AppearancePreset.Ivy).withColor(dark = true, ColorToken.Income, Color.Cyan) }

        fernContext.appearance.preset shouldBe AppearancePreset.Ivy
        // What the next app start reads back (RootViewModel decodes the same value).
        decodeAppearance(stored) shouldBe fernContext.appearance
    }

    @Test
    fun `leaving the screen before a save starts doesn't lose the queued change`() = runTest(mainDispatcher) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        applicationScope.cancel()
        applicationScope = CoroutineScope(dispatcher + SupervisorJob())
        val store = ViewModelStore()
        val screenViewModel = ViewModelProvider(
            store,
            viewModelFactory {
                initializer {
                    AppearanceViewModel(
                        fernContext,
                        dataSource,
                        settingsAct,
                        updateSettingsAct,
                        applicationScope,
                        features,
                        mockk(relaxed = true),
                        supportCards,
                    )
                }
            },
        )[AppearanceViewModel::class.java]

        screenViewModel.update { it.withPreset(AppearancePreset.Midnight) }
        store.clear() // the screen-scoped ViewModel is gone: its scope is cancelled
        testScheduler.advanceUntilIdle()

        decodeAppearance(stored).preset shouldBe AppearancePreset.Midnight
    }

    @Test
    fun `the support card switch follows the stored value`() {
        viewModel.showSupportCard shouldBe true

        supportCardsPrefs.value = prefs(permanentSupportCard = false)
        viewModel.showSupportCard shouldBe false

        supportCardsPrefs.value = prefs(permanentSupportCard = true)
        viewModel.showSupportCard shouldBe true
    }

    @Test
    fun `turning the support card off only changes the permanent card`() {
        viewModel.setSupportCardEnabled(false)

        coVerify { supportCards.setPermanentSupportCard(false) }
        // The one-time cards shown after an install or update are not touched.
        coVerify(exactly = 0) { supportCards.dismissHelpCard(any()) }
        coVerify(exactly = 0) { supportCards.dismissSupportCard(any()) }
    }

    @Test
    fun `reset to default is saved too`() {
        viewModel.update { it.withColor(dark = false, ColorToken.Card, Color.Gray) }
        viewModel.update { AppearanceSettings.Default }

        decodeAppearance(stored) shouldBe AppearanceSettings.Default
    }

    @Test
    fun `theme mode is applied and persisted, re-selecting it does nothing`() {
        fernContext.switchTheme(Theme.LIGHT)

        viewModel.setTheme(Theme.AMOLED_DARK)
        viewModel.setTheme(Theme.AMOLED_DARK)

        fernContext.theme shouldBe Theme.AMOLED_DARK
        coVerify(exactly = 1) { updateSettingsAct(any()) }
    }

    @Test
    fun `the account colours switch writes the shared feature flag`() {
        viewModel.setAccountColorsInTransactions(true)
        coVerify { accountColorsFlag.set(any(), true) }
    }

    @Test
    fun `account colours on transactions are off by default`() {
        FernFeatures().showAccountColorsInTransactions.defaultValue shouldBe false
    }

    @Test
    fun `the compact rows switch writes its own feature flag and not the account colours one`() {
        viewModel.setCompactTransactionRows(true)
        coVerify { compactRowsFlag.set(any(), true) }
        coVerify(exactly = 0) { accountColorsFlag.set(any(), any()) }
    }

    @Test
    fun `compact transaction rows are off by default, so nothing changes until the user asks`() {
        FernFeatures().compactTransactionRows.defaultValue shouldBe false
    }
}
