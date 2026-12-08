package com.minecraftcitiesnetwork.signeditor.clipboard;

import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ClipboardsTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 2, 64, 2);
    private static final SignSide FRONT = new SignSide(POSITION, SignFace.FRONT);

    private final TestWiring wiring = new TestWiring();
    private final FakeSignAccess world = this.wiring.world;
    private final SignHistory history = this.wiring.history;
    private final Clipboards clipboards = this.wiring.clipboards;

    @Test
    void aNewPlayerHasAnEmptyClipboard() {
        Assertions.assertTrue(this.clipboards.contents(PLAYER).isEmpty());
    }

    @Test
    void copyStoresTheSelectedLinesUnderTheirLineAndLeavesTheRestUnset() {
        this.world.place(POSITION, "a", "b", "c", "d");

        CopyResult result = this.clipboards.copy(PLAYER, FRONT, LineSelectionParser.parse("1,3"));

        LinePatch expected = FakeSignAccess.patch(0, Component.text("a"), 2, Component.text("c"));
        Assertions.assertEquals(new CopyResult.Copied(expected), result);
        Assertions.assertEquals(expected, this.clipboards.contents(PLAYER));
    }

    @Test
    void copyKeepsFormattingAndCopiesEmptyLinesAsEmpty() {
        Component fancy = Component.text("Shop", NamedTextColor.RED).clickEvent(ClickEvent.runCommand("/shop"));
        this.world.place(POSITION, "a").lines.put(SignFace.FRONT, List.of(fancy, Component.empty(), Component.empty(), Component.empty()));

        this.clipboards.copy(PLAYER, FRONT, LineSelection.ALL);

        Assertions.assertEquals(fancy, this.clipboards.contents(PLAYER).lines().get(0));
        Assertions.assertEquals(Component.empty(), this.clipboards.contents(PLAYER).lines().get(1));
        Assertions.assertEquals(4, this.clipboards.contents(PLAYER).lines().size());
    }

    @Test
    void copyOnlyReadsEvenFromAWaxedSign() {
        this.world.place(POSITION, "a").waxed = true;

        Assertions.assertInstanceOf(CopyResult.Copied.class,
                this.clipboards.copy(PLAYER, FRONT, LineSelection.ALL));
        Assertions.assertTrue(this.world.calls.isEmpty());
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void copyFromABlockThatIsNotASignIsGoneAndKeepsTheOldClipboard() {
        this.world.place(POSITION, "a");
        this.clipboards.copy(PLAYER, FRONT, LineSelectionParser.parse("1"));
        this.world.signs.remove(POSITION);

        Assertions.assertInstanceOf(CopyResult.SignGone.class,
                this.clipboards.copy(PLAYER, FRONT, LineSelectionParser.parse("1")));
        Assertions.assertEquals(FakeSignAccess.patch(0, Component.text("a")), this.clipboards.contents(PLAYER));
    }

    @Test
    void copyTakesTheSideItIsGiven() {
        this.world.place(POSITION, "front").lines.put(SignFace.BACK, FakeSignAccess.lines("back"));

        this.clipboards.copy(PLAYER, new SignSide(POSITION, SignFace.BACK), LineSelectionParser.parse("1"));

        Assertions.assertEquals(Component.text("back"), this.clipboards.contents(PLAYER).lines().get(0));
    }

    @Test
    void cutStoresTheLinesBlanksThemAndRecordsHistory() {
        this.world.place(POSITION, "a", "b", "c");

        CutResult result = this.clipboards.cut(PLAYER, FRONT, LineSelectionParser.parse("1,2"), false);

        CutResult.Cut cut = Assertions.assertInstanceOf(CutResult.Cut.class, result);
        Assertions.assertEquals(FakeSignAccess.patch(0, Component.text("a"), 1, Component.text("b")), cut.clipboard());
        Assertions.assertTrue(cut.notEmptied().isEmpty());
        Assertions.assertEquals(FakeSignAccess.lines("", "", "c"), this.world.readLines(FRONT));
        Assertions.assertEquals(cut.clipboard(), this.clipboards.contents(PLAYER));
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
    }

    @Test
    void aRejectedCutKeepsTheOldClipboard() {
        this.world.place(POSITION, "a", "b");
        this.clipboards.copy(PLAYER, FRONT, LineSelectionParser.parse("2"));
        this.world.signChange = staged -> Optional.empty();

        CutResult result = this.clipboards.cut(PLAYER, FRONT, LineSelectionParser.parse("1"), false);

        Assertions.assertInstanceOf(EditResult.Forbidden.class,
                Assertions.assertInstanceOf(CutResult.Rejected.class, result).result());
        Assertions.assertEquals(FakeSignAccess.patch(1, Component.text("b")), this.clipboards.contents(PLAYER));
    }

    @Test
    void cutOnAWaxedSignWithoutTheBypassIsRejected() {
        this.world.place(POSITION, "a").waxed = true;

        CutResult result = this.clipboards.cut(PLAYER, FRONT, LineSelectionParser.parse("1"), false);

        Assertions.assertInstanceOf(EditResult.WaxedForbidden.class, ((CutResult.Rejected) result).result());
        Assertions.assertTrue(this.clipboards.contents(PLAYER).isEmpty());
    }

    @Test
    void cuttingLinesThatAreAlreadyEmptyStillFillsTheClipboard() {
        this.world.place(POSITION);

        CutResult result = this.clipboards.cut(PLAYER, FRONT, LineSelectionParser.parse("1"), false);

        Assertions.assertEquals(FakeSignAccess.patch(0, Component.empty()), Assertions.assertInstanceOf(CutResult.Cut.class, result).clipboard());
    }

    @Test
    void linesAnotherPluginKeptFromBeingBlankedAreReported() {
        this.world.place(POSITION, "a", "b");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("", "kept"));

        CutResult result = this.clipboards.cut(PLAYER, FRONT, LineSelectionParser.parse("1,2"), false);

        Assertions.assertEquals(FakeSignAccess.patch(1, Component.text("kept")),
                Assertions.assertInstanceOf(CutResult.Cut.class, result).notEmptied());
    }

    @Test
    void aCutPutBackByAnotherPluginIsRejected() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("a"));

        Assertions.assertInstanceOf(EditResult.Forbidden.class, ((CutResult.Rejected) this.clipboards.cut(
                PLAYER, FRONT, LineSelectionParser.parse("1"), false)).result());
    }

    @Test
    void forgettingAPlayerEmptiesTheirClipboard() {
        this.world.place(POSITION, "a");
        this.clipboards.copy(PLAYER, FRONT, LineSelectionParser.parse("1"));

        this.clipboards.forget(PLAYER);

        Assertions.assertTrue(this.clipboards.contents(PLAYER).isEmpty());
    }
}
