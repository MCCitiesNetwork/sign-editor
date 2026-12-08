package com.minecraftcitiesnetwork.signeditor.history;

import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * One text edit that can be undone and redone.
 *
 * @param side the side of the sign that was edited
 * @param staged the lines the edit staged
 * @param before all four lines of that side before the edit
 */
public record HistoryEntry(@NotNull SignSide side, @NotNull LinePatch staged, @NotNull List<Component> before) {

    public HistoryEntry {
        before = List.copyOf(before);
    }

    public @NotNull HistoryEntry withBefore(@NotNull List<Component> newBefore) {
        return new HistoryEntry(this.side, this.staged, newBefore);
    }
}
