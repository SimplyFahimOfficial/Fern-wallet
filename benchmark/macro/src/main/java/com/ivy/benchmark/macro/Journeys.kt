package com.ivy.benchmark.macro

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
    private const val SEED_URI = "content://com.ivy.benchmark.seed"
    private const val ADD_TRANSACTION = "com.fernwallet.app.intent.action.ADD_TRANSACTION"
    private const val TYPE_EXTRA = "add_transaction_type_extra"
    private const val FLINGS = 3
    private const val MAX_BACKS = 2
    private const val BACK_WAIT_MS = 2_000L
    private const val POLL_MS = 250L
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
     * has accounts) and checks that it is today's. Call it from the setup block, not the measured
     * one: it starts the app's process, and it must run after the compilation reset, which
     * reinstalls the app (and so empties it) on unrooted devices below Android 14.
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
            "The wallet was seeded on $seededOn, not on $campaignDay (provider said: ${output.trim()}). " +
                "Uninstall the benchmark app ($packageName) so the run starts from the reference wallet."
        }
    }

    private val campaignDay: String by lazy { LocalDate.now(ZoneOffset.UTC).toString() }

    /** Trace-section metrics; the sections are recorded from Android 10, so older devices get none. */
    fun sections(mode: TraceSectionMetric.Mode, vararg names: String): List<Metric> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) names.map { TraceSectionMetric(it, mode) } else emptyList()

    fun MacrobenchmarkScope.launchHome() {
        pressHome()
        startActivityAndWait()
        waitForHome()
    }

    private fun MacrobenchmarkScope.waitForHome() {
        // After the first launch the Accounts tab may still be selected: go back to Home.
        device.findObject(By.desc("Home"))?.click()
        check(device.wait(Until.hasObject(By.text(HOME_GREETING)), TIMEOUT_MS)) { "Home didn't show '$HOME_GREETING'" }
    }

    fun MacrobenchmarkScope.scrollHome() {
        val list = find(By.scrollable(true), "a scrollable list on Home")
        list.setGestureMargin(device.displayWidth / GESTURE_MARGIN_DIVISOR) // stay clear of the system gesture edges
        repeat(FLINGS) { list.fling(Direction.DOWN) }
        repeat(FLINGS) { list.fling(Direction.UP) }
        device.waitForIdle()
    }

    fun MacrobenchmarkScope.openAccount() {
        find(By.desc("Accounts"), "the Accounts tab").click()
        find(By.textContains(FIRST_ACCOUNT), "the account card '$FIRST_ACCOUNT'").click()
        device.waitForIdle()
        device.pressBack()
        check(device.wait(Until.hasObject(By.textContains(FIRST_ACCOUNT)), TIMEOUT_MS)) {
            "Back from the account didn't return to the Accounts tab"
        }
        device.findObject(By.desc("Home"))?.click()
    }

    fun MacrobenchmarkScope.search() {
        // The hub's chevron is "Quick access" while closed; it may still be open from the last run.
        device.findObject(By.desc("Quick access"))?.click()
        find(By.text("Search transactions..."), "the search entry").click()
        find(By.clazz("android.widget.EditText"), "the search field").text = SEARCH_WORD
        waitForSearchResult()
        backToHome()
    }

    // A result row is a Compose node with the row's merged text, so match part of the text, and not
    // the field, which holds the word too. The search has finished when one is on screen.
    private fun MacrobenchmarkScope.waitForSearchResult() {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        while (device.findObjects(By.textContains(SEARCH_WORD)).none { it.className != "android.widget.EditText" }) {
            check(SystemClock.uptimeMillis() < deadline) { "No search result for '$SEARCH_WORD'" }
            device.waitForIdle(POLL_MS)
        }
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
