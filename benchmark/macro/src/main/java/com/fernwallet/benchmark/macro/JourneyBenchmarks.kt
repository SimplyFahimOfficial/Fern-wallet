package com.fernwallet.benchmark.macro

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.benchmark.macro.Journeys.launchHome
import com.fernwallet.benchmark.macro.Journeys.openAccount
import com.fernwallet.benchmark.macro.Journeys.saveTransaction
import com.fernwallet.benchmark.macro.Journeys.scrollHome
import com.fernwallet.benchmark.macro.Journeys.search
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Frame timing of the daily journeys on the seeded wallet, with the baseline profile installed. */
@OptIn(ExperimentalMetricApi::class)
@RunWith(AndroidJUnit4::class)
class JourneyBenchmarks {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun scrollHome(): Unit = journey(listOf(FrameTimingMetric())) { scrollHome() }

    @Test
    fun openAccount(): Unit = journey(listOf(FrameTimingMetric())) { openAccount() }

    @Test
    fun search(): Unit = journey(listOf(FrameTimingMetric()) + sections("FernSearch")) { search() }

    @Test
    fun saveTransaction(): Unit =
        journey(listOf(FrameTimingMetric()) + sections("FernSaveTransaction")) { saveTransaction() }

    private fun sections(vararg names: String): List<Metric> = Journeys.sections(TraceSectionMetric.Mode.Sum, *names)

    private fun journey(metrics: List<Metric>, block: MacrobenchmarkScope.() -> Unit): Unit = rule.measureRepeated(
        packageName = Journeys.packageName,
        metrics = metrics,
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            Journeys.seed() // after the compilation reset, which can empty the app
            launchHome()
        },
        measureBlock = block,
    )

    private companion object {
        const val ITERATIONS = 5
    }
}
