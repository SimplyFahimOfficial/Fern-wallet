plugins {
    id("fern.feature")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.fernwallet.navigation"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.domain)
    implementation(projects.shared.ui.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(projects.shared.ui.testing)
}
