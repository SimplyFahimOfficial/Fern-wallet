// Microbenchmarks of the hot data and ledger paths (PERF-07), on the same reference wallet as the
// macrobenchmarks. Run on a device: ./gradlew :benchmark:micro:connectedAndroidTest (docs/PERFORMANCE.md).
plugins {
    id("com.android.library")
    id("androidx.benchmark")
}

val sdkLevel = libs.versions.compile.sdk.get().toInt()
val sdkMinor = libs.versions.compile.api.minor.get().toInt()

android {
    namespace = "com.fernwallet.benchmark.micro"
    compileSdk {
        version = release(sdkLevel) { minorApiLevel = sdkMinor }
    }

    defaultConfig {
        minSdk = libs.versions.min.sdk.get().toInt()
        testInstrumentationRunner = "androidx.benchmark.junit4.AndroidBenchmarkRunner"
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
        androidTestImplementation(libs.wire.runtime)
    }

    // Test-only: nothing of this module is part of any APK.
    androidTestImplementation(projects.benchmark.seed)
    androidTestImplementation(projects.shared.base)
    androidTestImplementation(projects.shared.data.core)
    androidTestImplementation(projects.temp.legacyCode)
    androidTestImplementation(libs.bundles.arrow)
    androidTestImplementation(libs.bundles.kotlin)
    androidTestImplementation(libs.bundles.room)
    androidTestImplementation(libs.androidx.benchmark.micro)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.runner)
}
