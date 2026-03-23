plugins {
    java
    alias(libs.plugins.paperweight.userdev)
}

group = "xyz.oogway"
version = "1.0.0-EXAMPLE"

repositories {
    gradlePluginPortal()
    mavenCentral()
    mavenLocal()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {

    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)

    paperweightDevelopmentBundle(libs.paper.dev.bundle)
}