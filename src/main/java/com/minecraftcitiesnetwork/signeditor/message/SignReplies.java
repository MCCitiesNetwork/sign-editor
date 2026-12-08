package com.minecraftcitiesnetwork.signeditor.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.clipboard.CopyResult;
import com.minecraftcitiesnetwork.signeditor.clipboard.CutResult;
import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.HistoryResult;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.edit.SignLines;
import com.minecraftcitiesnetwork.signeditor.edit.WaxResult;
import com.minecraftcitiesnetwork.signeditor.editor.OpenResult;
import com.minecraftcitiesnetwork.signeditor.help.HelpPages;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionError;
import com.minecraftcitiesnetwork.signeditor.waiting.EditorSession;
import com.minecraftcitiesnetwork.signeditor.waiting.PendingAction;
import com.minecraftcitiesnetwork.signeditor.waiting.Waiting;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns each result case into its message. Every switch here is exhaustive, so a new result case does not
 * compile until it has a reply.
 */
public final class SignReplies {

    private final MessageContainer messages;

    public SignReplies(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    public @NotNull Component message(@NotNull String key) {
        return this.messages.messageFor(key);
    }

    public @NotNull List<Component> edit(@NotNull EditResult result) {
        return switch (result) {
            case EditResult.Changed changed -> report(changed);
            case EditResult.Unchanged _ -> List.of(message(MessageKeys.EDIT_UNCHANGED));
            case EditResult.Forbidden _ -> List.of(message(MessageKeys.EDIT_FORBIDDEN));
            case EditResult.SignGone _ -> List.of(message(MessageKeys.EDIT_SIGN_GONE));
            case EditResult.WaxedForbidden _ -> List.of(message(MessageKeys.WAX_FORBIDDEN_WAXED));
        };
    }

    public @NotNull List<Component> history(@NotNull HistoryResult result) {
        return switch (result) {
            case HistoryResult.NothingToUndo _ -> List.of(message(MessageKeys.HISTORY_NOTHING_TO_UNDO));
            case HistoryResult.NothingToRedo _ -> List.of(message(MessageKeys.HISTORY_NOTHING_TO_REDO));
            case HistoryResult.Applied applied -> edit(applied.result());
        };
    }

    public @NotNull List<Component> wax(@NotNull WaxResult result) {
        return List.of(message(switch (result) {
            case WaxResult.Applied _ -> MessageKeys.WAX_APPLIED;
            case WaxResult.Removed _ -> MessageKeys.WAX_REMOVED;
            case WaxResult.Unchanged _ -> MessageKeys.EDIT_UNCHANGED;
            case WaxResult.SignGone _ -> MessageKeys.EDIT_SIGN_GONE;
        }));
    }

    public @NotNull List<Component> copied(@NotNull CopyResult result) {
        return switch (result) {
            case CopyResult.Copied copied -> withHeader(MessageKeys.CLIPBOARD_COPIED_HEADER, copied.clipboard());
            case CopyResult.SignGone _ -> List.of(message(MessageKeys.EDIT_SIGN_GONE));
        };
    }

    public @NotNull List<Component> cut(@NotNull CutResult result) {
        return switch (result) {
            case CutResult.Cut cut -> {
                List<Component> reply = withHeader(MessageKeys.CLIPBOARD_CUT_HEADER, cut.clipboard());
                if (!cut.notEmptied().isEmpty()) {
                    reply.add(message(MessageKeys.EDIT_AFTER_HEADER_MODIFIED));
                    cut.notEmptied().lines().forEach((index, text) ->
                            reply.add(line(MessageKeys.EDIT_LINE, index, text)));
                }
                yield reply;
            }
            case CutResult.Rejected rejected -> edit(rejected.result());
        };
    }

    /** Opened has no reply: the editor itself is the feedback. */
    public @NotNull List<Component> open(@NotNull OpenResult result) {
        return switch (result) {
            case OpenResult.Opened _ -> List.of();
            case OpenResult.Refused refused -> edit(refused.reason());
            case OpenResult.InUse _ -> List.of(message(MessageKeys.EDIT_EDITOR_IN_USE));
            case OpenResult.Failed _ -> List.of(message(MessageKeys.EDIT_EDITOR_FAILED));
        };
    }

    public @NotNull Component reload(@NotNull ReloadResult result) {
        return message(switch (result) {
            case ReloadResult.Reloaded _ -> MessageKeys.RELOAD_SUCCESS;
            case ReloadResult.Failed _ -> MessageKeys.RELOAD_FAILED;
        });
    }

    /** The name of what a player has outstanding, as /sign status shows it. */
    private @NotNull Component waitingName(@NotNull Waiting waiting) {
        return message(switch (waiting) {
            case PendingAction.Copy _ -> MessageKeys.ACTION_COPY;
            case PendingAction.Cut _ -> MessageKeys.ACTION_CUT;
            case PendingAction.Paste _ -> MessageKeys.ACTION_PASTE;
            case PendingAction.ChangeText _ -> MessageKeys.ACTION_CHANGE_TEXT;
            case PendingAction.OpenEditor _, EditorSession _ -> MessageKeys.ACTION_OPEN_EDITOR;
            case PendingAction.Wax _ -> MessageKeys.ACTION_WAX;
            case PendingAction.Unwax _ -> MessageKeys.ACTION_UNWAX;
        });
    }

    /**
     * @param waiting what the player has outstanding, or null for nothing
     */
    public @NotNull List<Component> status(int undos, int redos, @Nullable Waiting waiting,
                                           @NotNull LinePatch clipboard) {
        List<Component> reply = new ArrayList<>();
        reply.add(this.messages.messageFor(MessageKeys.STATUS_HISTORY,
                MessageContainer.value("undos", String.valueOf(undos)),
                MessageContainer.value("redos", String.valueOf(redos))));
        if (waiting == null) {
            reply.add(message(MessageKeys.STATUS_PENDING_NONE));
        } else {
            reply.add(this.messages.messageFor(MessageKeys.STATUS_PENDING, MessageContainer.markup("action", waitingName(waiting))));
            if (waiting instanceof PendingAction) {
                reply.add(message(MessageKeys.STATUS_PENDING_HINT));
            }
        }
        if (clipboard.isEmpty()) {
            reply.add(message(MessageKeys.STATUS_CLIPBOARD_EMPTY));
        } else {
            reply.addAll(withHeader(MessageKeys.STATUS_CLIPBOARD_HEADER, clipboard));
        }
        return reply;
    }

    public @NotNull Component selectionError(@NotNull LineSelectionError error) {
        return switch (error) {
            case LineSelectionError.NotANumber(String input) -> this.messages.messageFor(
                    MessageKeys.SELECTION_NOT_A_NUMBER, MessageContainer.value("input", input));
            case LineSelectionError.OutOfRange(String input) -> this.messages.messageFor(
                    MessageKeys.SELECTION_OUT_OF_RANGE,
                    MessageContainer.value("min", String.valueOf(LineSelection.MIN)),
                    MessageContainer.value("max", String.valueOf(LineSelection.MAX)),
                    MessageContainer.value("input", input));
            case LineSelectionError.ReversedRange(int low, int high) -> this.messages.messageFor(
                    MessageKeys.SELECTION_REVERSED_RANGE,
                    MessageContainer.value("low", String.valueOf(low)),
                    MessageContainer.value("high", String.valueOf(high)));
            case LineSelectionError.MalformedRange(String input) -> this.messages.messageFor(
                    MessageKeys.SELECTION_MALFORMED_RANGE, MessageContainer.value("input", input));
        };
    }

    public @NotNull List<Component> help(@NotNull HelpPages.Page page) {
        List<Component> reply = new ArrayList<>();
        reply.add(page.count() == 1 ? message(MessageKeys.HELP_HEADER_SINGLE)
                : this.messages.messageFor(MessageKeys.HELP_HEADER,
                        MessageContainer.value("page", String.valueOf(page.number())),
                        MessageContainer.value("pages", String.valueOf(page.count()))));
        for (HelpPages.HelpEntry entry : page.entries()) {
            reply.add(message(entry.messageKey()));
        }
        return reply;
    }

    public @NotNull Component version(@NotNull String version) {
        return this.messages.messageFor(MessageKeys.VERSION_INFO, MessageContainer.value("version", version));
    }

    private @NotNull List<Component> report(@NotNull EditResult.Changed changed) {
        List<Component> reply = new ArrayList<>();
        reply.add(message(MessageKeys.EDIT_BEFORE_HEADER));
        for (int index = 0; index < LineSelection.COUNT; index++) {
            reply.add(line(differs(changed, index) ? MessageKeys.EDIT_LINE_CHANGED_BEFORE : MessageKeys.EDIT_LINE,
                    index, changed.before().get(index)));
        }
        reply.add(message(changed.modifiedByAnotherPlugin() ? MessageKeys.EDIT_AFTER_HEADER_MODIFIED
                : MessageKeys.EDIT_AFTER_HEADER));
        for (int index = 0; index < LineSelection.COUNT; index++) {
            reply.add(line(differs(changed, index) ? MessageKeys.EDIT_LINE_CHANGED_AFTER : MessageKeys.EDIT_LINE,
                    index, changed.after().get(index)));
        }
        return reply;
    }

    private static boolean differs(@NotNull EditResult.Changed changed, int index) {
        return !SignLines.same(changed.before().get(index), changed.after().get(index));
    }

    private @NotNull List<Component> withHeader(@NotNull String headerKey, @NotNull LinePatch patch) {
        List<Component> reply = new ArrayList<>();
        reply.add(message(headerKey));
        for (int index = 0; index < LineSelection.COUNT; index++) {
            Component text = patch.lines().get(index);
            reply.add(text != null ? line(MessageKeys.EDIT_LINE, index, text)
                    : this.messages.messageFor(MessageKeys.EDIT_LINE_UNSET,
                            MessageContainer.value("number", String.valueOf(index + 1))));
        }
        return reply;
    }

    // The sign line goes in as a component, so it keeps its formatting and nothing in it is parsed.
    private @NotNull Component line(@NotNull String key, int index, @NotNull Component text) {
        return this.messages.messageFor(key, MessageContainer.value("number", String.valueOf(index + 1)),
                MessageContainer.markup("text", text));
    }
}
