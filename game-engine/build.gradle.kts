val nettyVersion: String by project

dependencies {
    implementation(project(":network-engine"))
    implementation(project(":game-db"))
    implementation(project(":utilities"))
    implementation("io.netty:netty-buffer:$nettyVersion")
    implementation("com.xenomachina:kotlin-argparser:2.0.7")
    testImplementation("io.netty:netty-transport:$nettyVersion")
}