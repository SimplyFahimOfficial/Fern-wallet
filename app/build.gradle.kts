plugins {
    id("com.android.application")
    org.jetbrains.kotlin.plugin.compose
    id("dagger.hilt.android.plugin")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("io.gitlab.arturbosch.detekt")
    alias(libs.plugins.cyclonedx)
    id("androidx.baselineprofile")
}

val sdkLevel = libs.versions.compile.sdk.get().toInt()
val sdkMinor = libs.versions.compile.api.minor.get().toInt()

android {
    // Fern Wallet's own identity (docs/Package-Identity.md). Kotlin sources live in `com.fernwallet.*`
    // packages; only the generated R/BuildConfig use this app namespace.
    namespace = "com.fernwallet.app"
    compileSdk {
        version = release(sdkLevel) { minorApiLevel = sdkMinor }
    }

    defaultConfig {
        applicationId = "dev.fern.wallet"
        minSdk = libs.versions.min.sdk.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()
        versionName = libs.versions.version.name.get()
        versionCode = libs.versions.version.code.get().toInt()
    }

    androidResources {
        generateLocaleConfig = true
    }

    // The two distribution channels (docs/STORE_DISTRIBUTION.md). Same code, same applicationId, same release
    // signing config and the same permissions (INTERNET only for the one-time logo import). `play` is the bundle
    // uploaded to Google Play; `foss` is the APK of GitHub and F-Droid and may never contain a proprietary Google
    // library (guarded below). Play-only code, if it is ever needed, goes into src/play. What a user can update in
    // place is decided by the signing certificate of the installed copy, not by the flavor: STORE_DISTRIBUTION.md,
    // "Updating between channels".
    flavorDimensions += "distribution"
    productFlavors {
        create("play") { dimension = "distribution" }
        create("foss") { dimension = "distribution" }
    }

    // Brand logos are trademarks: the F-Droid recipe deletes this folder, and those builds show the neutral drawables
    // of the same names from shared/ui/core. Every other build has the logos (app resources win over a library's).
    sourceSets.getByName("main").res.directories.add("src/brandLogos/res")

    dependenciesInfo {
        // Google Play reads the bundle's dependency block; an opaque encrypted blob inside every APK is not
        // acceptable for F-Droid and tells nobody anything the SBOM does not.
        includeInApk = false
        includeInBundle = true
    }

    signingConfigs {
        getByName("debug") {
            // Debug keystore only (local/debug builds, never published). Not a real secret, but
            // kept out of source anyway; falls back to the shared debug password so no setup is
            // needed. Override via -PdebugKeystorePassword or the DEBUG_KEYSTORE_PASSWORD env var.
            val debugKeystorePassword = (findProperty("debugKeystorePassword") as String?)
                ?: System.getenv("DEBUG_KEYSTORE_PASSWORD")
                ?: "IVY7834!DEbug"
            storeFile = file("../debug.jks")
            storePassword = debugKeystorePassword
            keyAlias = "debug"
            keyPassword = debugKeystorePassword
        }

        // Release signing comes only from the environment (CI secrets). The keystore path
        // defaults to ../sign.jks, which is git-ignored and never committed.
        create("release") {
            storeFile = file(System.getenv("SIGNING_STORE_FILE") ?: "../sign.jks")
            storePassword = System.getenv("SIGNING_STORE_PASSWORD")
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")
            keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )

            isDebuggable = false
            isDefault = false

            // Signed only when the signing secrets are set. A source build without them (F-Droid, a contributor)
            // produces an unsigned APK instead of failing; release.yml rejects any artifact not signed with the release
            // key. Secrets set but no keystore is a mistake, not a request for an unsigned build: it stops here.
            if (System.getenv("SIGNING_STORE_PASSWORD") != null) {
                val keystore = signingConfigs.getByName("release").storeFile
                if (keystore == null || !keystore.isFile) {
                    throw GradleException(
                        "SIGNING_STORE_PASSWORD is set but the release keystore '$keystore' does not exist. " +
                            "Point SIGNING_STORE_FILE at it, or unset SIGNING_STORE_PASSWORD for an unsigned build."
                    )
                }
                signingConfig = signingConfigs.getByName("release")
            }

            resValue("string", "app_name", "Fern Wallet")
        }

        debug {
            isMinifyEnabled = false
            isShrinkResources = false

            isDebuggable = true
            isDefault = true

            signingConfig = signingConfigs.getByName("debug")

            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "Fern Wallet Debug")
        }

        create("demo") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )

            matchingFallbacks.add("release")

            isDebuggable = false
            isDefault = false

            // Demo builds are signed with the public debug key: never distribute them as releases.
            signingConfig = signingConfigs.getByName("debug")

            applicationIdSuffix = ".demo"
            resValue("string", "app_name", "Fern Wallet Demo")
        }
    }

    // The baseline profile plugin adds these two copies of `release`. They only exist to be
    // benchmarked on a developer's device, so they get their own application ID (their data never
    // mixes with a real wallet), the public debug key (never publishable) and the seed provider in
    // src/benchmark. release.yml builds `release` only, and check_apk_policy.py fails a release APK
    // that contains the provider.
    val benchmarkTypes = setOf("benchmarkRelease", "nonMinifiedRelease")
    // Same lazy hook for the seed data: the configurations appear when the plugin adds the types. They belong to
    // the build type, so they apply to the variants of every flavor (fossBenchmarkRelease, fossNonMinifiedRelease);
    // CI compiles both, and the seed is on no release, play or debug classpath (docs/PERFORMANCE.md).
    configurations.matching { it.name in benchmarkTypes.map { type -> "${type}Implementation" } }.configureEach {
        dependencies.add(project.dependencies.create(project(":benchmark:seed")))
    }

    val javaVersion = libs.versions.jvm.target.get()
    compileOptions {
        sourceCompatibility = JavaVersion.valueOf("VERSION_$javaVersion")
        targetCompatibility = JavaVersion.valueOf("VERSION_$javaVersion")
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true // Robolectric runs the real app for HiltWorkersTest
    }

    lint {
        disable += "ComposeViewModelInjection"
        // Security checks are errors, so the CI lint gate blocks a new occurrence anywhere in the
        // app or its modules (checkDependencies). None of these is reported or baselined today.
        error += setOf(
            "AddJavascriptInterface", "SetJavaScriptEnabled", "TrustAllX509TrustManager",
            "BadHostnameVerifier", "AllowAllHostnameVerifier", "SSLCertificateSocketFactoryGetInsecure",
            "SSLCertificateSocketFactoryCreateSocket", "InsecureBaseConfiguration", "AcceptsUserCertificates",
            "UnsafeIntentLaunch", "UnsafeImplicitIntentLaunch", "MutableImplicitPendingIntent",
            "UnspecifiedRegisterReceiverFlag", "ExportedContentProvider", "WorldReadableFiles",
            "WorldWriteableFiles", "SetWorldReadable", "SetWorldWritable", "HardcodedDebugMode",
            "PackagedPrivateKey", "SecureRandom", "GetInstance", "UnsafeDynamicallyLoadedCode",
            "UnsafeNativeCodeLocation", "UseCheckPermission", "SignatureOrSystemPermissions",
        )
        checkDependencies = true
        abortOnError = false
        checkReleaseBuilds = false
        htmlReport = true
        htmlOutput = file("${project.rootDir}/build/reports/lint/lint.html")
        xmlReport = true
        xmlOutput = file("${project.rootDir}/build/reports/lint/lint.xml")
        baseline = file("lint-baseline.xml")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget(libs.versions.jvm.target.get()))
    }
}

