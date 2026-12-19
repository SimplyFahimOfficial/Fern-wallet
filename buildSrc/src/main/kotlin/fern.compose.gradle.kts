plugins {
    org.jetbrains.kotlin.plugin.compose
    id("fern.module")
    id("app.cash.molecule")
}

android {
    // Compose
    buildFeatures {
        compose = true
    }

    lint {
        disable += "MissingTranslation"
        disable += "ComposeViewModelInjection"
        abortOnError = false
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
    // Immutable types the compiler can't know about (see the file for why each is safe).
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_compiler_config.conf"))
}

dependencies {
    // One BOM for main, debug and test classpaths, so no Compose artifact carries its own version.
    val composeBom = platform(libs.compose.bom)
    listOf("implementation", "debugImplementation", "testImplementation", "androidTestImplementation")
        .forEach { add(it, composeBom) }

    implementation(libs.bundles.compose)
    debugImplementation(libs.compose.tooling) // previews only; keeps PreviewActivity out of release

    lintChecks(libs.slack.lint.compose)
}
