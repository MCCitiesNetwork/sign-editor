package com.minecraftcitiesnetwork.signeditor.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.TestFiles;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MessageKeysTest {

    @Test
    void everyDeclaredKeyIsPresentInTheShippedFile() {
        MessageContainer messages = TestFiles.shippedMessages();
        for (String key : TestFiles.stringConstants(MessageKeys.class)) {
            Assertions.assertNotEquals(key, messages.miniMessageFormattedFor(key),
                    "MessageKeys declares '" + key + "' but messages.yml has no such key");
        }
    }

    @Test
    void everyShippedKeyHasADeclaredConstant() {
        Set<String> declared = new HashSet<>(TestFiles.stringConstants(MessageKeys.class));
        for (String key : TestFiles.shippedMessageKeys()) {
            Assertions.assertTrue(declared.contains(key),
                    "messages.yml defines '" + key + "' but MessageKeys has no constant for it");
        }
    }

    @Test
    void theShippedFileHasAPrefix() {
        Assertions.assertNotEquals("prefix", TestFiles.shippedMessages().miniMessageFormattedFor("prefix"));
    }
}
