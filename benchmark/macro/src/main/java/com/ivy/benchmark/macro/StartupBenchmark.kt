package com.ivy.benchmark.macro

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.benchmark.macro.Journeys.launchHome
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold start to the first frame (timeToInitialDisplayMs) and to the Home list drawn
 * (timeToFullDisplayMs, from `ReportDrawnWhen` in HomeTab), with and without the baseline profile.
 * "None" against "Partial" is the number that shows what the profile and its installer are worth.
 */
@OptIn(ExperimentalMetricApi::class)
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Before
    fun seed(): Unit = Journeys.seed()

    @Test
    fun coldWithoutProfile(): Unit = cold(CompilationMode.None())

    @Test
    fun coldWithProfile(): Unit = cold(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun cold(mode: CompilationMode): Unit = rule.measureRepeated(
        packageName = Journeys.packageName,
        metrics = listOf(StartupTimingMetric(), TraceSectionMetric("FernHomeReload", TraceSectionMetric.Mode.First)),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = { pressHome() },
    ) {
        launchHome()
    }

    private companion object {
        const val ITERATIONS = 10
    }
}
