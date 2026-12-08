package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A text edit to run through the pipeline.
 *
 * @param player who is editing
 * @param side the side of the sign to edit
 * @param staged the lines to write; other lines are kept
 * @param mayBypassWax whether the player may edit a waxed sign
 */
public record EditRequest(@NotNull UUID player, @NotNull SignSide side, @NotNull LinePatch staged,
                          boolean mayBypassWax) {
}
