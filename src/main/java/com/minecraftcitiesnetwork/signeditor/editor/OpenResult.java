package com.minecraftcitiesnetwork.signeditor.editor;

import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import org.jetbrains.annotations.NotNull;

/** What opening the sign editor by command came to. */
public sealed interface OpenResult {

    /** The editor is open. */
    record Opened() implements OpenResult {
    }

    /**
     * The player may not edit that sign, for the same reasons an edit by command is refused.
     *
     * @param reason why
     */
    record Refused(@NotNull EditResult.Refused reason) implements OpenResult {
    }

    /** Another player has that sign open in the editor. */
    record InUse() implements OpenResult {
    }

    /** The editor could not be opened, or another plugin cancelled the opening. */
    record Failed() implements OpenResult {
    }
}
