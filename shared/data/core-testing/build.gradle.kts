plugins {
    id("fern.feature")
    id("fern.room")
}

android {
    namespace = "com.fernwallet.data.testing"
}

dependencies {
    implementation(projects.shared.data.core)
}
