package com.minecraftcitiesnetwork.signeditor.waiting;

/** What a player has outstanding: an action waiting for a right-click, or an open sign editor. One at most. */
public sealed interface Waiting permits PendingAction, EditorSession {
}
