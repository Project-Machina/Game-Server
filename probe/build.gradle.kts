plugins {
    application
}

application {
    mainClass.set("com.server.engine.probe.ProbeKt")
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
    standardInput = System.`in`
}
