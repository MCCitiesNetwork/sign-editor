package com.minecraftcitiesnetwork.signeditor.target;

import com.minecraftcitiesnetwork.signeditor.clipboard.Clipboards;
import com.minecraftcitiesnetwork.signeditor.edit.EditRequest;
import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.edit.SignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignEditService;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.editor.EditorSessions;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import com.minecraftcitiesnetwork.signeditor.message.MessageKeys;
import com.minecraftcitiesnetwork.signeditor.message.SignReplies;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.text.SignTextFormat;
import com.minecraftcitiesnetwork.signeditor.waiting.PendingAction;
import com.minecraftcitiesnetwork.signeditor.waiting.WaitingSlots;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Runs an action on the sign the player is looking at, or stores it until the player right-clicks a sign.
 * Sends every reply, including the one for a failure. Main thread only.
 */
public final class SignActions {

    private final SignTargeter targeter;
    private final SignAccess access;
    private final WaitingSlots slots;
    private final SignEditService service;
    private final Clipboards clipboards;
    private final EditorSessions sessions;
    private final SignHistory history;
    private final SignReplies replies;
    private final Function<UUID, Audience> audiences;
    private final Logger logger;

    /**
     * @param audiences finds an online player to reply to; gives null for a player who has left
     */
    public SignActions(@NotNull SignTargeter targeter, @NotNull SignAccess access, @NotNull WaitingSlots slots,
                       @NotNull SignEditService service, @NotNull Clipboards clipboards,
                       @NotNull EditorSessions sessions, @NotNull SignHistory history, @NotNull SignReplies replies,
                       @NotNull Function<UUID, Audience> audiences, @NotNull Logger logger) {
        this.targeter = targeter;
        this.access = access;
        this.slots = slots;
        this.service = service;
        this.clipboards = clipboards;
        this.sessions = sessions;
        this.history = history;
        this.replies = replies;
        this.audiences = audiences;
        this.logger = logger;
    }

    /**
     * Acts on the sign in view, or waits for a right-click when no sign is in view. Either way it replaces
     * what the player had outstanding: a player has one action or editor session at most.
     */
    public void request(@NotNull UUID player, @NotNull PendingAction action) {
        Optional<SignSide> target = this.targeter.inView(player);
        if (target.isPresent()) {
            this.slots.clear(player);
            send(player, run(player, action, target.get()));
            return;
        }
        this.slots.replace(player, action);
        send(player, List.of(this.replies.message(MessageKeys.TARGET_RIGHT_CLICK_SIGN)));
    }

    /**
     * Applies the player's pending action to the block they right-clicked, if it is a sign. Permission was
     * checked when the command ran, so it is not checked again here.
     *
     * @return false when the click is not the plugin's business: the player has nothing pending, or the block
     *         is not a sign, and the action goes on waiting
     */
    public boolean completePending(@NotNull UUID player, @NotNull SignPosition position) {
        if (!(this.slots.current(player) instanceof PendingAction action)) {
            return false;
        }
        try {
            Optional<SignSide> side = this.targeter.facing(player, position);
            if (side.isEmpty()) {
                return false;
            }
            this.slots.complete(player);
            send(player, run(player, action, side.get()));
        } catch (RuntimeException ex) {
            failed(player, "Could not apply a pending sign action.", ex);
        }
        return true;
    }

    /** An empty clipboard is reported at once, before any targeting. */
    public void paste(@NotNull UUID player, boolean mayBypassWax) {
        LinePatch lines = this.clipboards.contents(player);
        if (lines.isEmpty()) {
            send(player, List.of(this.replies.message(MessageKeys.CLIPBOARD_EMPTY)));
            return;
        }
        request(player, new PendingAction.Paste(lines, mayBypassWax));
    }

    public void undo(@NotNull UUID player, boolean mayBypassWax) {
        send(player, this.replies.history(this.service.undo(player, mayBypassWax)));
    }

    public void redo(@NotNull UUID player, boolean mayBypassWax) {
        send(player, this.replies.history(this.service.redo(player, mayBypassWax)));
    }

    public void cancel(@NotNull UUID player) {
        send(player, List.of(this.replies.message(this.slots.clear(player) ? MessageKeys.PENDING_CANCELLED
                : MessageKeys.PENDING_NONE_TO_CANCEL)));
    }

    public void status(@NotNull UUID player) {
        send(player, this.replies.status(this.history.undoCount(player), this.history.redoCount(player),
                this.slots.current(player), this.clipboards.contents(player)));
    }

    /** Reports a sign editor submission in the same way as an edit made by command. */
    public void reportSubmission(@NotNull UUID player, @NotNull EditResult result) {
        send(player, this.replies.edit(result));
    }

    /**
     * The selected lines of the sign the player is looking at, the way a player would type them. Empty when
     * no sign is in view.
     */
    public @NotNull List<String> textInView(@NotNull UUID player, @NotNull LineSelection selection) {
        List<Component> lines = this.targeter.inView(player).map(this.access::readLines).orElse(null);
        if (lines == null) {
            return List.of();
        }
        return selection.indices().stream().map(index -> SignTextFormat.toEditable(lines.get(index))).toList();
    }

    /**
     * The one answer to anything going wrong: the cause goes to the log, what the player had outstanding is
     * abandoned so nothing is left half done, and the player is told. No failure reaches a player as a raw
     * server error.
     */
    public void failed(@NotNull UUID player, @NotNull String what, @NotNull RuntimeException ex) {
        this.logger.log(Level.SEVERE, what, ex);
        this.slots.clear(player);
        send(player, List.of(this.replies.message(MessageKeys.COMMON_ERROR)));
    }

    /** The player left: abandon what they had outstanding and forget them. Sends nothing. */
    public void forget(@NotNull UUID player) {
        this.slots.clear(player);
        this.clipboards.forget(player);
        this.history.forget(player);
    }

    /**
     * Run every tick: ends the editor sessions the game has given up on, and tells their players. A failure
     * is logged and tried again on the next tick.
     */
    public void endOrphanedSessions() {
        try {
            this.sessions.endOrphaned().forEach(player ->
                    send(player, List.of(this.replies.message(MessageKeys.EDIT_EDITOR_CLOSED))));
        } catch (RuntimeException ex) {
            this.logger.log(Level.SEVERE, "Could not end an abandoned sign editor session.", ex);
        }
    }

    /** The plugin is stopping: abandon every open session, so players get the real signs and wax back. */
    public void endAll() {
        this.slots.clearAll();
    }

    private @NotNull List<Component> run(@NotNull UUID player, @NotNull PendingAction action, @NotNull SignSide side) {
        return switch (action) {
            case PendingAction.Copy copy -> this.replies.copied(this.clipboards.copy(player, side, copy.selection()));
            case PendingAction.Cut cut -> this.replies.cut(
                    this.clipboards.cut(player, side, cut.selection(), cut.mayBypassWax()));
            case PendingAction.TextEdit edit -> this.replies.edit(
                    this.service.apply(new EditRequest(player, side, edit.lines(), edit.mayBypassWax())));
            case PendingAction.OpenEditor open -> this.replies.open(this.sessions.open(player, side, open.mayBypassWax()));
            case PendingAction.Wax _ -> this.replies.wax(this.service.setWax(side.position(), true));
            case PendingAction.Unwax _ -> this.replies.wax(this.service.setWax(side.position(), false));
        };
    }

    private void send(@NotNull UUID player, @NotNull List<Component> messages) {
        Audience audience = this.audiences.apply(player);
        if (audience == null) {
            return;
        }
        messages.forEach(audience::sendMessage);
    }
}