// Runs after the baseline profile plugin has created the two types as copies of `release`, so these
// settings win over the copy (which would otherwise use the release signing config).
androidComponents {
    // The play flavor exists to produce the Play bundle: no debug-key, demo, benchmark or profile variants of it.
    beforeVariants(selector().withFlavor("distribution" to "play")) { variant ->
        if (variant.buildType in setOf("demo", "benchmarkRelease", "nonMinifiedRelease")) variant.enable = false
    }
    finalizeDsl { extension ->
        extension.buildTypes.matching { it.name in setOf("benchmarkRelease", "nonMinifiedRelease") }.configureEach {
            applicationIdSuffix = ".benchmark"
            signingConfig = extension.signingConfigs.getByName("debug")
        }
        extension.sourceSets.matching { it.name in setOf("benchmarkRelease", "nonMinifiedRelease") }.configureEach {
            kotlin.directories.add("src/benchmark/kotlin")
            manifest.srcFile("src/benchmark/AndroidManifest.xml")
        }
    }
}

// Profiles are generated by the manual "Baseline profile" workflow (docs/PERFORMANCE.md), never
// during a normal build, and committed under src/main/generated/baselineProfiles.
baselineProfile {
    automaticGenerationDuringBuild = false
    saveInSrc = true
    mergeIntoMain = true
    // Benchmark-only code that the journeys run (the seeding) is not part of a release.
    filter {
        exclude("com.fernwallet.benchmark.**")
        exclude("com.fernwallet.wallet.benchmark.**")
    }
}

composeCompiler {
    // Types that are immutable but that the compiler can't know about (see the file for why each is safe).
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_compiler_config.conf"))
}

// A release built without the signing secrets is unsigned, and its file name says so (app-foss-release-unsigned.apk).
// Say it once, when such a build runs, so that nobody takes it for a signed one. Not on every Gradle invocation.
tasks.matching { it.name.matches(Regex("(assemble|bundle)(Foss|Play)Release")) }.configureEach {
    // Read here, not from a script property: the configuration cache can't store a task that captures the script.
    val signed = System.getenv("SIGNING_STORE_PASSWORD") != null
    doFirst {
        if (!signed) {
            logger.warn("Release signing is not configured (SIGNING_STORE_PASSWORD is not set): the build is UNSIGNED.")
        }
    }
}

