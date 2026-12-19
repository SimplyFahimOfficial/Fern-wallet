plugins {
    id("fern.script")
    application
}

application {
    mainClass = "fern.automate.issue.MainKt"
}

dependencies {
    implementation(projects.ciActions.base)
}
