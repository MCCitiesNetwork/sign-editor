package com.minecraftcitiesnetwork.signeditor.listener;

import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import java.util.UUID;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/** Forgets a player's pending action, editor session, clipboard and history when they leave. */
public final class PlayerQuitListener implements Listener {

    private final SignActions actions;

    public PlayerQuitListener(@NotNull SignActions actions) {
        this.actions = actions;
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        forget(event.getPlayer().getUniqueId());
    }

    // Takes a plain UUID so a test needs no Player.
    void forget(@NotNull UUID player) {
        this.actions.forget(player);
    }
}
