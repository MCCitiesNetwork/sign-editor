package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EditResultTest {

    private static final List<Component> OLD = FakeSignAccess.lines("a");
    private static final List<Component> NEW = FakeSignAccess.lines("X");
    private static final List<Component> OTHER = FakeSignAccess.lines("Y");

    @Test
    void textThatDiffersFromBeforeIsAChange() {
        Assertions.assertEquals(new EditResult.Changed(OLD, NEW, NEW), EditResult.of(OLD, NEW, NEW));
    }

    @Test
    void aChangeAnotherPluginAlteredSaysSo() {
        EditResult.Changed changed = Assertions.assertInstanceOf(EditResult.Changed.class,
                EditResult.of(OLD, NEW, OTHER));

        Assertions.assertTrue(changed.modifiedByAnotherPlugin());
        Assertions.assertEquals(OTHER, changed.after());
    }

    @Test
    void askingForTheTextTheSignAlreadyHasIsUnchanged() {
        Assertions.assertEquals(new EditResult.Unchanged(OLD), EditResult.of(OLD, OLD, OLD));
    }

    @Test
    void aProposalAnotherPluginPutBackIsForbidden() {
        Assertions.assertInstanceOf(EditResult.Forbidden.class, EditResult.of(OLD, NEW, OLD));
    }

    @Test
    void theSameTextStoredAsADifferentTreeIsUnchangedNotForbidden() {
        Component flat = Component.text("-=+=-", null, TextDecoration.BOLD);
        List<Component> stored = List.of(flat);
        List<Component> proposed = List.of(Component.text().append(flat).build());

        Assertions.assertEquals(new EditResult.Unchanged(stored), EditResult.of(stored, proposed, stored));
    }
}
