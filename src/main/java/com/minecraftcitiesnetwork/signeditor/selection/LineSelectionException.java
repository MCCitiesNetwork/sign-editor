package com.minecraftcitiesnetwork.signeditor.selection;

import org.jetbrains.annotations.NotNull;

/** Thrown for every typed line selection that is rejected. */
public final class LineSelectionException extends IllegalArgumentException {

    private final transient LineSelectionError error;

    LineSelectionException(@NotNull LineSelectionError error) {
        super(error.toString());
        this.error = error;
    }

    // Raised for ordinary bad input, as often as a player types: where it was thrown is of no use.
    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }

    public @NotNull LineSelectionError error() {
        return this.error;
    }
}
