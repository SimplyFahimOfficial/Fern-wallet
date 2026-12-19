plugins {
    id("fern.feature")
}

android {
    namespace = "com.fernwallet.design"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.ui.core)

    implementation(projects.shared.domain)
}