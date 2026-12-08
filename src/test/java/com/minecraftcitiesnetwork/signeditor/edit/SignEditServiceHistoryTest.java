package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignEditServiceHistoryTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 0, 70, 0);
    private static final SignSide FRONT = new SignSide(POSITION, SignFace.FRONT);

    private final TestWiring wiring = new TestWiring();
    private final FakeSignAccess world = this.wiring.world;
    private final SignHistory history = this.wiring.history;
    private final SignEditService service = this.wiring.service;

    private void edit(int index, String text) {
        this.service.apply(new EditRequest(PLAYER, FRONT, FakeSignAccess.patch(index, Component.text(text)), false));
    }

    @Test
    void withNoHistoryThereIsNothingToUndoOrRedo() {
        Assertions.assertInstanceOf(HistoryResult.NothingToUndo.class, this.service.undo(PLAYER, false));
        Assertions.assertInstanceOf(HistoryResult.NothingToRedo.class, this.service.redo(PLAYER, false));
    }

    @Test
    void undoPutsBackOnlyTheLinesTheEditStaged() {
        this.world.place(POSITION, "a", "b");
        edit(0, "X");
        this.world.writeLines(FRONT, FakeSignAccess.lines("X", "changed later"));

        HistoryResult result = this.service.undo(PLAYER, false);

        HistoryResult.Applied applied = Assertions.assertInstanceOf(HistoryResult.Applied.class, result);
        Assertions.assertInstanceOf(EditResult.Changed.class, applied.result());
        Assertions.assertEquals(FakeSignAccess.lines("a", "changed later"), this.world.front(POSITION));
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
        Assertions.assertEquals(1, this.history.redoCount(PLAYER));
    }

    @Test
    void redoWritesTheStagedTextAgain() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.service.undo(PLAYER, false);

        this.service.redo(PLAYER, false);

        Assertions.assertEquals(FakeSignAccess.lines("X"), this.world.front(POSITION));
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
        Assertions.assertEquals(0, this.history.redoCount(PLAYER));
    }

    @Test
    void undoingARedoRestoresWhatWasThereJustBeforeTheRedo() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.service.undo(PLAYER, false);
        this.world.writeLines(FRONT, FakeSignAccess.lines("someone else"));
        this.service.redo(PLAYER, false);

        this.service.undo(PLAYER, false);

        Assertions.assertEquals(FakeSignAccess.lines("someone else"), this.world.front(POSITION));
    }

    @Test
    void undoAndRedoDoNotAddHistoryEntries() {
        this.world.place(POSITION, "a");
        edit(0, "X");

        this.service.undo(PLAYER, false);
        this.service.redo(PLAYER, false);

        Assertions.assertEquals(1, this.history.undoCount(PLAYER) + this.history.redoCount(PLAYER));
    }

    @Test
    void aRejectedUndoLeavesThePositionWhereItWas() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signChange = staged -> Optional.empty();

        HistoryResult result = this.service.undo(PLAYER, false);

        Assertions.assertInstanceOf(EditResult.Forbidden.class,
                Assertions.assertInstanceOf(HistoryResult.Applied.class, result).result());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
        Assertions.assertEquals(FakeSignAccess.lines("X"), this.world.front(POSITION));
    }

    @Test
    void undoOnASignThatIsGoneLeavesThePositionWhereItWas() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signs.remove(POSITION);

        HistoryResult result = this.service.undo(PLAYER, false);

        Assertions.assertInstanceOf(EditResult.SignGone.class,
                Assertions.assertInstanceOf(HistoryResult.Applied.class, result).result());
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
    }

    @Test
    void undoOnAWaxedSignNeedsTheBypass() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signs.get(POSITION).waxed = true;

        HistoryResult refused = this.service.undo(PLAYER, false);
        HistoryResult allowed = this.service.undo(PLAYER, true);

        Assertions.assertInstanceOf(EditResult.WaxedForbidden.class, ((HistoryResult.Applied) refused).result());
        Assertions.assertInstanceOf(EditResult.Changed.class, ((HistoryResult.Applied) allowed).result());
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void anUndoThatFindsTheOldTextAlreadyThereStillMovesBack() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.writeLines(FRONT, FakeSignAccess.lines("a"));

        HistoryResult result = this.service.undo(PLAYER, false);

        Assertions.assertInstanceOf(EditResult.Unchanged.class, ((HistoryResult.Applied) result).result());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void anEntryStillWorksAfterTheSignWasReplacedAtTheSamePosition() {
        this.world.place(POSITION, "a");
        edit(0, "X");
        this.world.signs.remove(POSITION);
        this.world.place(POSITION, "new sign");

        this.service.undo(PLAYER, false);

        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.front(POSITION));
    }

    @Test
    void severalEditsAreUndoneNewestFirst() {
        this.world.place(POSITION, "a", "b");
        edit(0, "X");
        edit(1, "Y");

        this.service.undo(PLAYER, false);
        Assertions.assertEquals(FakeSignAccess.lines("X", "b"), this.world.front(POSITION));
        this.service.undo(PLAYER, false);
        Assertions.assertEquals(FakeSignAccess.lines("a", "b"), this.world.front(POSITION));
    }
}
