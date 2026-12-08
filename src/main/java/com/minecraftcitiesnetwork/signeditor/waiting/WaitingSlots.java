package com.minecraftcitiesnetwork.signeditor.waiting;

import com.minecraftcitiesnetwork.signeditor.edit.SignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.WaxSuspensions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One slot per player for what they have outstanding: a player has one action or editor session at most.
 * A sign's wax is off for a session only through its slot, so the hold begins with a session and ends when
 * the session leaves the slot, however it leaves. The game's leave to submit to the sign ends with it.
 * Main thread only.
 */
public final class WaitingSlots {

    private final SignAccess access;
    private final WaxSuspensions suspensions;
    private final Map<UUID, Waiting> slots = new HashMap<>();

    public WaitingSlots(@NotNull SignAccess access, @NotNull WaxSuspensions suspensions) {
        this.access = access;
        this.suspensions = suspensions;
    }

    /** What the player has outstanding, or null. */
    public @Nullable Waiting current(@NotNull UUID player) {
        return this.slots.get(player);
    }

    /** Every editor session, by player. A copy. */
    public @NotNull Map<UUID, EditorSession> sessions() {
        // Asked every tick, and most slots hold an action that waits: no map until there is a session.
        Map<UUID, EditorSession> sessions = Map.of();
        for (Map.Entry<UUID, Waiting> slot : this.slots.entrySet()) {
            if (slot.getValue() instanceof EditorSession session) {
                if (sessions.isEmpty()) {
                    sessions = new HashMap<>();
                }
                sessions.put(slot.getKey(), session);
            }
        }
        return sessions;
    }

    /**
     * Abandons what the player had outstanding and puts {@code next} in its place. A session that follows a
     * session on the same sign keeps the sign's wax off and the game's leave to submit.
     */
    public void replace(@NotNull UUID player, @NotNull Waiting next) {
        SignPosition kept = next instanceof EditorSession session ? session.side().position() : null;
        abandon(player, this.slots.put(player, next), kept);
    }

    /**
     * Takes the wax off the sign of the player's editor session, until the session leaves the slot. Does
     * nothing to a sign that has no wax.
     */
    public void takeWaxOff(@NotNull UUID player) {
        if (!(this.slots.get(player) instanceof EditorSession session)) {
            throw new IllegalStateException("No editor session to take the wax off for.");
        }
        this.suspensions.suspend(session.side().position(), player);
    }

    /** The player's open editor session has been submitted. */
    public void advance(@NotNull UUID player, @NotNull EditorSession.Submitted next) {
        if (!(this.slots.get(player) instanceof EditorSession.Open open) || !open.side().equals(next.side())) {
            throw new IllegalStateException("No open editor session on that sign to submit.");
        }
        this.slots.put(player, next);
    }

    /** Empties the slot because what was in it has been carried out. */
    public void complete(@NotNull UUID player) {
        if (this.slots.remove(player) instanceof EditorSession session) {
            leave(player, session.side().position());
        }
    }

    /**
     * Abandons what the player had outstanding. The player of an abandoned editor session is shown the real
     * sign again, in place of the typed form.
     *
     * @return whether there was anything
     */
    public boolean clear(@NotNull UUID player) {
        Waiting previous = this.slots.remove(player);
        abandon(player, previous, null);
        return previous != null;
    }

    public void clearAll() {
        // A copy, because clearing changes the map.
        List.copyOf(this.slots.keySet()).forEach(this::clear);
    }

    /** @param kept the sign the player's next session is on, which keeps its wax off and its editor; or null */
    private void abandon(@NotNull UUID player, @Nullable Waiting previous, @Nullable SignPosition kept) {
        if (previous instanceof EditorSession session) {
            SignPosition position = session.side().position();
            if (!position.equals(kept)) {
                leave(player, position);
            }
            this.access.sendRealSign(player, position);
        }
    }

    /** The player's session on that sign is over: it gives back what it borrowed from the sign. */
    private void leave(@NotNull UUID player, @NotNull SignPosition position) {
        this.suspensions.release(position, player);
        // Without a session, the game would write what the player submits as it stands, codes and all.
        this.access.revokeEditor(player, position);
    }
}
