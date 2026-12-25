package com.fernwallet.benchmark.macro

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import java.time.LocalDate
import java.time.ZoneOffset
import androidx.test.uiautomator.Until

/**
 * The user journeys that are measured and that the baseline profile is generated from. They use
 * only text, content descriptions and scrollability, which the app exposes without any test hooks.
 *
 * Written against the code, not run on a device yet (docs/PERFORMANCE.md, "Limitations"): when a
 * selector stops matching, the failure names it. The strings are those of the English resources
 * and of `BenchmarkSeed` (`BenchmarkSeedTest` pins them).
 */
@OptIn(ExperimentalMetricApi::class)
object Journeys {
    private const val TIMEOUT_MS = 15_000L
    private const val SEED_URI = "content://com.fernwallet.benchmark.seed"
    private const val ADD_TRANSACTION = "com.fernwallet.app.intent.action.ADD_TRANSACTION"
    private const val TYPE_EXTRA = "add_transaction_type_extra"
    private const val FLINGS = 3
    private const val FLING_ATTEMPTS = 2
    private const val BAR_ATTEMPTS = 6
    private const val MAX_BACKS = 2
    private const val BACK_WAIT_MS = 2_000L
    private const val POLL_MS = 250L
    private const val STABLE_POLLS = 3
    private const val EDIT_TEXT = "android.widget.EditText"
    private const val GESTURE_MARGIN_DIVISOR = 5

    // BenchmarkSeed.WALLET_NAME: Home greets the seeded wallet's name.
    private const val HOME_GREETING = "Hi Benchmark"

    // BenchmarkSeed.accountName(0) and SEARCH_WORD.
    private const val FIRST_ACCOUNT = "Benchmark Account 01"
    private const val SEARCH_WORD = "Coffee"

    /** The app id of the benchmark build, passed in by the Baseline Profile Gradle plugin. */
    val packageName: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId")
            ?: error("Run through Gradle (targetAppId is set by the baselineprofile plugin)")

    /**
     * Fills the benchmark build with the reference wallet (once; it refuses to touch a wallet that
     * has accounts) and checks that it is today's. Call it from the setup block of a benchmark, not
     * the measured one (it starts the app's process, and must run after the compilation reset, which
     * reinstalls the app on unrooted devices below Android 14). The profile generator calls it before
     * `collect`, so the import isn't recorded; that needs Android 14 or newer, or a rooted device.
     */
    fun seed() {
        // As the shell: the provider answers nobody else. Prints "Result: Bundle[{benchmark_seeded_on=2026-12-08}]".
        val output = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            .executeShellCommand("content call --uri $SEED_URI --method seed")
        // BenchmarkSeedProvider.SEEDED_ON
        val seededOn = Regex("benchmark_seeded_on=([0-9-]+)").find(output)?.groupValues?.get(1)
        // The wallet's dates are relative to the day it was seeded; an older one isn't the reference
        // wallet. The day is taken once, so a campaign that runs past midnight keeps its wallet.
        check(seededOn == campaignDay) {
            // The shell's error output isn't forwarded, so an empty answer is the usual sign of a missing provider.
            "The wallet was seeded on $seededOn, not on $campaignDay (provider said: '${output.trim()}'). " +
                "If that is empty, the benchmark build ($packageName) isn't installed. Otherwise uninstall it " +
                "so the run starts from the reference wallet."
        }
    }

    private val campaignDay: String by lazy { LocalDate.now(ZoneOffset.UTC).toString() }

