// Macrobenchmarks and baseline profile generator (PERF-07). They run against the benchmarkRelease
// build of :app on a physical device (docs/PERFORMANCE.md); nothing here runs in normal CI.
plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
}

android {
    namespace = "com.ivy.benchmark.macro"
    compileSdk = libs.versions.compile.sdk.get().toInt()
    targetProjectPath = ":app"

    defaultConfig {
        // Macrobenchmark needs 23+; generating a baseline profile needs 28+ (rooted) or 33+.
        minSdk = libs.versions.min.sdk.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
    constraints {
        implementation(libs.wire.runtime) { because("GHSA-9rm7-3qhh-h2mc in the 6.4.0 that the benchmark libraries bring") }
    }

    implementation(libs.androidx.benchmark.macro)
    implementation(libs.androidx.test.ext)
    implementation(libs.androidx.test.runner)
}
