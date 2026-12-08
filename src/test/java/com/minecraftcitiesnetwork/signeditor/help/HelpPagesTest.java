package com.minecraftcitiesnetwork.signeditor.help;

import com.minecraftcitiesnetwork.signeditor.Permissions;
import com.minecraftcitiesnetwork.signeditor.message.MessageKeys;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class HelpPagesTest {

    @Test
    void thereIsOneEntryPerSubcommandInTheDocumentedOrder() {
        Assertions.assertEquals(List.of(
                MessageKeys.HELP_USAGE_HELP, MessageKeys.HELP_USAGE_UI, MessageKeys.HELP_USAGE_SET,
                MessageKeys.HELP_USAGE_CLEAR, MessageKeys.HELP_USAGE_CANCEL, MessageKeys.HELP_USAGE_STATUS,
                MessageKeys.HELP_USAGE_COPY, MessageKeys.HELP_USAGE_CUT, MessageKeys.HELP_USAGE_PASTE,
                MessageKeys.HELP_USAGE_UNDO, MessageKeys.HELP_USAGE_REDO, MessageKeys.HELP_USAGE_WAX,
                MessageKeys.HELP_USAGE_UNWAX, MessageKeys.HELP_USAGE_VERSION, MessageKeys.HELP_USAGE_RELOAD),
                HelpPages.ENTRIES.stream().map(HelpPages.HelpEntry::messageKey).toList());
    }

    @Test
    void aSenderWithEveryPermissionGetsEightEntriesThenSeven() {
        HelpPages.Page first = HelpPages.page(node -> true, 1);
        HelpPages.Page second = HelpPages.page(node -> true, 2);

        Assertions.assertEquals(8, first.entries().size());
        Assertions.assertEquals(7, second.entries().size());
        Assertions.assertEquals(2, first.count());
        Assertions.assertEquals(HelpPages.ENTRIES.get(8), second.entries().getFirst());
    }

    @Test
    void entriesTheSenderMayNotUseAreLeftOut() {
        Set<String> granted = Set.of(Permissions.HELP, Permissions.SET, Permissions.WAX_BYPASS);

        HelpPages.Page page = HelpPages.page(granted::contains, 1);

        Assertions.assertEquals(List.of(MessageKeys.HELP_USAGE_HELP, MessageKeys.HELP_USAGE_SET),
                page.entries().stream().map(HelpPages.HelpEntry::messageKey).toList());
        Assertions.assertEquals(1, page.count());
    }

    @Test
    void exactlyEightEntriesAreOnePage() {
        Set<String> eight = HelpPages.ENTRIES.stream().limit(8).map(HelpPages.HelpEntry::permission)
                .collect(Collectors.toSet());

        Assertions.assertEquals(1, HelpPages.pageCount(eight::contains));
    }

    @Test
    void nineEntriesAreTwoPages() {
        Set<String> nine = HelpPages.ENTRIES.stream().limit(9).map(HelpPages.HelpEntry::permission)
                .collect(Collectors.toSet());

        Assertions.assertEquals(2, HelpPages.pageCount(nine::contains));
    }

    @Test
    void aPageAboveTheCountShowsTheLastPage() {
        HelpPages.Page page = HelpPages.page(node -> true, 99);

        Assertions.assertEquals(2, page.number());
        Assertions.assertEquals(7, page.entries().size());
    }

    @Test
    void aSenderWithNoPermissionGetsOneEmptyPage() {
        HelpPages.Page page = HelpPages.page(node -> false, 1);

        Assertions.assertEquals(new HelpPages.Page(List.of(), 1, 1), page);
    }
}
