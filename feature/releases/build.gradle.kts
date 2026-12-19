plugins {
    id("fern.feature")
}

android {
    namespace = "com.fernwallet.releases"
}

// The Releases screen shows the repository's CHANGELOG.md, bundled at build time: Fern never
// fetches release notes. One source of truth, so the app can't show a stale copy.
abstract class BundleChangelog : DefaultTask() {
    @get:InputFile
    abstract val changelog: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        changelog.get().asFile.copyTo(output.file(CHANGELOG_ASSET).get().asFile, overwrite = true)
    }

    companion object {
        const val CHANGELOG_ASSET = "CHANGELOG.md"
    }
}

val bundleChangelog = tasks.register<BundleChangelog>("bundleChangelog") {
    changelog.set(rootProject.layout.projectDirectory.file("CHANGELOG.md"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleChangelog, BundleChangelog::output)
    }
}

dependencies {
    implementation(projects.shared.base)
    implementation(projects.shared.ui.core)
    implementation(projects.shared.ui.navigation)
}
