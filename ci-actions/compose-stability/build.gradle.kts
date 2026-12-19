plugins {
    id("fern.script")
    application
}

application {
    mainClass = "fern.automate.compose.stability.MainKt"
}

dependencies {
    implementation(projects.ciActions.base)
}
