package com.minecraftcitiesnetwork.signeditor.clipboard;

import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import org.jetbrains.annotations.NotNull;

/** What a cut came to. */
public sealed interface CutResult {

    /**
     * The lines are in the clipboard and were blanked on the sign.
     *
     * @param clipboard the cut lines
     * @param notEmptied selected lines that another plugin kept from being blanked
     */
    record Cut(@NotNull LinePatch clipboard, @NotNull LinePatch notEmptied) implements CutResult {
    }

    /**
     * The edit did not go through, so the clipboard was not replaced.
     *
     * @param result why
     */
    record Rejected(@NotNull EditResult.Rejected result) implements CutResult {
    }
}
