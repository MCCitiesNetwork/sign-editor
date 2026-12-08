package com.minecraftcitiesnetwork.signeditor.history;

import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignHistoryTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 1, 64, 1);

    private final SignHistory history = new SignHistory();

    private static HistoryEntry entry(String staged) {
        return new HistoryEntry(new SignSide(POSITION, SignFace.FRONT), FakeSignAccess.patch(0, Component.text(staged)),
                FakeSignAccess.lines("old"));
    }

    @Test
    void aNewPlayerHasNothingToUndoOrRedo() {
        Assertions.assertTrue(this.history.nextUndo(PLAYER).isEmpty());
        Assertions.assertTrue(this.history.nextRedo(PLAYER).isEmpty());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
    }

    @Test
    void theLatestPushIsTheNextUndo() {
        this.history.push(PLAYER, entry("a"));
        this.history.push(PLAYER, entry("b"));

        Assertions.assertEquals(entry("b"), this.history.nextUndo(PLAYER).orElseThrow());
        Assertions.assertEquals(2, this.history.undoCount(PLAYER));
    }

    @Test
    void anUndoneEntryBecomesTheNextRedo() {
        this.history.push(PLAYER, entry("a"));
        this.history.push(PLAYER, entry("b"));

        this.history.undone(PLAYER);

        Assertions.assertEquals(entry("a"), this.history.nextUndo(PLAYER).orElseThrow());
        Assertions.assertEquals(entry("b"), this.history.nextRedo(PLAYER).orElseThrow());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
        Assertions.assertEquals(1, this.history.redoCount(PLAYER));
    }

    @Test
    void aPushDiscardsEverythingThatCouldBeRedone() {
        this.history.push(PLAYER, entry("a"));
        this.history.push(PLAYER, entry("b"));
        this.history.undone(PLAYER);

        this.history.push(PLAYER, entry("c"));

        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
        Assertions.assertEquals(2, this.history.undoCount(PLAYER));
        Assertions.assertEquals(entry("c"), this.history.nextUndo(PLAYER).orElseThrow());
    }

    @Test
    void aRedoneEntryRemembersTheLinesItReplaced() {
        List<Component> current = FakeSignAccess.lines("now");
        this.history.push(PLAYER, entry("a"));
        this.history.undone(PLAYER);

        this.history.redone(PLAYER, current);

        Assertions.assertEquals(current, this.history.nextUndo(PLAYER).orElseThrow().before());
        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
    }

    @Test
    void historyIsPerPlayerAndHasNoLimit() {
        UUID other = UUID.randomUUID();
        for (int count = 0; count < 500; count++) {
            this.history.push(PLAYER, entry("x" + count));
        }

        Assertions.assertEquals(500, this.history.undoCount(PLAYER));
        Assertions.assertEquals(0, this.history.undoCount(other));
    }

    @Test
    void forgettingAPlayerEmptiesTheirHistory() {
        this.history.push(PLAYER, entry("a"));

        this.history.forget(PLAYER);

        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }
}
