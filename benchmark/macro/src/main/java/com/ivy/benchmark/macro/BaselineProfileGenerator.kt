package com.ivy.benchmark.macro

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.benchmark.macro.Journeys.launchHome
import com.ivy.benchmark.macro.Journeys.openAccount
import com.ivy.benchmark.macro.Journeys.saveTransaction
import com.ivy.benchmark.macro.Journeys.scrollHome
import com.ivy.benchmark.macro.Journeys.search
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Records the classes and methods of the journeys above. Run by the manual "Baseline profile" workflow. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate(): Unit = rule.collect(packageName = Journeys.packageName, includeInStartupProfile = true) {
        Journeys.seed() // after the compilation reset, which can empty the app
        launchHome()
        scrollHome()
        openAccount()
        search()
        saveTransaction()
    }
}
