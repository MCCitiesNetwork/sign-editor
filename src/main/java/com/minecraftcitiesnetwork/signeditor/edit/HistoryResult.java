package com.minecraftcitiesnetwork.signeditor.edit;

import org.jetbrains.annotations.NotNull;

/** What an undo or redo came to. */
public sealed interface HistoryResult {

    /** The player has no edit to undo. */
    record NothingToUndo() implements HistoryResult {
    }

    /** The player has no undone edit to redo. */
    record NothingToRedo() implements HistoryResult {
    }

    /**
     * The pipeline ran.
     *
     * @param result what the edit came to; the history position moved only if it was not rejected
     */
    record Applied(@NotNull EditResult result) implements HistoryResult {
    }
}
