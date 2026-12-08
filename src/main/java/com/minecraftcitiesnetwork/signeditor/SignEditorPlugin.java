package com.minecraftcitiesnetwork.signeditor;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.command.SignCommand;
import com.minecraftcitiesnetwork.signeditor.edit.PaperSignAccess;
import com.minecraftcitiesnetwork.signeditor.listener.PendingClickListener;
import com.minecraftcitiesnetwork.signeditor.listener.PlayerQuitListener;
import com.minecraftcitiesnetwork.signeditor.listener.SignEditorListener;
import com.minecraftcitiesnetwork.signeditor.message.MessageFiles;
import com.minecraftcitiesnetwork.signeditor.message.MessageReloader;
import com.minecraftcitiesnetwork.signeditor.target.PaperSignTargeter;
import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

/** Loads the messages, builds the plugin over the server, and registers the command, listeners and tasks. */
@SuppressWarnings("UnstableApiUsage")
public final class SignEditorPlugin extends JavaPlugin {

    private static final long SHUTDOWN_SECONDS = 10;

    private ExecutorService io;
    private SignActions actions;

    @Override
    public void onEnable() {
        Executor mainThread = getServer().getScheduler().getMainThreadExecutor(this);
        ClassLoader pluginClassLoader = getClass().getClassLoader();
        // The only background work is reading messages.yml on reload.
        this.io = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "SignEditor-io");
            thread.setContextClassLoader(pluginClassLoader);
            thread.setDaemon(true);
            return thread;
        });

        MessageContainer messages = new MessageContainer();
        MessageReloader reloader;
        try (InputStream bundled = getResource(MessageFiles.FILE_NAME)) {
            if (bundled == null) {
                throw new IOException("No bundled " + MessageFiles.FILE_NAME + " in the jar");
            }
            reloader = new MessageReloader(new MessageFiles(getDataPath(), bundled.readAllBytes()), messages,
                    this.io, mainThread, getLogger());
            // Synchronous: the plugin cannot run without its messages, and the server is still starting.
            reloader.loadNow();
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not load " + MessageFiles.FILE_NAME + "; disabling.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PaperSignAccess access = new PaperSignAccess(getServer(), getLogger());
        SignEditorWiring wiring = SignEditorWiring.over(access, new PaperSignTargeter(getServer()), messages,
                getServer()::getPlayer, getLogger());
        this.actions = wiring.actions();

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> event.registrar().register(
                SignCommand.create(this.actions, wiring.replies(), reloader::reload, mainThread,
                        getPluginMeta().getVersion(), getLogger()),
                SignCommand.DESCRIPTION, SignCommand.ALIASES));

        PluginManager plugins = getServer().getPluginManager();
        plugins.registerEvents(new PendingClickListener(this.actions), this);
        plugins.registerEvents(new SignEditorListener(wiring.sessions(), this.actions, access::raised), this);
        plugins.registerEvents(new PlayerQuitListener(this.actions), this);
        // No event says that the game has given up on an open sign editor, so it is asked every tick.
        getServer().getScheduler().runTaskTimer(this, this.actions::endOrphanedSessions, 1L, 1L);
    }

    @Override
    public void onDisable() {
        if (this.actions != null) {
            // Players get the real sign back and removed wax is restored before the plugin goes away.
            this.actions.endAll();
        }
        if (this.io == null) {
            return;
        }
        this.io.shutdownNow();
        try {
            if (!this.io.awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS)) {
                getLogger().severe("The message reload thread did not shut down in time.");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            getLogger().log(Level.SEVERE, "Interrupted while shutting the message reload thread down.", ex);
        }
    }
}
