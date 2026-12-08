package com.minecraftcitiesnetwork.signeditor.selection;

import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/** Reads a typed line selection such as {@code 1}, {@code 1,3} or {@code 2-4}. */
public final class LineSelectionParser {

    // ASCII digits only: other scripts' digits are not line numbers.
    private static final Pattern NUMBER = Pattern.compile("-?[0-9]+");

    private LineSelectionParser() {
    }

    /**
     * @throws LineSelectionException for every invalid input; nothing else is thrown
     */
    public static @NotNull LineSelection parse(@NotNull String input) {
        SortedSet<Integer> lines = new TreeSet<>();
        // The limit keeps empty items, so "1," and ",1" are seen and rejected.
        for (String item : input.split(",", -1)) {
            if (item.isEmpty()) {
                throw new LineSelectionException(new LineSelectionError.NotANumber(input));
            }
            // A leading hyphen is a minus sign, not a range separator.
            int hyphen = item.indexOf('-', 1);
            if (hyphen < 0) {
                lines.add(number(item));
                continue;
            }
            if (item.indexOf('-', hyphen + 1) >= 0) {
                throw new LineSelectionException(new LineSelectionError.MalformedRange(item));
            }
            String lowText = item.substring(0, hyphen);
            String highText = item.substring(hyphen + 1);
            if (highText.isEmpty()) {
                throw new LineSelectionException(new LineSelectionError.NotANumber(item));
            }
            int low = number(lowText);
            int high = number(highText);
            if (low > high) {
                throw new LineSelectionException(new LineSelectionError.ReversedRange(low, high));
            }
            for (int line = low; line <= high; line++) {
                lines.add(line);
            }
        }
        return new LineSelection(lines);
    }

    private static int number(@NotNull String text) {
        if (!NUMBER.matcher(text).matches()) {
            throw new LineSelectionException(new LineSelectionError.NotANumber(text));
        }
        int value;
        try {
            value = Integer.parseInt(text);
        } catch (NumberFormatException tooLarge) {
            throw new LineSelectionException(new LineSelectionError.OutOfRange(text));
        }
        if (value < LineSelection.MIN || value > LineSelection.MAX) {
            throw new LineSelectionException(new LineSelectionError.OutOfRange(text));
        }
        return value;
    }
}
