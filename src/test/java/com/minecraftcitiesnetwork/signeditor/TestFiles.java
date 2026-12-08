package com.minecraftcitiesnetwork.signeditor;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.message.MessageFiles;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** The files shipped in the jar, read from the test classpath. */
public final class TestFiles {

    private TestFiles() {
    }

    public static byte @NotNull [] bundled(@NotNull String fileName) {
        try (InputStream stream = TestFiles.class.getResourceAsStream("/" + fileName)) {
            Assertions.assertNotNull(stream, fileName + " is not on the classpath");
            return stream.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static @NotNull ConfigurationNode bundledNode(@NotNull String fileName) {
        try {
            return YamlConfigurationLoader.builder()
                    .buildAndLoadString(new String(bundled(fileName), StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** The shipped messages.yml, loaded the way the plugin loads it. */
    public static @NotNull MessageContainer shippedMessages() {
        MessageContainer messages = new MessageContainer();
        messages.load(bundledNode(MessageFiles.FILE_NAME));
        return messages;
    }

    /** Every dotted message key in the shipped messages.yml, except {@code prefix}. */
    public static @NotNull List<String> shippedMessageKeys() {
        List<String> keys = new ArrayList<>();
        collectKeys(bundledNode(MessageFiles.FILE_NAME), keys);
        keys.remove("prefix");
        keys.sort(null);
        return keys;
    }

    /** The values of every {@code public static final String} a constants class declares. */
    public static @NotNull List<String> stringConstants(@NotNull Class<?> holder) {
        List<String> values = new ArrayList<>();
        for (Field field : holder.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                try {
                    values.add((String) field.get(null));
                } catch (IllegalAccessException ex) {
                    throw new AssertionError(ex);
                }
            }
        }
        Assertions.assertFalse(values.isEmpty(), "reflection found no constants in " + holder.getSimpleName());
        return values;
    }

    private static void collectKeys(@NotNull ConfigurationNode node, @NotNull List<String> keys) {
        if (!node.isMap()) {
            keys.add(Arrays.stream(node.path().array()).map(String::valueOf).collect(Collectors.joining(".")));
            return;
        }
        for (ConfigurationNode child : node.childrenMap().values()) {
            collectKeys(child, keys);
        }
    }
}
