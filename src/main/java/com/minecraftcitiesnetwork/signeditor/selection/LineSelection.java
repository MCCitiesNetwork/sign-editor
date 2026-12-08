package com.minecraftcitiesnetwork.signeditor.selection;

import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;

/**
 * A set of sign lines, as line numbers 1 to 4 in ascending order.
 *
 * @param lines the selected line numbers
 */
public record LineSelection(@NotNull SortedSet<Integer> lines) {

    public static final int MIN = 1;
    public static final int MAX = 4;
    /** How many lines one side of a sign has. */
    public static final int COUNT = MAX - MIN + 1;

    /** Every line of a sign. */
    public static final LineSelection ALL =
            new LineSelection(new TreeSet<>(IntStream.rangeClosed(MIN, MAX).boxed().toList()));

    public LineSelection {
        lines = Collections.unmodifiableSortedSet(new TreeSet<>(lines));
    }

    public boolean coversEveryLine() {
        return this.lines.size() == COUNT;
    }

    /** The selected lines as positions in a list of a side's lines, 0 to 3, ascending. */
    public @NotNull List<Integer> indices() {
        return this.lines.stream().map(lineNumber -> lineNumber - MIN).toList();
    }
}
