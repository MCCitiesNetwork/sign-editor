package com.minecraftcitiesnetwork.signeditor.edit;

import org.jetbrains.annotations.NotNull;

/**
 * One side of one sign: where a text edit happens.
 *
 * @param position the sign
 * @param face the side
 */
public record SignSide(@NotNull SignPosition position, @NotNull SignFace face) {
}
