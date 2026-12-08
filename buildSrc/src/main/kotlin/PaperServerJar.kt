import groovy.json.JsonSlurper
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.HexFormat
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction

/**
 * Puts one exact Paper build in place as the live-test server.
 *
 * Plugwright 3.0.0 has no setting for the Paper build. Left to itself it fetched, for 26.3, an
 * early alpha whose chunk system crashes the server when a player joins and leaves in the same
 * moment, which a test suite does constantly. It keeps a server jar it finds beside a marker
 * file that names the same Minecraft version, so this task writes both, and plugwright keeps the
 * build named here. Gradle skips the task while the inputs and both files are unchanged.
 *
 * A stopgap: the marker file is plugwright's own detail, and the files sit in the directory its
 * provision task fills. Replace this task with plugwright's setting once it has one.
 */
abstract class PaperServerJar : DefaultTask() {

    @get:Input
    abstract val minecraftVersion: Property<String>

    @get:Input
    abstract val paperBuild: Property<String>

    /** The sha256 the downloaded jar must have, in lower-case hex. */
    @get:Input
    abstract val sha256: Property<String>

    @get:OutputFile
    abstract val serverJar: RegularFileProperty

    /** The file plugwright reads to learn which version the jar beside it is. */
    @get:OutputFile
    abstract val versionMarker: RegularFileProperty

    @TaskAction
    fun download() {
        val minecraft = minecraftVersion.get()
        val build = paperBuild.get()
        val described = JsonSlurper().parse(
            URI("https://fill.papermc.io/v3/projects/paper/versions/$minecraft/builds/$build").toURL()
        ) as Map<*, *>
        val url = ((described["downloads"] as Map<*, *>)["server:default"] as Map<*, *>)["url"] as String

        val fetched = temporaryDir.resolve("paper-$minecraft-$build.jar").toPath()
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(URI(url).toURL().openStream(), digest).use { input ->
            Files.copy(input, fetched, StandardCopyOption.REPLACE_EXISTING)
        }
        val actual = HexFormat.of().formatHex(digest.digest())
        if (actual != sha256.get()) {
            throw GradleException("Paper $minecraft build $build has sha256 $actual, not the expected ${sha256.get()}.")
        }

        val target = serverJar.get().asFile.toPath()
        Files.createDirectories(target.parent)
        Files.move(fetched, target, StandardCopyOption.REPLACE_EXISTING)
        versionMarker.get().asFile.writeText(minecraft)
    }
}
