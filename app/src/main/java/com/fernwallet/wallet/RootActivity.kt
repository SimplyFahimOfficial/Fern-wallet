package com.fernwallet.wallet

import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.fernwallet.app.BuildConfig
import com.fernwallet.ui.ThemeRevealHost
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.CompositeDateValidator
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.fernwallet.FernNavGraph
import com.fernwallet.base.Toaster
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.media.AccountMediaStore
import com.fernwallet.design.api.FernDesign
import com.fernwallet.design.api.FernUI
import com.fernwallet.design.system.FernMaterial3Theme
import com.fernwallet.design.system.appearance.ColorToken
import com.fernwallet.design.system.appearance.FernPalette
import com.fernwallet.design.system.appearance.get
import com.fernwallet.design.system.appearance.resolve
import com.fernwallet.design.system.appearance.systemColorScheme
import com.fernwallet.design.system.motion.MotionPreferences
import com.fernwallet.domain.RootScreen
import com.fernwallet.domain.appicon.AppIcon
import com.fernwallet.domain.features.Features
import com.fernwallet.legacy.Constants
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.legacy.WipeState
import com.fernwallet.legacy.appDesign
import com.fernwallet.legacy.ui.component.account.LocalAccountColorsInTransactions
import com.fernwallet.legacy.ui.component.account.LocalAccountMediaStore
import com.fernwallet.legacy.ui.component.account.LocalCompactTransactionRows
import com.fernwallet.legacy.utils.activityForResultLauncher
import com.fernwallet.legacy.utils.hasLockScreen
import com.fernwallet.legacy.utils.simpleActivityForResultLauncher
import com.fernwallet.navigation.Navigation
import com.fernwallet.navigation.NavigationRoot
import com.fernwallet.navigation.NavigationSavedState
import com.fernwallet.navigation.ScreenViewModelStores
import com.fernwallet.ui.CenteredContentColumn
import com.fernwallet.ui.R
import com.fernwallet.ui.amount.ProvideAmountPrivacy
import com.fernwallet.ui.notice.LocalToaster
import com.fernwallet.ui.notice.NoticeController
import com.fernwallet.ui.notice.NoticeHost
import com.fernwallet.ui.time.TimeFormatter
import com.fernwallet.ui.time.impl.DateTimePicker
import com.fernwallet.wallet.ui.applocked.AppLockedScreen
import com.fernwallet.widget.balance.WalletBalanceWidgetReceiver
import com.fernwallet.widget.transaction.AddTransactionWidget
import com.fernwallet.widget.transaction.AddTransactionWidgetCompact
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

@AndroidEntryPoint
@Suppress("TooManyFunctions")
class RootActivity : AppCompatActivity(), RootScreen {
    @Inject
    lateinit var fernContext: FernWalletCtx

    @Inject
    lateinit var navigation: Navigation

    @Inject
    lateinit var timeConverter: TimeConverter

    @Inject
    lateinit var timeProvider: TimeProvider

    @Inject
    lateinit var timeFormatter: TimeFormatter

    @Inject
    lateinit var dateTimePicker: DateTimePicker

    @Inject
    lateinit var undoController: NoticeController

    @Inject
    lateinit var toaster: Toaster

    @Inject
    lateinit var accountMediaStore: AccountMediaStore

    @Inject
    lateinit var features: Features

    @Inject
    lateinit var sharedPrefs: SharedPrefs

    // Built in onCreate so a result that arrives after the Activity was recreated is still delivered.
    private lateinit var biometricPrompt: BiometricPrompt

    private lateinit var createFileLauncher: ActivityResultLauncher<String>
    private lateinit var onFileCreated: (fileUri: Uri) -> Unit

    private lateinit var openFileLauncher: ActivityResultLauncher<Unit>
    private lateinit var onFileOpened: (fileUri: Uri) -> Unit

    private val viewModel: RootViewModel by viewModels()

    // The same instance NavigationRoot uses (both ask the Activity's store for this class).
    private val entryStates: ScreenViewModelStores by viewModels()

