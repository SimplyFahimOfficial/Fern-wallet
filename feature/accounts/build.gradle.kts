plugins {
    id("fern.feature")
}

android {
    namespace = "com.fernwallet.accounts"
}

dependencies {
    implementation(projects.feature.creditCards)
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)
    implementation(projects.shared.domain)
    implementation(projects.shared.ui.core)
    implementation(projects.shared.ui.navigation)
    implementation(projects.temp.legacyCode)
    implementation(projects.temp.oldDesign)

    testImplementation(projects.shared.ui.testing)
}
