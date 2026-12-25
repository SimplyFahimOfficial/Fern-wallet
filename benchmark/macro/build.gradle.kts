// Macrobenchmarks and baseline profile generator (PERF-07). They run against the benchmarkRelease
// build of :app on a physical device (docs/PERFORMANCE.md); nothing here runs in normal CI.
plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
}

val sdkLevel = libs.versions.compile.sdk.get().toInt()
val sdkMinor = libs.versions.compile.api.minor.get().toInt()

android {
    namespace = "com.fernwallet.benchmark.macro"
    compileSdk {
        version = release(sdkLevel) { minorApiLevel = sdkMinor }
    }
    targetProjectPath = ":app"

    defaultConfig {
        // Macrobenchmark needs 23+; generating a baseline profile needs 28+ (rooted) or 33+.
        minSdk = libs.versions.min.sdk.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The baseline profile workflow runs on an emulator, whose timings the library refuses to measure. Passing
        // this as -Pandroid.testInstrumentationRunnerArguments.* instead replaced the arguments the baseline profile
        // plugin adds (targetAppId, which tests to run), so every test ran and failed. A profile records which code
        // runs, not how long it takes, so the refusal doesn't matter there. Never set it for a real measurement.
        if (providers.gradleProperty("fern.benchmark.emulator").isPresent) {
            testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
        }
        // :app has the distribution flavors play and foss with identical code; benchmarks run the foss one.
        missingDimensionStrategy("distribution", "foss")
    }

    val javaVersion = libs.versions.jvm.target.get()
    compileOptions {
        sourceCompatibility = JavaVersion.valueOf("VERSION_$javaVersion")
        targetCompatibility = JavaVersion.valueOf("VERSION_$javaVersion")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget(libs.versions.jvm.target.get()))
    }
}

dependencies {
    // Wire 6.4.0, which the benchmark libraries bring, has GHSA-9rm7-3qhh-h2mc.
    constraints {
        implementation(libs.wire.runtime)
    }

    implementation(libs.androidx.benchmark.macro)
    implementation(libs.androidx.test.ext)
    implementation(libs.androidx.test.runner)
}