// With product flavors AGP stops creating the <task><BuildType> aggregates for :app, so `./gradlew testDebugUnitTest`
// and `lintRelease` (CI, CONTRIBUTING.md) would silently skip the app. These bring the names back.
tasks.register("testDebugUnitTest") {
    group = "verification"
    description = "Unit tests of the debug build of both flavors."
    dependsOn("testFossDebugUnitTest", "testPlayDebugUnitTest")
}
// shortcut: lints foss only. The flavors share every source file and both lint runs would write the same
// report (lint.xmlOutput); lint the play variant too (own report path) once src/play holds code.
tasks.register("lintRelease") {
    group = "verification"
    description = "Android lint of the release build (foss; play has no code of its own)."
    dependsOn("lintFossRelease")
}

// The foss flavor must stay free of proprietary Google libraries (F-Droid, SUP-02): fail the build the moment one
// reaches its classpath, whoever adds it. The check runs whenever the classpath is resolved.
val proprietaryGroups = listOf("com.google.android.gms", "com.google.android.play", "com.google.firebase")
configurations.matching { it.name.startsWith("foss") && it.name.endsWith("RuntimeClasspath") }.configureEach {
    incoming.afterResolve {
        val found = resolutionResult.allComponents
            .mapNotNull { it.moduleVersion }
            .filter { module -> proprietaryGroups.any { module.group.startsWith(it) } }
        check(found.isEmpty()) {
            "The foss flavor must not contain proprietary Google libraries, but $name has: " +
                found.joinToString { "${it.group}:${it.name}" }
        }
    }
}

// SBOM of exactly what ships in the release APK (foss) and AAB (play): `./gradlew :app:cyclonedxDirectBom`
// writes app/build/reports/cyclonedx-direct/bom.json. Used by .github/workflows/security.yml
// (vulnerability scan) and release.yml (attached to the GitHub release).
tasks.named<org.cyclonedx.gradle.CyclonedxDirectTask>("cyclonedxDirectBom") {
    includeConfigs = listOf("fossReleaseRuntimeClasspath", "playReleaseRuntimeClasspath")
    projectType = org.cyclonedx.model.Component.Type.APPLICATION
}

// Keep Hilt's Kotlin metadata reader in sync with our Kotlin compiler (see fern.hilt.gradle.kts).
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") {
            useVersion(libs.versions.kotlin.asProvider().get())
            because("Must be able to read metadata produced by our Kotlin compiler")
        }
    }
}

dependencies {
    implementation(projects.feature.attributions)
    implementation(projects.feature.balance)
    implementation(projects.feature.budgets)
    implementation(projects.feature.categories)
    implementation(projects.feature.creditCards)
    implementation(projects.feature.disclaimer)
    implementation(projects.feature.editTransaction)
    implementation(projects.feature.exchangeRates)
    implementation(projects.feature.features)
    implementation(projects.feature.home)
    implementation(projects.feature.importData)
    implementation(projects.feature.loans)
    implementation(projects.feature.main)
    implementation(projects.feature.onboarding)
    implementation(projects.feature.piechart)
    implementation(projects.feature.plannedPayments)
    implementation(projects.feature.releases)
    implementation(projects.feature.reports)
    implementation(projects.feature.search)
    implementation(projects.feature.settings)
    implementation(projects.feature.transactions)
    implementation(projects.shared.base)
    implementation(projects.shared.data.core)
    implementation(projects.shared.domain)
    implementation(projects.shared.ui.core)
    implementation(projects.shared.ui.navigation)
    implementation(projects.temp.legacyCode)
    implementation(projects.temp.oldDesign)
    implementation(projects.widget.addTransaction)
    implementation(projects.widget.balance)

    implementation(libs.bundles.kotlin)
    implementation(libs.bundles.kotlin.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.bundles.arrow)
    val composeBom = platform(libs.compose.bom)
    listOf("implementation", "debugImplementation", "testImplementation", "androidTestImplementation")
        .forEach { add(it, composeBom) }
    implementation(libs.bundles.compose)
    debugImplementation(libs.compose.tooling) // previews only; keeps PreviewActivity out of release
    implementation(libs.bundles.activity)
    implementation(libs.datastore)
    implementation(libs.androidx.biometrics)

    implementation(libs.bundles.hilt)
    implementation(libs.material)
    ksp(libs.hilt.compiler)
    ksp(libs.hilt.androidx.compiler)

    implementation(libs.bundles.room)
    ksp(libs.room.compiler)

    implementation(libs.timber)
    implementation(libs.androidx.work)
    // Explicit so the startup provider keeps installing baseline profiles (PERF-01).
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.splashscreen)
    // Frame jank logging for developers: debug builds only, never release (no telemetry).
    debugImplementation(libs.androidx.metrics.performance)

    baselineProfile(projects.benchmark.macro)

    testImplementation(libs.bundles.testing)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext)

    lintChecks(libs.slack.lint.compose)
}
