package com.minecraftcitiesnetwork.signeditor.selection;

import org.jetbrains.annotations.NotNull;

/** Why a typed line selection was rejected, with the values its message needs. */
public sealed interface LineSelectionError {

    /** Something that should be a line number is not a number. */
    record NotANumber(@NotNull String input) implements LineSelectionError {
    }

    /** A number that is not a line of a sign. */
    record OutOfRange(@NotNull String input) implements LineSelectionError {
    }

    /** A range whose lower bound is above its upper bound. */
    record ReversedRange(int low, int high) implements LineSelectionError {
    }

    /** A range with more than one hyphen. */
    record MalformedRange(@NotNull String input) implements LineSelectionError {
    }
}
