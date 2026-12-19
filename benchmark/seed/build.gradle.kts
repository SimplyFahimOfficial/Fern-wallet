// Deterministic synthetic wallet for benchmarks (PERF-07). Never real data. Only the benchmark
// build types of :app and the :benchmark:micro tests depend on it, so it never reaches a release APK.
plugins {
    id("fern.kotlin-android")
}

android {
    namespace = "com.fernwallet.benchmark.seed"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)

    testImplementation(libs.kotlinx.serialization.json)
}
