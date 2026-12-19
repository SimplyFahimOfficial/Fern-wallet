plugins {
    id("fern.script")
    application
}

application {
    mainClass = "fern.automate.issue.create.MainKt"
}

dependencies {
    implementation(projects.ciActions.base)
}
