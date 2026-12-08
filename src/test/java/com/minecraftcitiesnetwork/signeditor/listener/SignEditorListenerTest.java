package com.minecraftcitiesnetwork.signeditor.listener;

import com.minecraftcitiesnetwork.signeditor.RecordingAudience;
import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.editor.EditorSessions;
import com.minecraftcitiesnetwork.signeditor.message.MessageKeys;
import com.minecraftcitiesnetwork.signeditor.text.SignTextFormat;
import com.minecraftcitiesnetwork.signeditor.waiting.EditorSession;
import com.minecraftcitiesnetwork.signeditor.waiting.WaitingSlots;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SignEditorListenerTest {

    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 4, 64, 4);
    private static final SignSide FRONT = new SignSide(POSITION, SignFace.FRONT);

    private final TestWiring wiring = new TestWiring();
    private final UUID player = this.wiring.player;
    private final FakeSignAccess world = this.wiring.world;
    private final RecordingAudience audience = this.wiring.audience;
    private final WaitingSlots slots = this.wiring.slots;
    private final EditorSessions sessions = this.wiring.sessions;
    private final SignEditorListener listener = new SignEditorListener(this.sessions, this.wiring.actions,
            event -> false);

    @BeforeEach
    void placeTheSign() {
        this.world.place(POSITION, "a", "b");
    }

    private void opening(PlayerOpenSignEvent.Cause cause, boolean mayUseEditor) {
        this.listener.opening(this.player, FRONT, cause, mayUseEditor);
    }

    private List<Component> rewritten(String... texts) {
        SignEditorListener.Early early = this.listener.submittedEarly(this.player, FRONT, List.of(texts));
        return Assertions.assertInstanceOf(SignEditorListener.Early.Rewrite.class, early).lines();
    }

    @Test
    void aRightClickOpeningStartsASessionForAPlayerWithThePermission() {
        opening(PlayerOpenSignEvent.Cause.INTERACT, true);

        Assertions.assertInstanceOf(EditorSession.Open.class, this.slots.current(this.player));
        Assertions.assertEquals(List.of("preview"), this.world.calls);
    }

    @Test
    void withoutThePermissionThePluginDoesNothing() {
        opening(PlayerOpenSignEvent.Cause.INTERACT, false);

        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void anOpeningThatIsNotARightClickStartsNothing() {
        opening(PlayerOpenSignEvent.Cause.PLACE, true);
        opening(PlayerOpenSignEvent.Cause.PLUGIN, true);

        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void aRightClickOnASignWhoseWaxIsOffForSomeoneElsesSessionIsRefused() {
        UUID other = UUID.randomUUID();
        this.world.signs.get(POSITION).waxed = true;
        this.sessions.open(this.player, FRONT, true);

        Assertions.assertTrue(this.listener.refusesOpening(other, POSITION, PlayerOpenSignEvent.Cause.INTERACT));
        Assertions.assertFalse(this.listener.refusesOpening(other, POSITION, PlayerOpenSignEvent.Cause.PLUGIN));
        Assertions.assertFalse(this.listener.refusesOpening(this.player, POSITION, PlayerOpenSignEvent.Cause.INTERACT));
    }

    @Test
    void aRightClickOnAnOrdinarySignIsNotRefused() {
        Assertions.assertFalse(this.listener.refusesOpening(this.player, POSITION, PlayerOpenSignEvent.Cause.INTERACT));
    }

    @Test
    void earlyHandlingGivesTheConvertedLinesForASession() {
        this.sessions.startFromGame(this.player, FRONT);

        Assertions.assertEquals(List.of(Component.text("a"), SignTextFormat.toComponent("&cnew"), Component.empty(),
                Component.empty()), rewritten("a", "&cnew", "", ""));
    }

    @Test
    void earlyHandlingLeavesOtherSignChangesAlone() {
        SignEditorListener.Early early = this.listener.submittedEarly(this.player, FRONT, List.of("a", "b", "", ""));

        Assertions.assertInstanceOf(SignEditorListener.Early.NotOurs.class, early);
    }

    @Test
    void aFailureInEarlyHandlingCancelsTheSubmissionEndsTheSessionAndTellsThePlayer() {
        this.sessions.startFromGame(this.player, FRONT);

        // Two lines instead of four makes the conversion fail.
        SignEditorListener.Early early = this.listener.submittedEarly(this.player, FRONT, List.of("a", "b"));

        Assertions.assertInstanceOf(SignEditorListener.Early.Cancel.class, early);
        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertEquals(List.of(this.wiring.replies.message(MessageKeys.COMMON_ERROR)), this.audience.received);
        Assertions.assertEquals(Level.SEVERE, this.wiring.logged.getFirst().getLevel());
    }

    @Test
    void lateHandlingReportsTheResultToThePlayer() {
        this.sessions.startFromGame(this.player, FRONT);
        List<Component> lines = rewritten("changed", "b", "", "");

        this.listener.submittedLate(this.player, FRONT, false, lines);

        Assertions.assertEquals(this.wiring.replies.message(MessageKeys.EDIT_BEFORE_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(1, this.wiring.history.undoCount(this.player));
    }

    @Test
    void lateHandlingOfACancelledSubmissionSaysTheEditWasForbidden() {
        this.sessions.startFromGame(this.player, FRONT);
        List<Component> lines = rewritten("x", "b", "", "");

        this.listener.submittedLate(this.player, FRONT, true, lines);

        Assertions.assertEquals(List.of(this.wiring.replies.message(MessageKeys.EDIT_FORBIDDEN)), this.audience.received);
    }

    @Test
    void lateHandlingIgnoresSignChangesWithoutASession() {
        this.listener.submittedLate(this.player, FRONT, false, FakeSignAccess.lines("x"));

        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void lateHandlingIgnoresASubmissionEarlyHandlingDidNotTakeUp() {
        this.sessions.startFromGame(this.player, FRONT);

        this.listener.submittedLate(this.player, FRONT, false, FakeSignAccess.lines("x"));

        Assertions.assertTrue(this.audience.received.isEmpty());
        Assertions.assertInstanceOf(EditorSession.Open.class, this.slots.current(this.player));
    }

    @Test
    void aFailureInLateHandlingIsLoggedAndReported() {
        this.sessions.startFromGame(this.player, FRONT);
        List<Component> lines = rewritten("x", "b", "", "");
        this.wiring.failNextReply = true;

        this.listener.submittedLate(this.player, FRONT, false, lines);

        Assertions.assertEquals(List.of(this.wiring.replies.message(MessageKeys.COMMON_ERROR)), this.audience.received);
        Assertions.assertEquals(Level.SEVERE, this.wiring.logged.getFirst().getLevel());
        Assertions.assertNull(this.slots.current(this.player));
    }
}
