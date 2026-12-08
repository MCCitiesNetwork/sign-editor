package com.minecraftcitiesnetwork.signeditor.command;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The argument {@code <lines> [<text>]}.
 *
 * @param selection the lines named by the first word
 * @param text the text after the first space with its spacing kept, or null when there is no space
 */
public record LinesAndText(@NotNull LineSelection selection, @Nullable String text) {

    /**
     * @throws com.minecraftcitiesnetwork.signeditor.selection.LineSelectionException when the first word is
     *         not a valid selection
     */
    public static @NotNull LinesAndText parse(@NotNull String argument) {
        int space = argument.indexOf(' ');
        if (space < 0) {
            return new LinesAndText(LineSelectionParser.parse(argument), null);
        }
        return new LinesAndText(LineSelectionParser.parse(argument.substring(0, space)),
                argument.substring(space + 1));
    }

    /** Whether text could be the start of a selection: its first character must be a digit. */
    public static boolean startsLikeSelection(@NotNull String argument) {
        return !argument.isEmpty() && argument.charAt(0) >= '0' && argument.charAt(0) <= '9';
    }
}
