plugins {
    id("fern.widget")
}

android {
    namespace = "com.fernwallet.widget.balance"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)
    implementation(projects.shared.domain)
    implementation(projects.shared.ui.core)
    implementation(projects.shared.ui.navigation)

    implementation(projects.temp.oldDesign)
    implementation(projects.widget.sharedBase)
    implementation(projects.temp.legacyCode)
}
