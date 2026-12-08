package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The seam to the world. A list of lines always has four elements. */
public interface SignAccess {

    /** @return the four lines of that side, or null when the block is not a sign */
    @Nullable List<Component> readLines(@NotNull SignSide side);

    /** Writes and saves, waxed or not. @return false when the block is not a sign */
    boolean writeLines(@NotNull SignSide side, @NotNull List<Component> lines);

    /** @return false when the block is not a sign or is not waxed */
    boolean isWaxed(@NotNull SignPosition position);

    /** Sets the wax state and saves. @return false when the block is not a sign */
    boolean setWaxed(@NotNull SignPosition position, boolean waxed);

    /**
     * Calls the sign change event for other plugins.
     *
     * @return the lines the event ended with, or empty when the event was cancelled or the player is gone
     */
    @NotNull Optional<List<Component>> callSignChange(@NotNull UUID player, @NotNull SignSide side,
                                                      @NotNull List<Component> staged);

    /** Shows one player these lines on that side, without changing the world. */
    void sendPreview(@NotNull UUID player, @NotNull SignSide side, @NotNull List<Component> lines);

    /** Shows one player the block as it really is. */
    void sendRealSign(@NotNull UUID player, @NotNull SignPosition position);

    /** @return whether the editor is now open for the player; false when another plugin refused the opening */
    boolean openEditor(@NotNull UUID player, @NotNull SignSide side);

    /**
     * Who the game will accept a sign editor submission from for that sign, as the game judges it at this
     * moment.
     *
     * @return null when nobody is editing, or the block is not a sign
     */
    @Nullable UUID editorOf(@NotNull SignPosition position);

    /**
     * Has the game stop accepting a sign editor submission from that player for that sign. Does nothing when
     * the game would accept one from someone else, or from nobody.
     */
    void revokeEditor(@NotNull UUID player, @NotNull SignPosition position);

    /** Plays the game's wax-on or wax-off feedback at the sign. */
    void playWaxFeedback(@NotNull SignPosition position, boolean waxed);
}
