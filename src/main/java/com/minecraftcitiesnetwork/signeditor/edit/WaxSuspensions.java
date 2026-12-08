package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Signs whose wax is off while a player has them open in the sign editor: the game refuses what a player
 * submits to a waxed sign. A suspended sign still counts as waxed for every rule of the plugin, and the wax
 * comes back, here and nowhere else, when the player it is off for is done. Main thread only.
 */
public final class WaxSuspensions {

    private final SignAccess access;
    /** The player each sign's wax is off for. The game takes a sign's submission from one player at a time. */
    private final Map<SignPosition, UUID> holders = new HashMap<>();

    public WaxSuspensions(@NotNull SignAccess access) {
        this.access = access;
    }

    /**
     * Takes the wax off for this player's editor session. Does nothing to a sign that has no wax. A sign
     * whose wax is already off for another player passes to this one: the game has given them the editor.
     */
    public void suspend(@NotNull SignPosition position, @NotNull UUID holder) {
        if (this.holders.containsKey(position)
                || this.access.isWaxed(position) && this.access.setWaxed(position, false)) {
            this.holders.put(position, holder);
        }
    }

    /** This player's session is over: the wax goes back on, unless the sign has passed to another player. */
    public void release(@NotNull SignPosition position, @NotNull UUID holder) {
        if (this.holders.remove(position, holder)) {
            this.access.setWaxed(position, true);
        }
    }

    public boolean isSuspended(@NotNull SignPosition position) {
        return this.holders.containsKey(position);
    }

    /** Whether the wax is off for a player other than this one. */
    public boolean isSuspendedForOthers(@NotNull SignPosition position, @NotNull UUID player) {
        UUID holder = this.holders.get(position);
        return holder != null && !holder.equals(player);
    }

    /** The wax is being removed for good, so it is not to come back. */
    public void forget(@NotNull SignPosition position) {
        this.holders.remove(position);
    }
}
