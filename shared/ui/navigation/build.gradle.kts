plugins {
    id("ivy.feature")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.ivy.navigation"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.domain)
    implementation(projects.shared.ui.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(projects.shared.ui.testing)
}
