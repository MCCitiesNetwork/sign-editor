package com.minecraftcitiesnetwork.signeditor.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.TestFiles;
import com.minecraftcitiesnetwork.signeditor.TestLogs;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MessageReloaderTest {

    @TempDir
    Path dataFolder;

    private final MessageContainer messages = new MessageContainer();
    private final List<String> threadsUsed = new ArrayList<>();
    private final List<LogRecord> logged = new ArrayList<>();
    private MessageReloader reloader;

    @BeforeEach
    void createTheReloader() throws IOException {
        Executor io = task -> {
            this.threadsUsed.add("io");
            task.run();
        };
        Executor mainThread = task -> {
            this.threadsUsed.add("main");
            task.run();
        };
        this.reloader = new MessageReloader(
                new MessageFiles(this.dataFolder, TestFiles.bundled(MessageFiles.FILE_NAME)), this.messages, io,
                mainThread, TestLogs.recordingInto(this.logged));
    }

    private void operatorWrites(String yaml) throws IOException {
        Files.writeString(this.dataFolder.resolve(MessageFiles.FILE_NAME), yaml);
    }

    @Test
    void loadNowPutsTheShippedMessagesInForce() throws IOException {
        this.reloader.loadNow();

        Assertions.assertEquals(TestFiles.shippedMessages().miniMessageFormattedFor(MessageKeys.RELOAD_SUCCESS),
                this.messages.miniMessageFormattedFor(MessageKeys.RELOAD_SUCCESS));
        Assertions.assertTrue(this.threadsUsed.isEmpty());
    }

    @Test
    void loadNowFailsOnABrokenFile() throws IOException {
        operatorWrites("edit: [unclosed\n");

        Assertions.assertThrows(IOException.class, () -> this.reloader.loadNow());
    }

    @Test
    void aReloadReadsOffTheMainThreadAndSwapsOnIt() throws IOException {
        this.reloader.loadNow();
        operatorWrites("edit:\n  unchanged: '<red>Changed wording</red>'\n");

        ReloadResult result = this.reloader.reload().join();

        Assertions.assertInstanceOf(ReloadResult.Reloaded.class, result);
        Assertions.assertEquals("<red>Changed wording</red>", this.messages.miniMessageFormattedFor(MessageKeys.EDIT_UNCHANGED));
        Assertions.assertEquals(List.of("io", "main"), this.threadsUsed);
    }

    @Test
    void aBrokenFileKeepsThePreviousMessagesAndLogsTheCause() throws IOException {
        operatorWrites("edit:\n  unchanged: '<red>First wording</red>'\n");
        this.reloader.loadNow();
        operatorWrites("edit: [unclosed\n");

        ReloadResult result = this.reloader.reload().join();

        Assertions.assertInstanceOf(ReloadResult.Failed.class, result);
        Assertions.assertEquals("<red>First wording</red>", this.messages.miniMessageFormattedFor(MessageKeys.EDIT_UNCHANGED));
        Assertions.assertEquals(1, this.logged.size());
        Assertions.assertEquals(Level.WARNING, this.logged.getFirst().getLevel());
        Assertions.assertNotNull(this.logged.getFirst().getThrown());
    }

    @Test
    void aReloadNeverRewritesTheOperatorsFile() throws IOException {
        String theirs = "# mine\nedit:\n  unchanged: '<red>Mine</red>'\n";
        operatorWrites(theirs);

        this.reloader.reload().join();

        Assertions.assertEquals(theirs, Files.readString(this.dataFolder.resolve(MessageFiles.FILE_NAME)));
    }
}
