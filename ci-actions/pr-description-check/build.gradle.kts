plugins {
    id("fern.script")
    application
}

application {
    mainClass = "fern.automate.pr.MainKt"
}

dependencies {
    implementation(projects.ciActions.base)
}
