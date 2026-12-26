import java.lang.module.ModuleDescriptor.Version as ModuleVersion

// Top-level build file where you can add configuration options common to all sub-projects/modules.

// Security floors for the build classpath of the root project, which subprojects inherit
// (see gradle/libs.versions.toml). Plugins are declared below so their dependencies resolve here.
buildscript {
    dependencies {
        classpath(platform(libs.build.classpath.jackson.bom))
        constraints {
            libs.bundles.security.floors.get().forEach { classpath(it) }
        }
    }
}

plugins {
    // Run with:
    // ./gradlew detekt // Simple report in the console
    // ./gradlew detektFormat // To check with enabled auto-correction
    id("fern.detekt")
    id("com.jraska.module.graph.assertion")

    alias(libs.plugins.gradleWrapperUpgrade)

    alias(libs.plugins.koverPlugin)

    // Applied in :app; declared here so it is loaded with the constraints above.
    alias(libs.plugins.cyclonedx) apply false
}

// ARCH-04: the design system lives in :shared:ui:core. Modules that no longer use the old design system
// or the legacy code can't start using them again; the rest leave this list as they migrate.
moduleGraphAssert {
    restricted = arrayOf(
        ":feature:(attributions|disclaimer|features|releases) -X> :temp:.*",
        ":shared:.* -X> :temp:.*",
        ":widget:(add-transaction|shared-base) -X> :temp:.*",
    )
}

// The same floors for every configuration in every module. None of these is on :app's release classpath today, but the
// rule would apply there too. A resolution rule, not constraints: a second constraint on Guava conflicts with the
// variant constraint in fern.paparazzi. It only ever raises a version.
val securityFloors = libs.bundles.security.floors.get().associate { "${it.module}" to "${it.versionConstraint}" }
allprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val floor = securityFloors["${requested.group}:${requested.name}"] ?: return@eachDependency
            // Empty and range versions don't parse and are left alone: whatever supplies the number is checked itself.
            val asked = runCatching { ModuleVersion.parse(requested.version.orEmpty()) }.getOrNull()
            if (asked != null && asked < ModuleVersion.parse(floor)) useVersion(floor)
        }
    }
}

subprojects {
    apply(plugin = "org.jetbrains.kotlinx.kover")
    kover {
        reports {
            filters {
                excludes {
                    classes(
                        "*Activity",
                        "*Activity\$*",
                        "*.BuildConfig",
                        "dagger.hilt.*",
                        "hilt_aggregated_deps.*",
                        "*.Hilt_*"
                    )
                    annotatedBy("@Composable")
                }
            }
        }
    }
}

wrapperUpgrade {
    gradle {
        create("fernWallet") {
            repo.set("SimplyFahimOfficial/Fern-wallet")
            baseBranch.set("main")
        }
    }
}
