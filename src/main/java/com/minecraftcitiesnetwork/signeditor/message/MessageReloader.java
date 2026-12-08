package com.minecraftcitiesnetwork.signeditor.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** Loads messages.yml into the message container, on enable and on reload. */
public final class MessageReloader {

    private final MessageFiles files;
    private final MessageContainer messages;
    private final Executor io;
    private final Executor mainThread;
    private final Logger logger;

    /**
     * @param io runs the file read
     * @param mainThread runs the swap
     */
    public MessageReloader(@NotNull MessageFiles files, @NotNull MessageContainer messages, @NotNull Executor io,
                           @NotNull Executor mainThread, @NotNull Logger logger) {
        this.files = files;
        this.messages = messages;
        this.io = io;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    /** Loads on the calling thread. For enable, when the plugin cannot run without its messages. */
    public void loadNow() throws IOException {
        this.files.writeReference();
        this.messages.load(this.files.load());
    }

    /**
     * Reads the file off the main thread and swaps the messages in on it. A file that does not parse leaves the
     * previous messages in force. The future never completes exceptionally.
     */
    public @NotNull CompletableFuture<ReloadResult> reload() {
        return CompletableFuture
                .supplyAsync(() -> {
                    try {
                        return this.files.load();
                    } catch (IOException ex) {
                        throw new UncheckedIOException(ex);
                    }
                }, this.io)
                .<ReloadResult>thenApplyAsync(node -> {
                    this.messages.load(node);
                    return new ReloadResult.Reloaded();
                }, this.mainThread)
                .exceptionally(ex -> {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    this.logger.log(Level.WARNING,
                            "Could not reload messages.yml; keeping the previous messages.", cause);
                    return new ReloadResult.Failed();
                });
    }
}
