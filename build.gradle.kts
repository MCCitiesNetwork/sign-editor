import me.drownek.plugwright.local.LocalMode

plugins {
    id("signeditor-conventions")
    id("signeditor-shared-relocation")
    alias(libs.plugins.run.paper)
    alias(libs.plugins.plugwright)
}

dependencies {
    compileOnly(libs.paper.api)
    implementation(libs.plugin.infrastructure)
    // plugin-infrastructure compiles against Configurate but does not bring it at run time.
    implementation(libs.configurate.yaml)
    // compileOnly is not on the test classpath; tests compile against Adventure types.
    testImplementation(libs.paper.api)
}

tasks {
    // The shaded jar takes the plain name, so the thin jar moves out of the way.
    jar {
        archiveClassifier = "unshaded"
    }

    shadowJar {
        archiveBaseName = "signeditor"
        archiveClassifier = ""
        mergeServiceFiles()
    }

    processResources {
        val projectVersion = version
        // Declared as an input so a version change re-expands the descriptor.
        inputs.property("version", projectVersion)
        filesMatching("paper-plugin.yml") {
            expand("version" to projectVersion)
        }
    }

    runServer {
        minecraftVersion(libs.versions.minecraft.get())
    }
}

/*
 * Live-server tests: a real Paper server with the built plugin installed, driven by bots.
 *
 *     ./gradlew plugwrightTest                     every spec
 *     ./gradlew plugwrightTest -PtestFiles=editor  one file
 *     ./gradlew plugwrightRunServerLocal           the server alone, to poke at
 *     ./gradlew plugwrightCleanLocal               wipe the server's data
 *
 * Never wired into test, check or build: it downloads a server and takes minutes.
 */
plugwright {
    testsDir.set(file("src/test/e2e"))

    environments {
        create("local", LocalMode) {
            minecraftVersion.set(libs.versions.minecraft.get())
            // Records agreement to the Minecraft EULA (https://aka.ms/MinecraftEULA).
            acceptEula.set(true)

            // Not the defaults (25565 and 25575): another project's test server, or a real one,
            // may be running on this machine, and two servers on one port fail in ways that
            // look like test failures.
            port.set(25865)
            rconPort.set(25875)

            downloadPlugins {
                // The bots speak 1.21.11, the newest protocol the bot library is tested on, and
                // the server is 26.3. These two let an older client join a newer server.
                url("https://hangarcdn.papermc.io/plugins/ViaVersion/ViaVersion/versions/5.12.2/PAPER/ViaVersion-5.12.2.jar")
                url("https://hangarcdn.papermc.io/plugins/ViaVersion/ViaBackwards/versions/5.12.2/PAPER/ViaBackwards-5.12.2.jar")
                // EssentialsX: see P-11 in CLAUDE.md.
                url("https://github.com/EssentialsX/Essentials/releases/download/2.22.0/EssentialsX-2.22.0.jar")
            }

            plugins {
                local("bots-1-21-11")
            }

            // Paper 26.3 turns the whitelist on in the server.properties it writes, and the bots
            // are strangers. Plugwright adds its own keys to this file and the server the rest.
            writeFiles {
                file("server.properties", "white-list=false\nenforce-whitelist=false\n")
                // With no sign type on, EssentialsX drops the sign handler the editor specs must face.
                file("plugins/Essentials/config.yml", "enabledSigns:\n  - disposal\nupdate-check: false\n")
            }
        }
    }
}

// The live tests run on the Paper build pinned in the version catalog: see PaperServerJar in buildSrc.
val liveTestRunDir = layout.projectDirectory.dir("src/test/e2e/generated/local/run")
val paperServerJar = tasks.register<PaperServerJar>("paperServerJar") {
    description = "Downloads the Paper build the live-server tests run on."
    minecraftVersion = libs.versions.minecraft
    paperBuild = libs.versions.plugwright.paper.build
    sha256 = libs.versions.plugwright.paper.sha256
    serverJar = liveTestRunDir.file("server.jar")
    versionMarker = liveTestRunDir.file(".minecraft-version")
    // Plugwright's clean keeps both files; running after it keeps that from being relied on.
    mustRunAfter(tasks.named { it == "plugwrightCleanLocal" })
}

// Plugwright registers its tasks late, so they are matched by name.
tasks.named { it == "plugwrightProvisionLocal" }.configureEach {
    dependsOn(paperServerJar)
}

// The configuration cache is on for the build; a run that includes one of these does without it.
tasks.named { it.startsWith("plugwright") }.configureEach {
    notCompatibleWithConfigurationCache("Plugwright 3.0.0 tasks hold the Gradle project.")
}
