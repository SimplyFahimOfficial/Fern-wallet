plugins {
    id("fern.module")
    org.jetbrains.kotlin.plugin.compose
}

android {
    // Compose
    buildFeatures {
        compose = true
    }
}

dependencies {
    // Glance resolves its own Compose dependencies; the BOM keeps them on the app's version.
    val composeBom = platform(libs.compose.bom)
    listOf("implementation", "testImplementation", "androidTestImplementation").forEach { add(it, composeBom) }
    implementation(libs.bundles.glance)
    implementation(libs.bundles.activity)
}
