// Compose UI tests of app screens, run on the JVM with Robolectric (no emulator needed). The one exception is
// src/androidTest: the accessibility checker does nothing under Robolectric, so it runs on the emulator job.
// Test-only: nothing here ships. Kept out of the feature modules because Paparazzi and
// Robolectric don't mix in one module.
plugins {
    org.jetbrains.kotlin.plugin.compose
    id("fern.module")
    id("fern.compose")
}

android {
    namespace = "com.fernwallet.uitests"
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    packaging {
        resources.excludes.add("META-INF/**")
    }
}

dependencies {
    constraints {
        // Robolectric's Bouncy Castle transitive dependency must stay on a patched release.
        add("testImplementation", "org.bouncycastle:bcprov-jdk18on:1.87") {
            because("Security floor for the test runtime; the older 1.80 release has critical advisories.")
        }
        add("androidTestImplementation", "com.google.guava:guava:33.8.0-android") {
            because("The accessibility checker brings guava 32, which has GHSA-xxph-c9ww-hj94.")
        }
        add("androidTestImplementation", "org.jsoup:jsoup:1.23.2") {
            because("The accessibility checker brings jsoup, which has GHSA-65r4-943x-97jj before 1.23.2.")
        }
    }

    testImplementation(projects.feature.accounts)
    testImplementation(projects.feature.balance)
    testImplementation(projects.feature.creditCards)
    testImplementation(projects.feature.budgets)
    testImplementation(projects.feature.home)
    testImplementation(projects.feature.loans)
    testImplementation(projects.feature.main)
    testImplementation(projects.feature.piechart)
    testImplementation(projects.feature.reports)
    testImplementation(projects.feature.settings)
    testImplementation(projects.widget.addTransaction)
    testImplementation(projects.widget.balance)
    testImplementation(projects.shared.base)
    testImplementation(projects.shared.data.core)
    testImplementation(projects.shared.domain)
    testImplementation(projects.shared.ui.core)
    testImplementation(projects.shared.ui.navigation)
    testImplementation(projects.temp.legacyCode)
    testImplementation(projects.temp.oldDesign)

    testImplementation(libs.bundles.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.bundles.room) // Room on Robolectric for rollback tests
    testImplementation(libs.androidx.work.testing) // "Delete all data" cancels pending work
    testImplementation(libs.bundles.glance) // renders the balance widget to RemoteViews
    testImplementation(libs.datastore)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(projects.feature.balance)
    androidTestImplementation(projects.feature.main)
    androidTestImplementation(projects.feature.piechart)
    androidTestImplementation(projects.shared.base)
    androidTestImplementation(projects.shared.data.core)
    androidTestImplementation(projects.shared.domain)
    androidTestImplementation(projects.shared.ui.core)
    androidTestImplementation(projects.temp.legacyCode)
    androidTestImplementation(projects.temp.oldDesign)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.compose.ui.test.junit4.accessibility)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext)
}

tasks.withType<Test>().configureEach {
    // Robolectric downloads its Android jars under the home folder (~/.m2 and a lock file there);
    // ROBOLECTRIC_DEPS_DIR moves both where home isn't writable (sandboxes). CI needs nothing.
    System.getenv("ROBOLECTRIC_DEPS_DIR")?.let { dir ->
        systemProperty("maven.repo.local", "$dir/repository")
        systemProperty("user.home", dir)
    }
}
