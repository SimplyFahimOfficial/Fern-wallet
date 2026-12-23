plugins {
    id("fern.feature")
}

android {
    namespace = "com.fernwallet.ui"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)
    implementation(projects.shared.domain)
    implementation(libs.haze)
    implementation(libs.haze.glass)
}