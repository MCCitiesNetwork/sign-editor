package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParser;
import java.util.List;
import java.util.TreeMap;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LinePatchTest {

    private static final List<Component> SIDE = FakeSignAccess.lines("a", "b", "c", "d");
    private static final Component NEW = Component.text("X");

    @Test
    void everySelectedLineGetsTheSameComponent() {
        LinePatch patch = LinePatch.of(LineSelectionParser.parse("1,3"), NEW);

        Assertions.assertEquals(FakeSignAccess.patch(0, NEW, 2, NEW), patch);
    }

    @Test
    void theSelectedLinesOfASideAreTaken() {
        LinePatch patch = LinePatch.selected(LineSelectionParser.parse("2-3"), SIDE);

        Assertions.assertEquals(FakeSignAccess.patch(1, Component.text("b"), 2, Component.text("c")), patch);
    }

    @Test
    void aPatchIsWrittenOverASideAndLeavesTheOtherLines() {
        List<Component> patched = FakeSignAccess.patch(1, NEW).applyTo(SIDE);

        Assertions.assertEquals(List.of(Component.text("a"), NEW, Component.text("c"), Component.text("d")), patched);
        Assertions.assertEquals(FakeSignAccess.lines("a", "b", "c", "d"), SIDE);
    }

    @Test
    void theDifferenceHoldsOnlyTheLinesThatChanged() {
        List<Component> changed = FakeSignAccess.patch(0, NEW, 3, NEW).applyTo(SIDE);

        Assertions.assertEquals(FakeSignAccess.patch(0, NEW, 3, NEW), LinePatch.difference(SIDE, changed));
        Assertions.assertTrue(LinePatch.difference(SIDE, SIDE).isEmpty());
    }

    @Test
    void theSameLinesCanBeTakenFromAnotherSide() {
        LinePatch taken = FakeSignAccess.patch(0, NEW, 3, NEW).takenFrom(SIDE);

        Assertions.assertEquals(FakeSignAccess.patch(0, Component.text("a"), 3, Component.text("d")), taken);
    }

    @Test
    void aPatchOfEveryLineReplacesTheWholeSide() {
        Assertions.assertEquals(List.of(NEW, NEW, NEW, NEW), LinePatch.of(LineSelection.ALL, NEW).applyTo(SIDE));
    }

    @Test
    void aPatchKeepsItsOwnCopyOfTheLines() {
        TreeMap<Integer, Component> lines = new TreeMap<>();
        lines.put(0, NEW);
        LinePatch patch = new LinePatch(lines);

        lines.put(1, NEW);

        Assertions.assertEquals(1, patch.lines().size());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> patch.lines().put(2, NEW));
    }
}
