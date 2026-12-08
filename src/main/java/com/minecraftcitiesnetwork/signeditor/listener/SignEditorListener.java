package com.minecraftcitiesnetwork.signeditor.listener;

import com.minecraftcitiesnetwork.signeditor.Permissions;
import com.minecraftcitiesnetwork.signeditor.edit.PaperSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.editor.EditorSessions;
import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.jetbrains.annotations.NotNull;

/** Gives the game's sign editor the plugin's formatting codes, history and feedback. */
public final class SignEditorListener implements Listener {

    /** What early handling of a sign change decided. */
    sealed interface Early {

        /** Not the submission of an editor session: the event is left alone. */
        record NotOurs() implements Early {
        }

        /**
         * A session's submission.
         *
         * @param lines the lines to write into the event
         */
        record Rewrite(@NotNull List<Component> lines) implements Early {
        }

        /** Handling the submission failed, so it must not be saved. */
        record Cancel() implements Early {
        }
    }

    private final EditorSessions sessions;
    private final SignActions actions;
    private final Predicate<SignChangeEvent> raisedByPlugin;

    /**
     * @param raisedByPlugin whether a sign change event is one the plugin's own edit pipeline raised; such an
     *                       event is never an editor submission
     */
    public SignEditorListener(@NotNull EditorSessions sessions, @NotNull SignActions actions,
                              @NotNull Predicate<SignChangeEvent> raisedByPlugin) {
        this.sessions = sessions;
        this.actions = actions;
        this.raisedByPlugin = raisedByPlugin;
    }

    // First, so every other plugin sees the opening as refused.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onOpenEarly(@NotNull PlayerOpenSignEvent event) {
        if (refusesOpening(event.getPlayer().getUniqueId(), PaperSignAccess.positionOf(event.getSign().getBlock()),
                event.getCause())) {
            event.setCancelled(true);
        }
    }

    // Monitor: the plugin acts on what the other plugins decided, and changes nothing here.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(@NotNull PlayerOpenSignEvent event) {
        opening(event.getPlayer().getUniqueId(),
                PaperSignAccess.signSide(event.getSign().getBlock(), event.getSide()), event.getCause(),
                event.getPlayer().hasPermission(Permissions.UI));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChangeEarly(@NotNull SignChangeEvent event) {
        if (this.raisedByPlugin.test(event)) {
            return;
        }
        List<String> texts = PaperSignAccess.linesOf(event).stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).toList();
        switch (submittedEarly(event.getPlayer().getUniqueId(),
                PaperSignAccess.signSide(event.getBlock(), event.getSide()), texts)) {
            case Early.NotOurs _ -> {
            }
            case Early.Rewrite(List<Component> lines) -> {
                for (int index = 0; index < lines.size(); index++) {
                    event.line(index, lines.get(index));
                }
            }
            case Early.Cancel _ -> event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangeLate(@NotNull SignChangeEvent event) {
        if (this.raisedByPlugin.test(event)) {
            return;
        }
        submittedLate(event.getPlayer().getUniqueId(), PaperSignAccess.signSide(event.getBlock(), event.getSide()),
                event.isCancelled(), PaperSignAccess.linesOf(event));
    }

    // Plain values from here down, so a test needs no event.

    /** A sign whose wax is only off for someone's editor session is waxed to everyone else's right-click. */
    boolean refusesOpening(@NotNull UUID player, @NotNull SignPosition position,
                           @NotNull PlayerOpenSignEvent.Cause cause) {
        return cause == PlayerOpenSignEvent.Cause.INTERACT && this.sessions.keepsClosed(player, position);
    }

    // The game decides when a right-click opens the editor; this only decides whether the plugin takes part.
    void opening(@NotNull UUID player, @NotNull SignSide side, @NotNull PlayerOpenSignEvent.Cause cause,
                 boolean mayUseEditor) {
        // Only a right-click on an existing sign. Placing a new sign stays plain game behaviour, and an
        // opening the plugin asked for already has its session.
        if (cause != PlayerOpenSignEvent.Cause.INTERACT || !mayUseEditor) {
            return;
        }
        try {
            this.sessions.startFromGame(player, side);
        } catch (RuntimeException ex) {
            this.actions.failed(player, "Could not start a sign editor session.", ex);
        }
    }

    @NotNull Early submittedEarly(@NotNull UUID player, @NotNull SignSide side, @NotNull List<String> texts) {
        try {
            return this.sessions.submitted(player, side, texts).<Early>map(Early.Rewrite::new)
                    .orElseGet(Early.NotOurs::new);
        } catch (RuntimeException ex) {
            this.actions.failed(player, "Could not convert a sign editor submission.", ex);
            return new Early.Cancel();
        }
    }

    void submittedLate(@NotNull UUID player, @NotNull SignSide side, boolean cancelled,
                       @NotNull List<Component> finalLines) {
        try {
            this.sessions.finish(player, side, cancelled, finalLines)
                    .ifPresent(result -> this.actions.reportSubmission(player, result));
        } catch (RuntimeException ex) {
            this.actions.failed(player, "Could not report a sign editor submission.", ex);
        }
    }
}
