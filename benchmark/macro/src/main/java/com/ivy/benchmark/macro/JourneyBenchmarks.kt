package com.ivy.benchmark.macro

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
import com.ivy.benchmark.macro.Journeys.launchHome
import com.ivy.benchmark.macro.Journeys.openAccount
import com.ivy.benchmark.macro.Journeys.saveTransaction
import com.ivy.benchmark.macro.Journeys.scrollHome
import com.ivy.benchmark.macro.Journeys.search
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Frame timing of the daily journeys on the seeded wallet, with the baseline profile installed. */
@OptIn(ExperimentalMetricApi::class)
@RunWith(AndroidJUnit4::class)
class JourneyBenchmarks {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Before
    fun seed(): Unit = Journeys.seed()

    @Test
    fun scrollHome(): Unit = journey(listOf(FrameTimingMetric())) { scrollHome() }

    @Test
    fun openAccount(): Unit = journey(listOf(FrameTimingMetric())) { openAccount() }

    @Test
    fun search(): Unit = journey(listOf(FrameTimingMetric(), section("FernSearch"))) { search() }

    @Test
    fun saveTransaction(): Unit =
        journey(listOf(FrameTimingMetric(), section("FernSaveTransaction"))) { saveTransaction() }

    private fun section(name: String): Metric = TraceSectionMetric(name, TraceSectionMetric.Mode.Sum)

    private fun journey(metrics: List<Metric>, block: MacrobenchmarkScope.() -> Unit): Unit = rule.measureRepeated(
        packageName = Journeys.packageName,
        metrics = metrics,
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = { launchHome() },
        measureBlock = block,
    )

    private companion object {
        const val ITERATIONS = 5
    }
}
