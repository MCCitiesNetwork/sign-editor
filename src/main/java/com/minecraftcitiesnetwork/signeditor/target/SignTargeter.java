package com.minecraftcitiesnetwork.signeditor.target;

import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Finds the sign a player means. */
public interface SignTargeter {

    /** The sign on the player's line of sight within the player's reach, with the side facing them. */
    @NotNull Optional<SignSide> inView(@NotNull UUID player);

    /** The side facing the player of the sign at that position; empty when no sign is there. */
    @NotNull Optional<SignSide> facing(@NotNull UUID player, @NotNull SignPosition position);
}