    @OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        // The splash covers the window until the first real frame (lock screen, wipe screen or Home),
        // so there is no blank frame and no frame in the wrong theme. Nothing is composed from the
        // wallet before the lock state, an unfinished wipe and the theme are known: all three are
        // settled by the time `appLocked` has a value (RootViewModel.start).
        installSplashScreen().setKeepOnScreenCondition { !contentShown && !splashTimedOut }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        releaseSplashAfterTimeout()
        setupApp()
        setContent {
            // `viewModel` is the Activity's instance, the one onResume/onPause use too.
            val isSystemInDarkTheme = isSystemInDarkTheme()

            LaunchedEffect(isSystemInDarkTheme) { viewModel.start(isSystemInDarkTheme, intent) }

            val appLocked by viewModel.appLocked.collectAsStateWithLifecycle()
            // Something to show: the lock screen, an unfinished wipe, or a first screen. A known lock
            // state alone isn't enough: it is published before RootViewModel has navigated.
            val wiping = viewModel.wipe.collectAsStateWithLifecycle().value != null
            val hasContent = appLocked == true || appLocked == false && (wiping || navigation.currentScreen != null)
            // Runs after this composition is applied and before the frame is drawn, so the splash
            // is only removed in the frame that already shows what replaces it.
            SideEffect { if (hasContent) contentShown = true }
            if (wipeGate(locked = appLocked == true, isSystemInDarkTheme)) return@setContent
            when (appLocked) {
                null -> Unit // display nothing
                true -> {
                    ThemedBackdrop(rootPalette(isSystemInDarkTheme)[ColorToken.Background]) {
                        FernUI(
                            design = appDesign(fernContext),
                            timeConverter = timeConverter,
                            timeProvider = timeProvider,
                            timeFormatter = timeFormatter,
                        ) {
                            AppLockedScreen(
                                onShowOSBiometricsModal = { authenticate {} },
                                onOpenSecuritySettings = ::openSecuritySettings,
                            )
                        }
                    }
                }
                false -> {
                    // Theme-coloured backdrop behind screen transitions: while one screen fades
                    // out and the next fades in, the dark window background must never show.
                    AppScreens(isSystemInDarkTheme)
                }
            }

            FernMaterial3Theme(
                dark = isDarkThemeEnabled(appDesign(fernContext), isSystemInDarkTheme),
                isTrueBlack = appDesign(fernContext).context().theme == Theme.AMOLED_DARK,
                palette = rootPalette(isSystemInDarkTheme),
            ) {
                dateTimePicker.Content()
                if (appLocked == false) NoticeOverlay(undoController, toaster)
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
    @Suppress("FunctionNaming") // a composable
    @Composable
    private fun AppScreens(isSystemInDarkTheme: Boolean) {
        // Lets the light/dark switch on Home grow the new colours over the whole window.
        ThemeRevealHost {
            // Theme-coloured backdrop behind screen transitions: while one screen fades
            // out and the next fades in, the dark window background must never show.
            ThemedBackdrop(rootPalette(isSystemInDarkTheme)[ColorToken.Background]) {
                ProvideAppCompositionLocals {
                    NavigationRoot(navigation = navigation, onUnhandledBack = ::leaveApp) { screen ->
                        FernUI(
                            design = appDesign(fernContext),
                            includeSurface = screen?.isLegacy ?: true,
                            timeConverter = timeConverter,
                            timeProvider = timeProvider,
                            timeFormatter = timeFormatter,
                        ) {
                            FernNavGraph(screen)
                        }
                    }
                }
            }
        }
    }

    /**
     * An unfinished "Delete all data" hides the whole app (after the lock screen), so no erased data
     * is shown and nothing new is written until it's done. Returns true while it does.
     */
    @Composable
    private fun wipeGate(locked: Boolean, systemDark: Boolean): Boolean {
        val wipe = viewModel.wipe.collectAsStateWithLifecycle().value
        if (wipe == null || locked) return false
        FernMaterial3Theme(
            dark = isDarkThemeEnabled(appDesign(fernContext), systemDark),
            isTrueBlack = false,
            palette = rootPalette(systemDark),
        ) {
            WipeScreen(unfinished = wipe == WipeState.UNFINISHED, onRetry = viewModel::retryWipe)
        }
        return true
    }

    @Suppress("FunctionNaming") // a composable
    @Composable
    private fun ProvideAppCompositionLocals(content: @Composable () -> Unit) {
        // "Use account colours on transactions" (it used to be collected per screen); default off.
        val accountColors by remember {
            features.showAccountColorsInTransactions.enabledFlow(applicationContext)
        }.collectAsStateWithLifecycle(initialValue = false)
        val compactRows by remember {
            features.compactTransactionRows.enabledFlow(applicationContext)
        }.collectAsStateWithLifecycle(initialValue = false)
        // Read once for the first frame, so a hidden amount is never drawn before the flow's first value.
        val hides by remember {
            sharedPrefs.changes()
                .onStart { emit(null) }
                .map { hideSettings() }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = hideSettings())
        ProvideAmountPrivacy(hideBalance = hides.first, hideIncome = hides.second) {
        CompositionLocalProvider(
            LocalAccountMediaStore provides accountMediaStore,
            LocalToaster provides toaster,
            LocalAccountColorsInTransactions provides (accountColors == true),
            LocalCompactTransactionRows provides (compactRows == true),
            content = content,
        )
    }
    }

    private fun hideSettings(): Pair<Boolean, Boolean> = Pair(
        sharedPrefs.getBoolean(SharedPrefs.HIDE_CURRENT_BALANCE, false),
        sharedPrefs.getBoolean(SharedPrefs.HIDE_INCOME, false),
    )

    // The back stack goes into the saved state as text of ids (ARCH-03), and comes back after the
    // system killed the process; a plain recreation keeps it in memory.
    //
    // This is the Activity's own lifetime, not a screen's: the lock screen or a wipe replaces the
    // screens, and the drafts must still be saved then, and found before the first entry is created.
    private fun saveBackStack() {
        val restored = NavigationSavedState.attach(
            registry = savedStateRegistry,
            navigation = navigation,
            entryStates = entryStates,
            pending = viewModel::pendingRestore,
            handledIntents = viewModel::handledIntents,
        )
        viewModel.offerRestoredState(restored)
    }

    private fun setupApp() {
        saveBackStack()
        setupActivityForResultLaunchers()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setupDatePicker()
        setupTimePicker()
        AddTransactionWidget.updateBroadcast(this)
        AddTransactionWidgetCompact.updateBroadcast(this)
        WalletBalanceWidgetReceiver.updateBroadcast(this)
        setupAppLock()
    }

    private companion object {
        private const val MILLISECONDS_IN_DAY = 24 * 60 * 60 * 1000
        private const val SPLASH_MAX_MILLIS = 3_000L
    }

    // Both only touched on the main thread (composition, the splash's pre-draw check, lifecycleScope).
    private var contentShown = false
    private var splashTimedOut = false

    // A stuck start must not hold the splash for ever; the window then shows what it did before.
    private fun releaseSplashAfterTimeout() {
        lifecycleScope.launch {
            delay(SPLASH_MAX_MILLIS)
            splashTimedOut = true
        }
    }

    private fun setupDatePicker() {
        // Cancelling picks nothing.
        fernContext.onShowDatePicker = { minDate,
                maxDate,
                initialDate,
                onDatePicked ->
            val datePicker =
                MaterialDatePicker.Builder.datePicker()
                    // A disabled day can still be confirmed if it's preselected, so keep it inside the bounds.
                    .setSelection(selectableDay(initialDate, minDate, maxDate).toEpochDay() * MILLISECONDS_IN_DAY)
                    .setCalendarConstraints(dateBounds(minDate, maxDate))
                    .build()
            datePicker.show(supportFragmentManager, "datePicker")
            datePicker.addOnPositiveButtonClickListener {
                onDatePicked(LocalDate.ofEpochDay(it / MILLISECONDS_IN_DAY))
            }
        }
    }

    private fun selectableDay(initialDate: LocalDate?, minDate: LocalDate?, maxDate: LocalDate?): LocalDate {
        val today = LocalDate.ofEpochDay(MaterialDatePicker.todayInUtcMilliseconds() / MILLISECONDS_IN_DAY)
        val notBeforeMin = maxOf(initialDate ?: today, minDate ?: LocalDate.MIN)
        return minOf(notBeforeMin, maxDate ?: LocalDate.MAX)
    }

    private fun dateBounds(minDate: LocalDate?, maxDate: LocalDate?): CalendarConstraints {
        val validators = listOfNotNull(
            minDate?.let { DateValidatorPointForward.from(it.toEpochDay() * MILLISECONDS_IN_DAY) },
            maxDate?.let { DateValidatorPointBackward.before(it.toEpochDay() * MILLISECONDS_IN_DAY) },
        )
        return CalendarConstraints.Builder()
            .setValidator(CompositeDateValidator.allOf(validators))
            .build()
    }

    private fun setupTimePicker() {
        fernContext.onShowTimePicker = { initialTime,
                onTimePicked ->
            val nowLocal = initialTime ?: timeProvider.localTimeNow()
            val is24Hour = android.text.format.DateFormat.is24HourFormat(this)
            val timeFormat = if (is24Hour) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H

            val picker =
                MaterialTimePicker.Builder()
                    .setTimeFormat(timeFormat)
                    .setHour(nowLocal.hour)
                    .setMinute(nowLocal.minute)
                    .build()
            picker.show(supportFragmentManager, "timePicker")
            picker.addOnPositiveButtonClickListener {
                onTimePicked(
                    LocalTime.of(picker.hour, picker.minute).withSecond(0)
                )
            }
        }
    }

    // The palette outside FernUI (backdrop, pickers, undo bar), so it matches the screens.
    @Composable
    private fun rootPalette(systemDarkTheme: Boolean): FernPalette {
        val dark = isDarkThemeEnabled(appDesign(fernContext), systemDarkTheme)
        val trueBlack = fernContext.theme == Theme.AMOLED_DARK
        val appearance = fernContext.appearance
        val scheme = remember(dark) { systemColorScheme(this, dark) }
        return remember(appearance, dark, trueBlack, scheme) { appearance.resolve(dark, trueBlack, scheme) }
    }

    private fun isDarkThemeEnabled(fernDesign: FernDesign, systemDarkTheme: Boolean): Boolean {
        return when (fernDesign.context().theme) {
            Theme.LIGHT -> false
            Theme.DARK -> true
            Theme.AMOLED_DARK -> true
            else -> systemDarkTheme
        }
    }

    private fun setupActivityForResultLaunchers() {
        createFileLauncher()

        openFileLauncher()
    }

    private fun createFileLauncher() {
        createFileLauncher = activityForResultLauncher(
            createIntent = { _, fileName ->
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    // Backups are ZIP files (or, with a password, opaque binary), exports CSV. No initial folder:
                    // the picker opens where the user last saved (EXTRA_INITIAL_URI takes a document URI).
                    type = when {
                        fileName.endsWith(".zip", ignoreCase = true) -> "application/zip"
                        fileName.endsWith(".fernbak", ignoreCase = true) -> "application/octet-stream"
                        else -> "text/csv"
                    }
                    putExtra(Intent.EXTRA_TITLE, fileName)
                }
            }
        ) { _, intent ->
            val cancelled = fernContext.onCreateFileCancelled
            fernContext.onCreateFileCancelled = null
            val uri = intent?.data
            if (uri != null) onFileCreated(uri) else cancelled?.invoke()
        }

        fernContext.createNewFile = { fileName, onFileCreatedCallback ->
            onFileCreated = onFileCreatedCallback

            createFileLauncher.launch(fileName)
        }
    }

    private fun openFileLauncher() {
        openFileLauncher = simpleActivityForResultLauncher(
            intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
        ) { _, intent ->
            intent?.data?.also {
                onFileOpened(it)
            }
        }

        fernContext.openFile = { onFileOpenedCallback ->
            onFileOpened = onFileOpenedCallback

            openFileLauncher.launch(Unit)
        }
    }

    override fun onResume() {
        super.onResume()
        // Respect "Remove animations" (animator duration scale = 0) in the legacy springs.
        MotionPreferences.reduceMotion = Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
        // In onResume, not onStart: the device-credential screen's result arrives in between, and it
        // must count as a fresh authentication. Compose draws nothing before this state is read.
        viewModel.onReturned(deviceSecure = hasLockScreen(this))
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.cancelPrompt = null // it holds this Activity
    }

    override fun onStop() {
        super.onStop()
        viewModel.onLeft(changingConfigurations = isChangingConfigurations)
    }

    // singleTask: widgets, shortcuts and the tile reach this instance instead of stacking another.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.onNewIntent(intent)
    }

