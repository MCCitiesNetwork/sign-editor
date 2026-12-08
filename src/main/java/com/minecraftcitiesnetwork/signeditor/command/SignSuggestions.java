package com.minecraftcitiesnetwork.signeditor.command;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParser;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;

/** Works out tab completions. Does no file or network work and never throws. */
public final class SignSuggestions {

    /**
     * What to suggest and where.
     *
     * @param offset where the suggestions replace text, counted from the start of the argument
     * @param values the suggestions
     */
    public record Suggested(int offset, @NotNull List<String> values) {
        public static final Suggested NONE = new Suggested(0, List.of());
    }

    private SignSuggestions() {
    }

    /**
     * Completions of a line selection. Each value is the whole selection so far plus the addition.
     *
     * @param typed the selection typed so far, with no spaces
     */
    public static @NotNull List<String> lineSelections(@NotNull String typed) {
        try {
            return completions(typed);
        } catch (IllegalArgumentException invalid) {
            return List.of();
        }
    }

    private static @NotNull List<String> completions(@NotNull String typed) {
        List<String> values = new ArrayList<>();
        int lastComma = typed.lastIndexOf(',');
        String lastItem = typed.substring(lastComma + 1);
        SortedSet<Integer> earlier = lastComma < 0 ? new TreeSet<>()
                : LineSelectionParser.parse(typed.substring(0, lastComma)).lines();
        if (lastItem.isEmpty()) {
            // At the start or after a comma: every line the earlier items have not selected.
            for (int line = LineSelection.MIN; line <= LineSelection.MAX; line++) {
                if (!earlier.contains(line)) {
                    values.add(typed + line);
                }
            }
            return values;
        }
        if (lastItem.endsWith("-")) {
            // After a hyphen: each range end, stopping before a line that is already selected.
            int start = singleLine(lastItem.substring(0, lastItem.length() - 1));
            for (int end = start + 1; end <= LineSelection.MAX && !earlier.contains(end); end++) {
                values.add(typed + end);
            }
            return values;
        }
        if (LineSelectionParser.parse(typed).coversEveryLine()) {
            return values;
        }
        if (lastItem.indexOf('-') < 0) {
            int line = singleLine(lastItem);
            if (line < LineSelection.MAX && !earlier.contains(line + 1)) {
                values.add(typed + "-");
            }
        }
        values.add(typed + ",");
        return values;
    }

    private static int singleLine(@NotNull String text) {
        if (text.indexOf('-') >= 0) {
            throw new IllegalArgumentException("not a single line: " + text);
        }
        return LineSelectionParser.parse(text).lines().first();
    }

    /**
     * Suggestions for {@code <lines>} or {@code <lines> <text>} typed as one argument.
     *
     * @param typed everything typed in the argument so far
     * @param withText false for commands that take only a selection
     * @param editableLines gives the editable form of the selected lines of the sign in view, or an empty list
     */
    public static @NotNull Suggested arguments(@NotNull String typed, boolean withText,
                                               @NotNull Function<LineSelection, List<String>> editableLines) {
        // Asked on every keystroke, also while a subcommand name is typed: such text needs no parsing.
        if (!typed.isEmpty() && !LinesAndText.startsLikeSelection(typed)) {
            return Suggested.NONE;
        }
        int space = typed.indexOf(' ');
        if (space < 0) {
            return new Suggested(0, lineSelections(typed));
        }
        if (!withText) {
            return Suggested.NONE;
        }
        LineSelection selection;
        try {
            selection = LineSelectionParser.parse(typed.substring(0, space));
        } catch (IllegalArgumentException invalid) {
            return Suggested.NONE;
        }
        String text = typed.substring(space + 1);
        List<String> values = new ArrayList<>();
        for (String line : editableLines.apply(selection)) {
            if (!line.isEmpty() && line.startsWith(text) && !values.contains(line)) {
                values.add(line);
            }
        }
        return values.isEmpty() ? Suggested.NONE : new Suggested(space + 1, values);
    }
}
