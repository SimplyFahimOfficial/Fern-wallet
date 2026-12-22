plugins {
    id("fern.feature")
    id("fern.room")
    id("fern.integration.testing")
}

android {
    namespace = "com.fernwallet.data"
}

dependencies {
    implementation(projects.shared.base)
    api(projects.shared.data.model)

    api(libs.datastore)
    implementation(libs.androidx.work)
    implementation(libs.okhttp)

    testImplementation(projects.shared.data.modelTesting)
    androidTestImplementation(libs.bundles.integration.testing)
}
