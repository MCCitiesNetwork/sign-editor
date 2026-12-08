package com.minecraftcitiesnetwork.signeditor.edit;

/** What a wax or unwax command came to. */
public sealed interface WaxResult {

    /** The sign is now waxed. */
    record Applied() implements WaxResult {
    }

    /** The sign is no longer waxed. */
    record Removed() implements WaxResult {
    }

    /** The sign was already in the requested state. */
    record Unchanged() implements WaxResult {
    }

    /** The block is not a sign. */
    record SignGone() implements WaxResult {
    }
}
