plugins {
    id("fern.widget")
}

android {
    namespace = "com.fernwallet.widget"
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.domain)
}
