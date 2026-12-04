plugins {
    application
}

application {
    mainClass.set("com.server.engine.application.Application")
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}

dependencies {
    implementation(project(":utilities"))
    implementation(project(":network-engine"))
    implementation(project(":game-engine"))
    implementation(project(":game-db"))
    testImplementation(project(":probe"))
}