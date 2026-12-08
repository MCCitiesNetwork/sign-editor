package com.minecraftcitiesnetwork.signeditor.message;

/** What a reload came to. */
public sealed interface ReloadResult {

    /** The new messages are in force. */
    record Reloaded() implements ReloadResult {
    }

    /** The file could not be read or parsed. The previous messages are still in force. */
    record Failed() implements ReloadResult {
    }
}
