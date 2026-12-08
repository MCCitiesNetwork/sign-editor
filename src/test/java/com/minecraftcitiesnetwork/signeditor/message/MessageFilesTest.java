package com.minecraftcitiesnetwork.signeditor.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.TestFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessageFilesTest {

    @TempDir
    Path dataFolder;

    private static final byte[] BUNDLED = TestFiles.bundled(MessageFiles.FILE_NAME);

    @Test
    void theFirstLoadWritesTheLiveFileAndTheReferenceCopyIsWrittenOnRequest() throws IOException {
        MessageFiles files = new MessageFiles(this.dataFolder, BUNDLED);
        files.writeReference();
        files.load();

        Assertions.assertArrayEquals(BUNDLED, Files.readAllBytes(this.dataFolder.resolve(MessageFiles.FILE_NAME)));
        Assertions.assertArrayEquals(BUNDLED, Files.readAllBytes(this.dataFolder.resolve("defaults").resolve(MessageFiles.FILE_NAME)));
    }

    @Test
    void anOperatorsWordingWinsAndAKeyTheyOmitUsesTheShippedWording() throws IOException {
        Files.writeString(this.dataFolder.resolve(MessageFiles.FILE_NAME), "edit:\n  unchanged: '<red>Nope</red>'\n");
        MessageContainer messages = new MessageContainer();

        messages.load(new MessageFiles(this.dataFolder, BUNDLED).load());

        Assertions.assertEquals("<red>Nope</red>", messages.miniMessageFormattedFor(MessageKeys.EDIT_UNCHANGED));
        Assertions.assertEquals(TestFiles.shippedMessages().miniMessageFormattedFor(MessageKeys.EDIT_FORBIDDEN),
                messages.miniMessageFormattedFor(MessageKeys.EDIT_FORBIDDEN));
    }

    @Test
    void anExistingOperatorFileIsNeverRewritten() throws IOException {
        String theirs = "# my notes\nedit:\n  unchanged: '<red>Nope</red>'\n";
        Files.writeString(this.dataFolder.resolve(MessageFiles.FILE_NAME), theirs);

        new MessageFiles(this.dataFolder, BUNDLED).load();

        Assertions.assertEquals(theirs, Files.readString(this.dataFolder.resolve(MessageFiles.FILE_NAME)));
    }

    @Test
    void aBrokenOperatorFileFailsTheLoad() throws IOException {
        Files.writeString(this.dataFolder.resolve(MessageFiles.FILE_NAME), "edit: [unclosed\n");

        Assertions.assertThrows(IOException.class, () -> new MessageFiles(this.dataFolder, BUNDLED).load());
    }

    @Test
    void loadingDoesNotWriteTheReferenceCopy() throws IOException {
        new MessageFiles(this.dataFolder, BUNDLED).load();

        Assertions.assertTrue(Files.notExists(this.dataFolder.resolve("defaults")));
    }

    @Test
    void aLiveFileThatWasDeletedIsWrittenAgainOnTheNextLoad() throws IOException {
        MessageFiles files = new MessageFiles(this.dataFolder, BUNDLED);
        files.load();
        Files.delete(this.dataFolder.resolve(MessageFiles.FILE_NAME));

        files.load();

        Assertions.assertArrayEquals(BUNDLED, Files.readAllBytes(this.dataFolder.resolve(MessageFiles.FILE_NAME)));
    }

    @Test
    void aShippedFileThatDoesNotParseIsRejectedAtOnce() {
        Assertions.assertThrows(IOException.class,
                () -> new MessageFiles(this.dataFolder, "edit: [unclosed\n".getBytes(StandardCharsets.UTF_8)));
    }
}
