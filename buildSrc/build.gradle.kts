plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
    gradlePluginPortal()
}

dependencies {
    // Puts Shadow on every build script's classpath, so the project applies it without a version.
    implementation(libs.shadow.gradle.plugin)
}