    /** Trace-section metrics; the sections are recorded from Android 10, so older devices get none. */
    fun sections(mode: TraceSectionMetric.Mode, vararg names: String): List<Metric> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) names.map { TraceSectionMetric(it, mode) } else emptyList()

    /**
     * [strict] is for measurements: the journey fails when the screen never settles, since a number taken while
     * it still changes means little. A profile only records which code runs, so its generator launches with
     * `strict = false` and goes on after the wait (a slow emulator may never show a still screen in [TIMEOUT_MS]).
     */
    fun MacrobenchmarkScope.launchHome(strict: Boolean = true) {
        pressHome()
        startActivityAndWait()
        waitForHome()
        // The greeting shows before Home has loaded its list; wait until the screen stops changing.
        waitUntilStable(strict)
    }

    private fun MacrobenchmarkScope.waitForHome() {
        // After the first launch the Accounts tab may still be selected: go back to Home.
        device.findObject(By.desc("Home"))?.click()
        check(device.wait(Until.hasObject(By.text(HOME_GREETING)), TIMEOUT_MS)) { "Home didn't show '$HOME_GREETING'" }
    }

    fun MacrobenchmarkScope.scrollHome() {
        find(By.scrollable(true), "a scrollable list on Home") // fails with a name when there is none
        repeat(FLINGS) { fling(Direction.DOWN) }
        repeat(FLINGS) { fling(Direction.UP) }
        device.waitForIdle()
    }

    // Home redraws while it settles, so a list found a moment ago can be stale: look it up again, once more if needed.
    private fun MacrobenchmarkScope.fling(direction: Direction) {
        repeat(FLING_ATTEMPTS) {
            val list = checkNotNull(device.findObject(By.scrollable(true))) { "No scrollable list to fling" }
            list.setGestureMargin(device.displayWidth / GESTURE_MARGIN_DIVISOR) // clear of the system gesture edges
            try {
                list.fling(direction)
                return
            } catch (e: StaleObjectException) {
                // the list was replaced under us: the next attempt finds the new one
            }
        }
        error("The list went stale on every one of $FLING_ATTEMPTS attempts")
    }

    // The floating bar hides while Home is read down and comes back on a scroll up or at the top.
    private fun MacrobenchmarkScope.showBar() {
        repeat(BAR_ATTEMPTS) {
            if (device.hasObject(By.desc("Accounts"))) return
            fling(Direction.UP)
            device.waitForIdle()
        }
    }

    fun MacrobenchmarkScope.openAccount() {
        showBar()
        find(By.desc("Accounts"), "the Accounts tab").click()
        find(By.textContains(FIRST_ACCOUNT), "the account card '$FIRST_ACCOUNT'").click()
        device.waitForIdle()
        device.pressBack()
        check(device.wait(Until.hasObject(By.textContains(FIRST_ACCOUNT)), TIMEOUT_MS)) {
            "Back from the account didn't return to the Accounts tab"
        }
        device.findObject(By.desc("Home"))?.click()
    }

    fun MacrobenchmarkScope.search(strict: Boolean = true) {
        // The hub's chevron is "Quick access" while closed; it may still be open from the last run.
        device.findObject(By.desc("Quick access"))?.click()
        find(By.text("Search transactions..."), "the search entry").click()
        val before = waitUntilStable(strict) // the unfiltered list, once it has loaded
        find(By.clazz(EDIT_TEXT), "the search field").text = SEARCH_WORD
        waitForSearchResult(before)
        backToHome()
    }

    // The search has finished when what is clickable in the app has changed from the unfiltered list,
    // has stopped changing, and shows a match. The empty-state message isn't clickable, so it doesn't
    // count; the keyboard is another package; the field and any badges in a row don't matter.
    private fun MacrobenchmarkScope.waitForSearchResult(before: List<String>) {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        var previous: List<String>? = null
        while (true) {
            val now = clickableTexts()
            if (now != before && now == previous && now.any { it.contains(SEARCH_WORD) }) return
            check(SystemClock.uptimeMillis() < deadline) { "The search for '$SEARCH_WORD' never showed a result" }
            previous = now
            // Not waitForIdle: it returns at once and would spin inside the measured block.
            SystemClock.sleep(POLL_MS)
        }
    }

    // The text of everything clickable in the app: a cheap fingerprint of what is on screen.
    private fun MacrobenchmarkScope.clickableTexts(): List<String> = try {
        device.findObjects(By.pkg(packageName).clickable(true))
            .filter { it.className != EDIT_TEXT }
            .mapNotNull { it.text }
    } catch (e: StaleObjectException) {
        emptyList() // the list scrolled or reloaded while it was read: try again at the next poll
    }

    /** Returns when a non-empty fingerprint has been the same for [STABLE_POLLS] polls, and that fingerprint. */
    private fun MacrobenchmarkScope.waitUntilStable(strict: Boolean = true): List<String> {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        var latest = clickableTexts()
        var same = 0
        while (same < STABLE_POLLS || latest.isEmpty()) { // empty: nothing has loaded yet
            if (!strict && SystemClock.uptimeMillis() >= deadline) return latest
            check(SystemClock.uptimeMillis() < deadline) { "The screen never stopped changing" }
            SystemClock.sleep(POLL_MS)
            val now = clickableTexts()
            same = if (now == latest) same + 1 else 0
            latest = now
        }
        return latest
    }

    // The first Back may only close the keyboard that the search field opened.
    private fun MacrobenchmarkScope.backToHome() {
        repeat(MAX_BACKS) {
            device.pressBack()
            if (device.wait(Until.hasObject(By.text(HOME_GREETING)), BACK_WAIT_MS)) return
        }
        error("Back didn't return to Home")
    }

    /** Adds one expense: amount 12, no category, through the app's own "add transaction" entry point. */
    fun MacrobenchmarkScope.saveTransaction() {
        val intent = Intent(ADD_TRANSACTION).setPackage(packageName).putExtra(TYPE_EXTRA, "EXPENSE")
        startActivityAndWait(intent)
        find(By.text("1").clickable(true), "keypad key 1").click()
        find(By.text("2").clickable(true), "keypad key 2").click()
        find(By.text("Enter"), "the Enter button").click()
        find(By.text("Skip"), "Skip in the category picker").click()
        find(By.text("Add"), "the Add button").click()
        check(device.wait(Until.hasObject(By.text(HOME_GREETING)), TIMEOUT_MS)) { "Saving didn't return to Home" }
    }

    private fun MacrobenchmarkScope.find(selector: BySelector, what: String): UiObject2 =
        checkNotNull(device.wait(Until.findObject(selector), TIMEOUT_MS)) { "Couldn't find $what" }
}
