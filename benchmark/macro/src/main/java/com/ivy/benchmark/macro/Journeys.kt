package com.ivy.benchmark.macro

import android.content.Intent
import android.net.Uri
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

/**
 * The user journeys that are measured and that the baseline profile is generated from. They use
 * only text, content descriptions and scrollability, which the app exposes without any test hooks.
 *
 * Written against the code, not run on a device yet (docs/PERFORMANCE.md, "Limitations"): when a
 * selector stops matching, the failure names it. The strings are those of the English resources
 * and of `BenchmarkSeed` (`BenchmarkSeedTest` pins them).
 */
object Journeys {
    private const val TIMEOUT_MS = 15_000L
    private const val SEED_AUTHORITY = "content://com.ivy.benchmark.seed"
    private const val ADD_TRANSACTION = "com.fernwallet.app.intent.action.ADD_TRANSACTION"
    private const val TYPE_EXTRA = "add_transaction_type_extra"
    private const val FLINGS = 3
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
     * Fills the freshly installed benchmark build with the reference wallet (once; it refuses to
     * touch a wallet that has accounts). Call before the measurement starts, not inside it: this
     * starts the app's process.
     */
    fun seed() {
        val resolver = InstrumentationRegistry.getInstrumentation().context.contentResolver
        checkNotNull(resolver.call(Uri.parse(SEED_AUTHORITY), "seed", null, null)) {
            "No seed provider: is this the benchmark build of the app?"
        }
    }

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
        device.waitForIdle()
        device.pressBack()
        check(device.wait(Until.hasObject(By.text(HOME_GREETING)), TIMEOUT_MS)) {
            "Back from the search didn't return to Home"
        }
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
