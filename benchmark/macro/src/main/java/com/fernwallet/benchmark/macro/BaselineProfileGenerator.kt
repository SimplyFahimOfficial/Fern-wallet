package com.fernwallet.benchmark.macro

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.benchmark.macro.Journeys.launchHome
import com.fernwallet.benchmark.macro.Journeys.openAccount
import com.fernwallet.benchmark.macro.Journeys.saveTransaction
import com.fernwallet.benchmark.macro.Journeys.scrollHome
import com.fernwallet.benchmark.macro.Journeys.search
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records the baseline profile, as AndroidX recommends, in two collections: launch alone, which is also
 * the startup profile (`startup-prof.txt`, used to lay out the dex files), and the other journeys, which
 * only go into the baseline profile (`baseline-prof.txt` holds both). Run by the manual "Baseline
 * profile" workflow.
 *
 * The wallet is seeded before each collection, not inside it, so the import isn't recorded (least of
 * all in the startup profile). That is only safe where the collection doesn't reinstall the app, which
 * it does on unrooted devices below Android 14: generate on Android 14 or newer, or on a rooted device.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup(): Unit = rule.collect(
        packageName = Journeys.packageName,
        includeInStartupProfile = true,
        profileBlock = { launchHome(strict = false) },
    )

    @Test
    fun journeys(): Unit = rule.collect(
        packageName = Journeys.packageName,
        includeInStartupProfile = false,
        profileBlock = {
            launchHome(strict = false)
            scrollHome()
            openAccount()
            search(strict = false)
            saveTransaction()
        },
    )

    @Before
    fun seed(): Unit = Journeys.seed()
}
