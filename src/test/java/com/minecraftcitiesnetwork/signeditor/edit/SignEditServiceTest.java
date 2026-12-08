package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.history.HistoryEntry;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignEditServiceTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 10, 64, -3);
    private static final SignSide FRONT = new SignSide(POSITION, SignFace.FRONT);

    private final TestWiring wiring = new TestWiring();
    private final FakeSignAccess world = this.wiring.world;
    private final SignHistory history = this.wiring.history;
    private final WaxSuspensions suspensions = this.wiring.suspensions;
    private final SignEditService service = this.wiring.service;

    private EditRequest request(LinePatch staged, boolean bypass) {
        return new EditRequest(PLAYER, FRONT, staged, bypass);
    }

    @Test
    void stagedLinesAreWrittenAndTheOthersAreKept() {
        this.world.place(POSITION, "a", "b", "c", "d");

        EditResult result = this.service.apply(request(FakeSignAccess.patch(1, Component.text("X"), 3, Component.empty()), false));

        EditResult.Changed changed = Assertions.assertInstanceOf(EditResult.Changed.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("a", "b", "c", "d"), changed.before());
        Assertions.assertEquals(FakeSignAccess.lines("a", "X", "c", ""), changed.staged());
        Assertions.assertEquals(FakeSignAccess.lines("a", "X", "c", ""), changed.after());
        Assertions.assertFalse(changed.modifiedByAnotherPlugin());
        Assertions.assertEquals(FakeSignAccess.lines("a", "X", "c", ""), this.world.front(POSITION));
        Assertions.assertEquals(List.of("event", "write"), this.world.calls);
    }

    @Test
    void theOtherSideIsNotTouched() {
        this.world.place(POSITION, "a").lines.put(SignFace.BACK, FakeSignAccess.lines("back"));

        this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false));

        Assertions.assertEquals(FakeSignAccess.lines("back"), this.world.readLines(new SignSide(POSITION, SignFace.BACK)));
    }

    @Test
    void stagingTheTextTheSignAlreadyHasIsUnchanged() {
        this.world.place(POSITION, "a");

        EditResult result = this.service.apply(request(FakeSignAccess.patch(0, Component.text("a")), false));

        Assertions.assertEquals(new EditResult.Unchanged(FakeSignAccess.lines("a")), result);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void aCancelledEventIsForbiddenAndNothingIsWritten() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.empty();

        EditResult result = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.Forbidden.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.front(POSITION));
        Assertions.assertEquals(List.of("event"), this.world.calls);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void linesChangedByAnotherPluginAreHonoured() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("censored"));

        EditResult result = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false));

        EditResult.Changed changed = Assertions.assertInstanceOf(EditResult.Changed.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("censored"), changed.after());
        Assertions.assertTrue(changed.modifiedByAnotherPlugin());
        Assertions.assertEquals(FakeSignAccess.lines("censored"), this.world.front(POSITION));
    }

    @Test
    void anEditPutBackByAnotherPluginIsReverted() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> Optional.of(FakeSignAccess.lines("a"));

        EditResult result = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.Forbidden.class, result);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void aBlockThatIsNotASignIsGone() {
        EditResult result = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.SignGone.class, result);
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void aSignRemovedDuringTheEventIsGone() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> {
            this.world.signs.remove(POSITION);
            return Optional.of(staged);
        };

        Assertions.assertInstanceOf(EditResult.SignGone.class,
                this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false)));
    }

    @Test
    void aChangeIsPushedToHistoryWithItsStagedLinesAndTheLinesBefore() {
        this.world.place(POSITION, "a", "b");

        this.service.apply(request(FakeSignAccess.patch(1, Component.text("X")), false));

        Assertions.assertEquals(new HistoryEntry(FRONT, FakeSignAccess.patch(1, Component.text("X")),
                FakeSignAccess.lines("a", "b")), this.history.nextUndo(PLAYER).orElseThrow());
    }

    @Test
    void aWaxedSignIsRefusedWithoutTheBypassAndStaysAsItWas() {
        this.world.place(POSITION, "a").waxed = true;

        EditResult result = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false));

        Assertions.assertInstanceOf(EditResult.WaxedForbidden.class, result);
        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.front(POSITION));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void withTheBypassAWaxedSignIsEditedWithItsWaxLeftOn() {
        this.world.place(POSITION, "a").waxed = true;

        EditResult result = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), true));

        Assertions.assertInstanceOf(EditResult.Changed.class, result);
        Assertions.assertEquals(List.of("event", "write"), this.world.calls);
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void anUnwaxedSignIsNeverWaxedByAnEdit() {
        this.world.place(POSITION, "a");

        this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), true));

        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertEquals(List.of("event", "write"), this.world.calls);
    }

    @Test
    void aSignThatIsGoneIsRefusedBeforeAnythingElse() {
        Assertions.assertEquals(Optional.of(new EditResult.SignGone()),
                this.service.refusal(FRONT, true));
    }

    @Test
    void aWaxedSignIsRefusedOnlyWithoutTheBypass() {
        this.world.place(POSITION, "a").waxed = true;

        Assertions.assertEquals(Optional.of(new EditResult.WaxedForbidden()),
                this.service.refusal(FRONT, false));
        Assertions.assertTrue(this.service.refusal(FRONT, true).isEmpty());
    }

    @Test
    void aSubmissionThatChangedTheSignIsRememberedWithTheLinesThePlayerChanged() {
        LinePatch staged = FakeSignAccess.patch(0, Component.text("X"));

        EditResult result = this.service.conclude(PLAYER, FRONT, FakeSignAccess.lines("a"),
                FakeSignAccess.lines("X"), FakeSignAccess.lines("X"));

        Assertions.assertEquals(new EditResult.Changed(FakeSignAccess.lines("a"), FakeSignAccess.lines("X"),
                FakeSignAccess.lines("X")), result);
        Assertions.assertEquals(new HistoryEntry(FRONT, staged, FakeSignAccess.lines("a")),
                this.history.nextUndo(PLAYER).orElseThrow());
    }

    @Test
    void aSubmissionThatLeftTheSignAsItWasIsNotRemembered() {
        EditResult unchanged = this.service.conclude(PLAYER, FRONT, FakeSignAccess.lines("a"),
                FakeSignAccess.lines("a"), FakeSignAccess.lines("a"));
        EditResult putBack = this.service.conclude(PLAYER, FRONT, FakeSignAccess.lines("a"),
                FakeSignAccess.lines("X"), FakeSignAccess.lines("a"));

        Assertions.assertInstanceOf(EditResult.Unchanged.class, unchanged);
        Assertions.assertInstanceOf(EditResult.Forbidden.class, putBack);
        Assertions.assertEquals(0, this.history.undoCount(PLAYER));
    }

    @Test
    void aSignWhoseWaxIsOffForAnEditorSessionStillCountsAsWaxed() {
        this.world.place(POSITION, "a").waxed = true;
        this.suspensions.suspend(POSITION, UUID.randomUUID());

        EditResult refused = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), false));
        EditResult allowed = this.service.apply(request(FakeSignAccess.patch(0, Component.text("X")), true));

        Assertions.assertFalse(this.world.isWaxed(POSITION));
        Assertions.assertInstanceOf(EditResult.WaxedForbidden.class, refused);
        Assertions.assertInstanceOf(EditResult.Changed.class, allowed);
    }

    @Test
    void askingAgainForTextAnotherPluginStoresAsADifferentTreeIsUnchanged() {
        Component typed = Component.text().append(Component.text("X", null, TextDecoration.BOLD)).build();
        this.world.place(POSITION, "a");
        // Stands in for a plugin that rewrites every line it is shown, without changing what it says.
        this.world.signChange = lines -> Optional.of(lines.stream().map(Component::compact).toList());

        EditResult first = this.service.apply(request(FakeSignAccess.patch(0, typed), false));
        EditResult second = this.service.apply(request(FakeSignAccess.patch(0, typed), false));

        Assertions.assertFalse(Assertions.assertInstanceOf(EditResult.Changed.class, first).modifiedByAnotherPlugin());
        Assertions.assertInstanceOf(EditResult.Unchanged.class, second);
        Assertions.assertEquals(1, this.history.undoCount(PLAYER));
    }
}
