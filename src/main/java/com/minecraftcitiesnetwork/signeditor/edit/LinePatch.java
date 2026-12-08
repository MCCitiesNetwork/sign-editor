package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Some of a side's lines: the text to write to them, or the text read from them.
 *
 * @param lines position in the side's list of lines (0 to 3) to the component, in ascending order
 */
public record LinePatch(@NotNull SortedMap<Integer, Component> lines) {

    public static final LinePatch EMPTY = new LinePatch(new TreeMap<>());

    public LinePatch {
        lines = Collections.unmodifiableSortedMap(new TreeMap<>(lines));
    }

    /** The same component on every selected line. */
    public static @NotNull LinePatch of(@NotNull LineSelection selection, @NotNull Component line) {
        SortedMap<Integer, Component> lines = new TreeMap<>();
        selection.indices().forEach(index -> lines.put(index, line));
        return new LinePatch(lines);
    }

    /** The selected lines of a side. */
    public static @NotNull LinePatch selected(@NotNull LineSelection selection, @NotNull List<Component> side) {
        SortedMap<Integer, Component> lines = new TreeMap<>();
        selection.indices().forEach(index -> lines.put(index, side.get(index)));
        return new LinePatch(lines);
    }

    /** The lines of {@code to} that differ from {@code from}. */
    public static @NotNull LinePatch difference(@NotNull List<Component> from, @NotNull List<Component> to) {
        SortedMap<Integer, Component> lines = new TreeMap<>();
        for (int index = 0; index < to.size(); index++) {
            if (!SignLines.same(to.get(index), from.get(index))) {
                lines.put(index, to.get(index));
            }
        }
        return new LinePatch(lines);
    }

    public boolean isEmpty() {
        return this.lines.isEmpty();
    }

    /** A side's lines with this patch written over them. */
    public @NotNull List<Component> applyTo(@NotNull List<Component> side) {
        List<Component> patched = new ArrayList<>(side);
        this.lines.forEach(patched::set);
        return List.copyOf(patched);
    }

    /** The same lines, each taken from {@code side}. */
    public @NotNull LinePatch takenFrom(@NotNull List<Component> side) {
        SortedMap<Integer, Component> taken = new TreeMap<>();
        this.lines.keySet().forEach(index -> taken.put(index, side.get(index)));
        return new LinePatch(taken);
    }
}
