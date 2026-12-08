plugins {
    id("com.gradleup.shadow")
}

// Every bundled package, transitive ones included, moves under one prefix, so another plugin that
// ships a different version of the same library cannot clash.
tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    enableAutoRelocation = true
    relocationPrefix = "com.minecraftcitiesnetwork.signeditor.libraries"
}
