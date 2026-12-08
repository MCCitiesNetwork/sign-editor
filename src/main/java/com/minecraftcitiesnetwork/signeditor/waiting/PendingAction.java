package com.minecraftcitiesnetwork.signeditor.waiting;

import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import org.jetbrains.annotations.NotNull;

/**
 * An action that can wait for a right-click. Whether the player may bypass wax is read when the command runs
 * and stored here, because permission is checked at the command, not at the click.
 */
public sealed interface PendingAction extends Waiting {

    /** An action that writes lines through the edit pipeline. */
    sealed interface TextEdit extends PendingAction {

        @NotNull LinePatch lines();

        boolean mayBypassWax();
    }

    /** Copy lines to the clipboard. */
    record Copy(@NotNull LineSelection selection) implements PendingAction {
    }

    /** Copy lines, then blank them. */
    record Cut(@NotNull LineSelection selection, boolean mayBypassWax) implements PendingAction {
    }

    /** Write clipboard lines. */
    record Paste(@NotNull LinePatch lines, boolean mayBypassWax) implements TextEdit {
    }

    /** Set or clear lines. */
    record ChangeText(@NotNull LinePatch lines, boolean mayBypassWax) implements TextEdit {
    }

    /** Open the sign editor. */
    record OpenEditor(boolean mayBypassWax) implements PendingAction {
    }

    /** Apply wax. */
    record Wax() implements PendingAction {
    }

    /** Remove wax. */
    record Unwax() implements PendingAction {
    }
}