    private fun setupAppLock() {
        biometricPrompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                // No CryptoObject: there is no secret to release, the lock only gates the UI (section 19).
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    viewModel.onAuthenticated()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    // The cancel we asked for (see cancelPrompt) must not end a newer request.
                    if (errorCode == BiometricPrompt.ERROR_CANCELED && viewModel.onCancelAcknowledged()) return
                    viewModel.onAuthenticationFailed()
                }
            }
        )
        viewModel.cancelPrompt = { biometricPrompt.cancelAuthentication() }
        applyWindowPrivacy()
        lifecycleScope.launch {
            sharedPrefs.changes().collect {
                applyWindowPrivacy()
                viewModel.onPreferenceChanged(it)
            }
        }
    }

    /**
     * SEC-03. "Hide in recent apps" uses the API 33 switch, which leaves screenshots alone; older
     * versions have only FLAG_SECURE, which also blocks screenshots. "Block screenshots" is
     * FLAG_SECURE. Compose dialogs and sheets inherit the flag (SecureFlagPolicy.Inherit).
     */
    private fun applyWindowPrivacy() {
        val hideInRecents = sharedPrefs.hideInRecents()
        val secure = sharedPrefs.getBoolean(SharedPrefs.BLOCK_SCREENSHOTS, false) ||
            hideInRecents && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!hideInRecents)
    }

    override fun authenticate(onAuthenticated: () -> Unit) {
        val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        // Fail closed: without a screen lock there is nothing to check, so nothing is unlocked or changed.
        val usable = BiometricManager.from(this).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
        if (!hasLockScreen(this) || !usable) {
            Toast.makeText(this, R.string.app_lock_needs_screen_lock, Toast.LENGTH_LONG).show()
            openSecuritySettings()
            return
        }
        // A prompt can't show from a stopped or finishing Activity, and only one request runs at a
        // time; then nothing is marked pending.
        val canShow = !isFinishing && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (!canShow || !viewModel.onAuthenticationStarted(onAuthenticated)) return
        try {
            showPrompt(authenticators)
        } catch (e: IllegalStateException) {
            Timber.w(e, "Couldn't show the authentication prompt")
            viewModel.onAuthenticationFailed()
        }
    }

    private fun showPrompt(authenticators: Int) {
        biometricPrompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.authentication_required))
                .setSubtitle(getString(R.string.authentication_required_description))
                // Weak biometrics or the screen lock: with no secret to release, a CryptoObject adds nothing.
                .setAllowedAuthenticators(authenticators)
                .setConfirmationRequired(false)
                .build()
        )
    }

    private fun openSecuritySettings() {
        try {
            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "No security settings screen")
        }
    }

    // Back that a screen declined with nowhere left to go: leave the app like the system would
    // (Android 12+ keeps the task's root activity alive in the background).
    // In-app back is handled by [NavigationRoot] through the predictive back dispatcher; while the
    // app is locked no handler is registered, so the system handles back itself.
    private fun leaveApp() {
        if (isTaskRoot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            moveTaskToBack(false)
        } else {
            finish()
        }
    }

    override fun openUrlInBrowser(url: String) {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" && uri.scheme != "http") {
            // Only web links are opened through this entry point.
            Timber.w("Refusing to open non-web URL: %s", url)
            return
        }
        val browserIntent = Intent(Intent.ACTION_VIEW, uri)
            .addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(browserIntent)
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "No app can open URL")
            copyToClipboard(label = url, text = url, showToast = false)
            lifecycleScope.launch { toaster.error(R.string.no_app_to_open_link, url) }
        }
    }

    override fun openUpiPayment(upiUri: String) {
        val uri = Uri.parse(upiUri)
        if (uri.scheme != "upi") {
            Timber.w("Refusing to open non-UPI payment URI")
            return
        }
        // Explicit user action; the UPI app shows the payee and asks for the amount and
        // confirmation. Launching it says nothing about whether a payment is made.
        val payIntent = Intent(Intent.ACTION_VIEW, uri)

        // Visible through the `upi` <queries> entry in the manifest.
        @Suppress("DEPRECATION")
        val upiApps = packageManager.queryIntentActivities(payIntent, 0)
        try {
            when {
                upiApps.isEmpty() -> throw ActivityNotFoundException("No UPI app installed")
                upiApps.size == 1 -> startActivity(payIntent)
                else -> startActivity(
                    Intent.createChooser(payIntent, getString(R.string.support_choose_upi_app))
                )
            }
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "No UPI app installed")
            val upiId = uri.getQueryParameter("pa").orEmpty()
            if (upiId.isNotBlank()) {
                copyToClipboard(label = upiId, text = upiId, showToast = false)
            }
            lifecycleScope.launch { toaster.error(R.string.support_no_upi_app) }
        }
    }

    override fun copyToClipboard(label: String, text: String) {
        copyToClipboard(label = label, text = text, showToast = true)
    }

    private fun copyToClipboard(label: String, text: String, showToast: Boolean) {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        // Android 13+ shows its own clipboard confirmation.
        if (showToast && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch {
                toaster.show(getString(R.string.copied_to_clipboard, text), Toast.LENGTH_SHORT)
            }
        }
    }

    override fun shareFernWallet() {
        val share = Intent.createChooser(
            Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(
                    Intent.EXTRA_TEXT,
                    getString(R.string.share_fern_wallet_message, Constants.URL_FERN_WALLET_REPO)
                )
                type = "text/plain"
            },
            null
        )
        startActivity(share)
    }

    @Suppress("SwallowedException")
    override fun openGooglePlayAppPage(appId: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$appId")))
        } catch (e: ActivityNotFoundException) {
            // No Play Store: fall back to the web page (safe, never crashes).
            openUrlInBrowser("https://play.google.com/store/apps/details?id=$appId")
        }
    }

    override fun shareCSVFile(fileUri: Uri) {
        val intent = Intent.createChooser(
            Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_STREAM, fileUri)
                type = "text/csv"
            },
            null
        )
        startActivity(intent)
    }

    override fun shareZipFile(fileUri: Uri, mimeType: String) {
        val intent = Intent.createChooser(
            Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_STREAM, fileUri)
                type = mimeType
            },
            null
        )
        startActivity(intent)
    }

    override val isDebug: Boolean
        get() = BuildConfig.DEBUG
    override val buildVersionName: String
        get() = BuildConfig.VERSION_NAME
    override val buildVersionCode: Int
        get() = BuildConfig.VERSION_CODE

    override val currentAppIcon: AppIcon
        get() = AppIcon.entries.firstOrNull { isAppIconEnabled(it) } ?: AppIcon.Default

    override fun setAppIcon(icon: AppIcon) {
        if (icon == currentAppIcon) return
        // Enable the new launcher entry before disabling the others so there is never
        // a moment without a launcher icon.
        setAppIconEnabled(icon, enabled = true)
        AppIcon.entries.filter { it != icon }.forEach { setAppIconEnabled(it, enabled = false) }
    }

    private fun isAppIconEnabled(icon: AppIcon): Boolean =
        when (packageManager.getComponentEnabledSetting(ComponentName(this, icon.aliasClassName))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.Default
            else -> false
        }

    private fun setAppIconEnabled(icon: AppIcon, enabled: Boolean) {
        packageManager.setComponentEnabledSetting(
            ComponentName(this, icon.aliasClassName),
            if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            },
            PackageManager.DONT_KILL_APP
        )
    }

    override fun <T> pinWidget(widget: Class<T>) {
        val appWidgetManager: AppWidgetManager = this.getSystemService(AppWidgetManager::class.java)
        val addTransactionWidget = ComponentName(this, widget)
        appWidgetManager.requestPinAppWidget(addTransactionWidget, null, null)
    }
}

@Composable
@Suppress("FunctionNaming") // composable
private fun WipeScreen(unfinished: Boolean, onRetry: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (unfinished) {
                Text(stringResource(R.string.wipe_unfinished), textAlign = TextAlign.Center)
                Button(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
            } else {
                CircularProgressIndicator()
                Text(stringResource(R.string.wipe_running))
            }
        }
    }
}

// Above every screen, so "Transaction deleted · Undo" stays after its screen closes. Only composed while the app is
// unlocked: the lock screen shows nothing from the wallet, and Toaster then falls back to system toasts.
@Composable
@Suppress("FunctionNaming") // composable
private fun NoticeOverlay(controller: NoticeController, toaster: Toaster) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        NoticeHost(controller = controller, requests = toaster.requests)
    }
}

@Composable
@Suppress("FunctionNaming") // composable
private fun ThemedBackdrop(color: Color, content: @Composable () -> Unit) {
    CenteredContentColumn(Modifier.background(color), content)
}
