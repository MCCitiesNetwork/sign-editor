package com.minecraftcitiesnetwork.signeditor.help;

import com.minecraftcitiesnetwork.signeditor.Permissions;
import com.minecraftcitiesnetwork.signeditor.message.MessageKeys;
import java.util.List;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;

/** Which help entries a sender sees, and on which page. */
public final class HelpPages {

    private static final int ENTRIES_PER_PAGE = 8;

    /**
     * One subcommand's help line.
     *
     * @param permission the node the sender needs to see it
     * @param messageKey the message that holds its syntax and description
     */
    public record HelpEntry(@NotNull String permission, @NotNull String messageKey) {
    }

    /**
     * One page of the listing.
     *
     * @param entries the entries on it
     * @param number the page shown, from 1
     * @param count how many pages there are, at least 1
     */
    public record Page(@NotNull List<HelpEntry> entries, int number, int count) {
    }

    /** In display order. */
    public static final List<HelpEntry> ENTRIES = List.of(
            new HelpEntry(Permissions.HELP, MessageKeys.HELP_USAGE_HELP),
            new HelpEntry(Permissions.UI, MessageKeys.HELP_USAGE_UI),
            new HelpEntry(Permissions.SET, MessageKeys.HELP_USAGE_SET),
            new HelpEntry(Permissions.CLEAR, MessageKeys.HELP_USAGE_CLEAR),
            new HelpEntry(Permissions.CANCEL, MessageKeys.HELP_USAGE_CANCEL),
            new HelpEntry(Permissions.STATUS, MessageKeys.HELP_USAGE_STATUS),
            new HelpEntry(Permissions.COPY, MessageKeys.HELP_USAGE_COPY),
            new HelpEntry(Permissions.CUT, MessageKeys.HELP_USAGE_CUT),
            new HelpEntry(Permissions.PASTE, MessageKeys.HELP_USAGE_PASTE),
            new HelpEntry(Permissions.UNDO, MessageKeys.HELP_USAGE_UNDO),
            new HelpEntry(Permissions.REDO, MessageKeys.HELP_USAGE_REDO),
            new HelpEntry(Permissions.WAX, MessageKeys.HELP_USAGE_WAX),
            new HelpEntry(Permissions.UNWAX, MessageKeys.HELP_USAGE_UNWAX),
            new HelpEntry(Permissions.VERSION, MessageKeys.HELP_USAGE_VERSION),
            new HelpEntry(Permissions.RELOAD, MessageKeys.HELP_USAGE_RELOAD));

    private HelpPages() {
    }

    public static @NotNull Page page(@NotNull Predicate<String> hasPermission, int requested) {
        List<HelpEntry> visible = visible(hasPermission);
        int count = pageCount(visible.size());
        int number = Math.clamp(requested, 1, count);
        int from = (number - 1) * ENTRIES_PER_PAGE;
        return new Page(visible.subList(from, Math.min(from + ENTRIES_PER_PAGE, visible.size())), number, count);
    }

    /** How many pages this sender has. */
    public static int pageCount(@NotNull Predicate<String> hasPermission) {
        return pageCount(visible(hasPermission).size());
    }

    private static int pageCount(int entries) {
        return Math.max(1, Math.ceilDiv(entries, ENTRIES_PER_PAGE));
    }

    private static @NotNull List<HelpEntry> visible(@NotNull Predicate<String> hasPermission) {
        return ENTRIES.stream().filter(entry -> hasPermission.test(entry.permission())).toList();
    }
}
