package com.minecraftcitiesnetwork.signeditor.message;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/**
 * The operator's messages.yml and the copy shipped in the jar. Nothing here ever writes to the operator's
 * file once it exists, because re-saving would strip their comments and reorder their keys.
 */
public final class MessageFiles {

    public static final String FILE_NAME = "messages.yml";

    private final Path dataFolder;
    private final byte[] bundled;
    // Parsed once: the shipped file cannot change while the server runs. Only ever read after that.
    private final ConfigurationNode bundledNode;

    /**
     * @param bundled the messages.yml shipped in the jar
     * @throws IOException when the shipped file does not parse
     */
    public MessageFiles(@NotNull Path dataFolder, byte @NotNull [] bundled) throws IOException {
        this.dataFolder = dataFolder;
        this.bundled = bundled.clone();
        this.bundledNode = loader().buildAndLoadString(new String(bundled, StandardCharsets.UTF_8));
    }

    /**
     * Writes {@code defaults/messages.yml}, so operators can diff it after an upgrade. Once per start is
     * enough: it only changes with the jar.
     */
    public void writeReference() throws IOException {
        Path reference = this.dataFolder.resolve("defaults").resolve(FILE_NAME);
        Files.createDirectories(reference.getParent());
        Files.write(reference, this.bundled);
    }

    /**
     * Reads the operator's file, creating it from the shipped one when it is absent.
     *
     * @return the operator's messages, with the shipped file filling the keys theirs lacks
     */
    public @NotNull ConfigurationNode load() throws IOException {
        Path live = this.dataFolder.resolve(FILE_NAME);
        if (Files.notExists(live)) {
            Files.createDirectories(this.dataFolder);
            Files.write(live, this.bundled);
        }
        ConfigurationNode operator = loader().path(live).build().load();
        // The operator's node is the receiver, so their wording wins and only missing keys are filled.
        operator.mergeFrom(this.bundledNode);
        return operator;
    }

    private static @NotNull YamlConfigurationLoader.Builder loader() {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK);
    }
}
