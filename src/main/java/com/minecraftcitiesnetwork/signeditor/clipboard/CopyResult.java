package com.minecraftcitiesnetwork.signeditor.clipboard;

import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import org.jetbrains.annotations.NotNull;

/** What a copy came to. */
public sealed interface CopyResult {

    /**
     * The lines are in the clipboard.
     *
     * @param clipboard the copied lines; a line not in it is unset
     */
    record Copied(@NotNull LinePatch clipboard) implements CopyResult {
    }

    /** The block is not a sign. */
    record SignGone() implements CopyResult {
    }
}
