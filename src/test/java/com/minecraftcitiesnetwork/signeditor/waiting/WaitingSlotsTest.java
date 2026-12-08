package com.minecraftcitiesnetwork.signeditor.waiting;

import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WaitingSlotsTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 4, 64, 4);
    private static final SignSide FRONT = new SignSide(POSITION, SignFace.FRONT);
    private static final EditorSession.Open SESSION = new EditorSession.Open(FRONT, List.of("a", "", "", ""));
    private static final EditorSession.Submitted SUBMITTED = new EditorSession.Submitted(FRONT,
            FakeSignAccess.lines("a"), FakeSignAccess.lines("b"));

    private final TestWiring wiring = new TestWiring();
    private final FakeSignAccess world = this.wiring.world;
    private final WaitingSlots slots = this.wiring.slots;

    private void openWaxedSession(UUID player) {
        this.world.place(POSITION, "a").waxed = true;
        this.slots.replace(player, SESSION);
        this.slots.takeWaxOff(player);
        this.world.calls.clear();
    }

    @Test
    void theWaxIsOffOnlyForAPlayerWithAnEditorSession() {
        this.world.place(POSITION, "a").waxed = true;
        this.slots.replace(PLAYER, new PendingAction.Wax());

        Assertions.assertThrows(IllegalStateException.class, () -> this.slots.takeWaxOff(PLAYER));
        Assertions.assertThrows(IllegalStateException.class, () -> this.slots.takeWaxOff(OTHER));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void aSessionThatFollowsOneOnTheSameSignKeepsTheWaxOff() {
        openWaxedSession(PLAYER);

        this.slots.replace(PLAYER, new EditorSession.Open(new SignSide(POSITION, SignFace.BACK), List.of("", "", "", "")));
        boolean waxedMeanwhile = this.world.isWaxed(POSITION);
        this.slots.complete(PLAYER);

        Assertions.assertFalse(waxedMeanwhile);
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void aSessionThatFollowsOneOnAnotherSignPutsTheWaxBack() {
        openWaxedSession(PLAYER);
        SignPosition elsewhere = new SignPosition(POSITION.world(), 8, 64, 8);

        this.slots.replace(PLAYER, new EditorSession.Open(new SignSide(elsewhere, SignFace.FRONT), List.of("", "", "", "")));

        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void aPlayerHasOneThingOutstandingAtMost() {
        this.slots.replace(PLAYER, new PendingAction.Wax());
        this.slots.replace(PLAYER, new PendingAction.Unwax());

        Assertions.assertEquals(new PendingAction.Unwax(), this.slots.current(PLAYER));
        Assertions.assertNull(this.slots.current(OTHER));
    }

    @Test
    void replacingASessionShowsThePlayerTheRealSignAndPutsTheWaxBack() {
        openWaxedSession(PLAYER);

        this.slots.replace(PLAYER, new PendingAction.Wax());

        Assertions.assertEquals(List.of("wax-on", "real"), this.world.calls);
        Assertions.assertEquals(new PendingAction.Wax(), this.slots.current(PLAYER));
    }

    @Test
    void clearingASessionOnASignWithoutWaxLeavesTheWaxAlone() {
        this.world.place(POSITION, "a");
        this.slots.replace(PLAYER, SESSION);
        this.slots.takeWaxOff(PLAYER);

        Assertions.assertTrue(this.slots.clear(PLAYER));

        Assertions.assertEquals(List.of("real"), this.world.calls);
        Assertions.assertNull(this.slots.current(PLAYER));
    }

    @Test
    void anAbandonedSessionLosesTheGamesLeaveToSubmit() {
        this.world.place(POSITION, "a");
        this.slots.replace(PLAYER, SESSION);
        this.world.editors.put(POSITION, PLAYER);

        this.slots.clear(PLAYER);

        Assertions.assertNull(this.world.editorOf(POSITION));
    }

    @Test
    void aCompletedSessionLosesTheGamesLeaveToSubmit() {
        this.world.place(POSITION, "a");
        this.slots.replace(PLAYER, SESSION);
        this.world.editors.put(POSITION, PLAYER);

        this.slots.complete(PLAYER);

        Assertions.assertNull(this.world.editorOf(POSITION));
    }

    @Test
    void abandoningASessionLeavesAnotherPlayersLeaveToSubmitAlone() {
        this.world.place(POSITION, "a");
        this.slots.replace(PLAYER, SESSION);
        this.world.editors.put(POSITION, OTHER);

        this.slots.clear(PLAYER);

        Assertions.assertEquals(OTHER, this.world.editorOf(POSITION));
    }

    @Test
    void aSessionThatFollowsOneOnTheSameSignKeepsTheGamesLeaveToSubmit() {
        this.world.place(POSITION, "a");
        this.slots.replace(PLAYER, SESSION);
        this.world.editors.put(POSITION, PLAYER);

        this.slots.replace(PLAYER, new EditorSession.Open(new SignSide(POSITION, SignFace.BACK), List.of("", "", "", "")));

        Assertions.assertEquals(PLAYER, this.world.editorOf(POSITION));
    }

    @Test
    void clearingAnEmptySlotDoesNothing() {
        Assertions.assertFalse(this.slots.clear(PLAYER));
        Assertions.assertEquals(List.of(), this.world.calls);
    }

    @Test
    void completingASessionPutsTheWaxBackAndShowsNothing() {
        openWaxedSession(PLAYER);

        this.slots.complete(PLAYER);

        Assertions.assertEquals(List.of("wax-on"), this.world.calls);
        Assertions.assertNull(this.slots.current(PLAYER));
    }

    @Test
    void aSessionMovesOnToItsNextStageWithoutBeingAbandoned() {
        openWaxedSession(PLAYER);
        this.slots.advance(PLAYER, SUBMITTED);

        Assertions.assertEquals(SUBMITTED, this.slots.current(PLAYER));
        Assertions.assertEquals(List.of(), this.world.calls);
    }

    @Test
    void onlyAnOpenSessionOnTheSameSideCanBeSubmitted() {
        this.slots.replace(PLAYER, new PendingAction.Wax());
        Assertions.assertThrows(IllegalStateException.class, () -> this.slots.advance(PLAYER, SUBMITTED));
        Assertions.assertThrows(IllegalStateException.class, () -> this.slots.advance(OTHER, SUBMITTED));

        this.slots.replace(PLAYER, new EditorSession.Open(new SignSide(POSITION, SignFace.BACK), List.of("", "", "", "")));
        Assertions.assertThrows(IllegalStateException.class, () -> this.slots.advance(PLAYER, SUBMITTED));

        this.slots.replace(PLAYER, SESSION);
        this.slots.advance(PLAYER, SUBMITTED);
        Assertions.assertThrows(IllegalStateException.class, () -> this.slots.advance(PLAYER, SUBMITTED));
    }

    @Test
    void theOpenSessionsAreListedByPlayer() {
        this.slots.replace(PLAYER, SESSION);
        this.slots.replace(OTHER, new PendingAction.Wax());

        Assertions.assertEquals(Map.of(PLAYER, SESSION), this.slots.sessions());
    }

    @Test
    void clearingAllAbandonsEveryPlayersSession() {
        openWaxedSession(PLAYER);
        this.slots.replace(OTHER, new PendingAction.Wax());

        this.slots.clearAll();

        Assertions.assertNull(this.slots.current(PLAYER));
        Assertions.assertNull(this.slots.current(OTHER));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }
}
