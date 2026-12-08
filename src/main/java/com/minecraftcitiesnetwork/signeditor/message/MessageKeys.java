package com.minecraftcitiesnetwork.signeditor.message;

/** One constant per key in messages.yml. Code never asks for {@code prefix}, so it has none. */
public final class MessageKeys {

    public static final String COMMON_PLAYERS_ONLY = "common.players-only";
    public static final String COMMON_ERROR = "common.error";

    public static final String HELP_HEADER = "help.header";
    public static final String HELP_HEADER_SINGLE = "help.header-single";
    public static final String HELP_USAGE_HELP = "help.usage.help";
    public static final String HELP_USAGE_UI = "help.usage.ui";
    public static final String HELP_USAGE_SET = "help.usage.set";
    public static final String HELP_USAGE_CLEAR = "help.usage.clear";
    public static final String HELP_USAGE_CANCEL = "help.usage.cancel";
    public static final String HELP_USAGE_STATUS = "help.usage.status";
    public static final String HELP_USAGE_COPY = "help.usage.copy";
    public static final String HELP_USAGE_CUT = "help.usage.cut";
    public static final String HELP_USAGE_PASTE = "help.usage.paste";
    public static final String HELP_USAGE_UNDO = "help.usage.undo";
    public static final String HELP_USAGE_REDO = "help.usage.redo";
    public static final String HELP_USAGE_WAX = "help.usage.wax";
    public static final String HELP_USAGE_UNWAX = "help.usage.unwax";
    public static final String HELP_USAGE_VERSION = "help.usage.version";
    public static final String HELP_USAGE_RELOAD = "help.usage.reload";

    public static final String TARGET_RIGHT_CLICK_SIGN = "target.right-click-sign";

    public static final String PENDING_CANCELLED = "pending.cancelled";
    public static final String PENDING_NONE_TO_CANCEL = "pending.none-to-cancel";

    public static final String EDIT_UNCHANGED = "edit.unchanged";
    public static final String EDIT_FORBIDDEN = "edit.forbidden";
    public static final String EDIT_SIGN_GONE = "edit.sign-gone";
    public static final String EDIT_EDITOR_FAILED = "edit.editor-failed";
    public static final String EDIT_EDITOR_IN_USE = "edit.editor-in-use";
    public static final String EDIT_EDITOR_CLOSED = "edit.editor-closed";
    public static final String EDIT_BEFORE_HEADER = "edit.before-header";
    public static final String EDIT_AFTER_HEADER = "edit.after-header";
    public static final String EDIT_AFTER_HEADER_MODIFIED = "edit.after-header-modified";
    public static final String EDIT_LINE = "edit.line";
    public static final String EDIT_LINE_CHANGED_BEFORE = "edit.line-changed-before";
    public static final String EDIT_LINE_CHANGED_AFTER = "edit.line-changed-after";
    public static final String EDIT_LINE_UNSET = "edit.line-unset";

    public static final String SELECTION_NOT_A_NUMBER = "selection.not-a-number";
    public static final String SELECTION_OUT_OF_RANGE = "selection.out-of-range";
    public static final String SELECTION_REVERSED_RANGE = "selection.reversed-range";
    public static final String SELECTION_MALFORMED_RANGE = "selection.malformed-range";

    public static final String CLIPBOARD_COPIED_HEADER = "clipboard.copied-header";
    public static final String CLIPBOARD_CUT_HEADER = "clipboard.cut-header";
    public static final String CLIPBOARD_EMPTY = "clipboard.empty";

    public static final String HISTORY_NOTHING_TO_UNDO = "history.nothing-to-undo";
    public static final String HISTORY_NOTHING_TO_REDO = "history.nothing-to-redo";

    public static final String WAX_APPLIED = "wax.applied";
    public static final String WAX_REMOVED = "wax.removed";
    public static final String WAX_FORBIDDEN_WAXED = "wax.forbidden-waxed";

    public static final String STATUS_HISTORY = "status.history";
    public static final String STATUS_PENDING = "status.pending";
    public static final String STATUS_PENDING_NONE = "status.pending-none";
    public static final String STATUS_PENDING_HINT = "status.pending-hint";
    public static final String STATUS_CLIPBOARD_HEADER = "status.clipboard-header";
    public static final String STATUS_CLIPBOARD_EMPTY = "status.clipboard-empty";

    public static final String ACTION_COPY = "action.copy";
    public static final String ACTION_CUT = "action.cut";
    public static final String ACTION_PASTE = "action.paste";
    public static final String ACTION_CHANGE_TEXT = "action.change-text";
    public static final String ACTION_OPEN_EDITOR = "action.open-editor";
    public static final String ACTION_WAX = "action.wax";
    public static final String ACTION_UNWAX = "action.unwax";

    public static final String VERSION_INFO = "version.info";

    public static final String RELOAD_SUCCESS = "reload.success";
    public static final String RELOAD_FAILED = "reload.failed";

    private MessageKeys() {
    }
}
