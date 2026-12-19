package com.fernwallet.benchmark.macro

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMacrobenchmarkApi
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.benchmark.macro.Journeys.launchHome
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cold start to the first frame (timeToInitialDisplayMs) and to the Home list drawn
 * (timeToFullDisplayMs, from `ReportDrawnWhen` in HomeTab), with and without the baseline profile.
 * "None" against "Partial" is the number that shows what the profile and its installer are worth.
 */
@OptIn(ExperimentalMetricApi::class, ExperimentalMacrobenchmarkApi::class)
@RunWith(AndroidJUnit4::class)
class StartupBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun coldWithoutProfile(): Unit = cold(CompilationMode.None())

    /** The app as installed: whatever the device compiled itself, plus what the profile installer did. */
    @Test
    fun coldAsInstalled(): Unit = cold(CompilationMode.Ignore())

    @Test
    fun coldWithProfile(): Unit = cold(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun cold(mode: CompilationMode): Unit = rule.measureRepeated(
        packageName = Journeys.packageName,
        metrics = listOf(StartupTimingMetric()) + Journeys.sections(TraceSectionMetric.Mode.First, "FernHomeReload"),
        compilationMode = mode,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            Journeys.seed() // after the compilation reset, which can empty the app
            pressHome()
        },
    ) {
        launchHome()
    }

    private companion object {
        const val ITERATIONS = 10
    }
}
