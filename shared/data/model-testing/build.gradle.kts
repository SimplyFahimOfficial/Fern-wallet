plugins {
    id("fern.feature")
}

android {
    namespace = "com.fernwallet.data.model.testing"
}

dependencies {
    implementation(projects.shared.data.model)

    implementation(libs.bundles.testing)
}