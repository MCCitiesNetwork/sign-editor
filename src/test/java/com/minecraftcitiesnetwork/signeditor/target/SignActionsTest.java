package com.minecraftcitiesnetwork.signeditor.target;

import com.minecraftcitiesnetwork.signeditor.RecordingAudience;
import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.clipboard.Clipboards;
import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.editor.EditorSessions;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import com.minecraftcitiesnetwork.signeditor.message.MessageKeys;
import com.minecraftcitiesnetwork.signeditor.message.SignReplies;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParser;
import com.minecraftcitiesnetwork.signeditor.waiting.EditorSession;
import com.minecraftcitiesnetwork.signeditor.waiting.PendingAction;
import com.minecraftcitiesnetwork.signeditor.waiting.WaitingSlots;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignActionsTest {

    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 1, 65, 1);
    private static final SignSide TARGET = new SignSide(POSITION, SignFace.FRONT);

    private final TestWiring wiring = new TestWiring();
    private final UUID player = this.wiring.player;
    private final FakeSignAccess world = this.wiring.world;
    private final FakeSignTargeter targeter = this.wiring.targeter;
    private final RecordingAudience audience = this.wiring.audience;
    private final SignReplies replies = this.wiring.replies;
    private final WaitingSlots slots = this.wiring.slots;
    private final SignHistory history = this.wiring.history;
    private final Clipboards clipboards = this.wiring.clipboards;
    private final EditorSessions sessions = this.wiring.sessions;
    private final SignActions actions = this.wiring.actions;

    private Component key(String key) {
        return this.replies.message(key);
    }

    private static PendingAction setLine(int index, String text) {
        return new PendingAction.ChangeText(FakeSignAccess.patch(index, Component.text(text)), false);
    }

    @Test
    void lookingAtASignAppliesTheActionAtOnce() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;

        this.actions.request(this.player, setLine(0, "X"));

        Assertions.assertEquals(FakeSignAccess.lines("X"), this.world.front(POSITION));
        Assertions.assertEquals(key(MessageKeys.EDIT_BEFORE_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(10, this.audience.received.size());
        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void notLookingAtASignStoresTheActionAndAsksForARightClick() {
        this.world.place(POSITION, "a");

        this.actions.request(this.player, setLine(0, "X"));

        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.front(POSITION));
        Assertions.assertEquals(List.of(key(MessageKeys.TARGET_RIGHT_CLICK_SIGN)), this.audience.received);
        Assertions.assertInstanceOf(PendingAction.class, this.slots.current(this.player));
    }

    @Test
    void aRightClickAppliesThePendingActionToTheSideFacingThePlayer() {
        this.world.place(POSITION, "a");
        this.targeter.facing = SignFace.BACK;
        this.actions.request(this.player, setLine(0, "X"));

        Assertions.assertTrue(this.actions.completePending(this.player, POSITION));

        Assertions.assertEquals(FakeSignAccess.lines("X"), this.world.readLines(new SignSide(POSITION, SignFace.BACK)));
        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.front(POSITION));
        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void aRightClickWithNothingPendingIsNotThePluginsBusiness() {
        this.world.place(POSITION, "a");

        Assertions.assertFalse(this.actions.completePending(this.player, POSITION));
        Assertions.assertTrue(this.world.calls.isEmpty());
        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void aNewPendingActionReplacesTheOldOne() {
        this.world.place(POSITION, "a");
        this.actions.request(this.player, setLine(0, "first"));
        this.actions.request(this.player, setLine(0, "second"));

        this.actions.completePending(this.player, POSITION);

        Assertions.assertEquals(FakeSignAccess.lines("second"), this.world.front(POSITION));
    }

    @Test
    void aNewPendingActionEndsAnOpenEditorSessionWithItsCleanUp() {
        this.world.place(POSITION, "a");
        this.sessions.startFromGame(this.player, TARGET);

        this.actions.request(this.player, new PendingAction.Wax());

        Assertions.assertInstanceOf(PendingAction.class, this.slots.current(this.player));
        Assertions.assertEquals("real", this.world.calls.getLast());
    }

    @Test
    void clearingStagesEmptyLines() {
        this.world.place(POSITION, "a", "b", "c", "d");
        this.targeter.inView = TARGET;
        LinePatch all = FakeSignAccess.patch(0, Component.empty(), 1, Component.empty(), 2, Component.empty(), 3, Component.empty());

        this.actions.request(this.player, new PendingAction.ChangeText(all, false));

        Assertions.assertEquals(FakeSignAccess.lines(), this.world.front(POSITION));
    }

    @Test
    void copyFillsTheClipboardAndListsIt() {
        this.world.place(POSITION, "a", "b");
        this.targeter.inView = TARGET;

        this.actions.request(this.player, new PendingAction.Copy(LineSelection.ALL));

        Assertions.assertEquals(4, this.clipboards.contents(this.player).lines().size());
        Assertions.assertEquals(key(MessageKeys.CLIPBOARD_COPIED_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(5, this.audience.received.size());
    }

    @Test
    void cutBlanksTheLinesAndPrintsNoBeforeAndAfterReport() {
        this.world.place(POSITION, "a", "b");
        this.targeter.inView = TARGET;

        this.actions.request(this.player, new PendingAction.Cut(LineSelection.ALL, false));

        Assertions.assertEquals(FakeSignAccess.lines(), this.world.front(POSITION));
        Assertions.assertEquals(key(MessageKeys.CLIPBOARD_CUT_HEADER), this.audience.received.getFirst());
        Assertions.assertEquals(5, this.audience.received.size());
    }

    @Test
    void pasteWithAnEmptyClipboardRepliesAtOnceAndStoresNothing() {
        this.actions.paste(this.player, false);

        Assertions.assertEquals(List.of(key(MessageKeys.CLIPBOARD_EMPTY)), this.audience.received);
        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void pasteWritesTheCopiedLinesLeavesTheOthersAndKeepsTheClipboard() {
        SignPosition source = new SignPosition(POSITION.world(), 50, 65, 50);
        this.world.place(source, "one", "two", "three");
        this.clipboards.copy(this.player, new SignSide(source, SignFace.FRONT), LineSelectionParser.parse("1,3"));
        this.world.place(POSITION, "a", "b", "c", "d");
        this.targeter.inView = TARGET;

        this.actions.paste(this.player, false);
        this.actions.paste(this.player, false);

        Assertions.assertEquals(FakeSignAccess.lines("one", "b", "three", "d"), this.world.front(POSITION));
        Assertions.assertEquals(2, this.clipboards.contents(this.player).lines().size());
    }

    @Test
    void pasteWaitsForARightClickWhenNoSignIsInView() {
        this.world.place(POSITION, "one");
        this.clipboards.copy(this.player, TARGET, LineSelection.ALL);

        this.actions.paste(this.player, false);

        Assertions.assertInstanceOf(PendingAction.Paste.class, this.slots.current(this.player));
    }

    @Test
    void undoAndRedoNeedNoTargetAndReportTheEdit() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;
        this.actions.request(this.player, setLine(0, "X"));
        this.targeter.inView = null;
        this.audience.received.clear();

        this.actions.undo(this.player, false);
        Assertions.assertEquals(FakeSignAccess.lines("a"), this.world.front(POSITION));
        this.actions.redo(this.player, false);
        Assertions.assertEquals(FakeSignAccess.lines("X"), this.world.front(POSITION));
        Assertions.assertEquals(20, this.audience.received.size());
    }

    @Test
    void undoWithNoHistorySaysSo() {
        this.actions.undo(this.player, false);
        this.actions.redo(this.player, false);

        Assertions.assertEquals(List.of(key(MessageKeys.HISTORY_NOTHING_TO_UNDO), key(MessageKeys.HISTORY_NOTHING_TO_REDO)),
                this.audience.received);
    }

    @Test
    void waxAndUnwaxReportTheirOutcome() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;

        this.actions.request(this.player, new PendingAction.Wax());
        this.actions.request(this.player, new PendingAction.Wax());
        this.actions.request(this.player, new PendingAction.Unwax());

        Assertions.assertEquals(List.of(key(MessageKeys.WAX_APPLIED), key(MessageKeys.EDIT_UNCHANGED),
                key(MessageKeys.WAX_REMOVED)), this.audience.received);
    }

    @Test
    void openingTheEditorStartsASessionAndSaysNothing() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;

        this.actions.request(this.player, new PendingAction.OpenEditor(false));

        Assertions.assertInstanceOf(EditorSession.class, this.slots.current(this.player));
        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void anEditorThatCannotOpenIsReported() {
        this.world.place(POSITION, "a");
        this.world.editorOpens = false;
        this.targeter.inView = TARGET;

        this.actions.request(this.player, new PendingAction.OpenEditor(false));

        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_EDITOR_FAILED)), this.audience.received);
    }

    @Test
    void cancelEndsAPendingActionOrASession() {
        this.world.place(POSITION, "a");
        this.actions.request(this.player, new PendingAction.Wax());
        this.audience.received.clear();

        this.actions.cancel(this.player);
        this.sessions.startFromGame(this.player, TARGET);
        this.actions.cancel(this.player);
        this.actions.cancel(this.player);

        Assertions.assertEquals(List.of(key(MessageKeys.PENDING_CANCELLED), key(MessageKeys.PENDING_CANCELLED),
                key(MessageKeys.PENDING_NONE_TO_CANCEL)), this.audience.received);
        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void statusShowsHistoryTheWaitingActionAndTheClipboard() {
        this.world.place(POSITION, "a");
        this.clipboards.copy(this.player, TARGET, LineSelection.ALL);
        this.actions.request(this.player, new PendingAction.Wax());
        this.audience.received.clear();

        this.actions.status(this.player);

        Assertions.assertEquals(this.replies.status(0, 0, new PendingAction.Wax(), this.clipboards.contents(this.player)),
                this.audience.received);
    }

    @Test
    void statusNamesAnOpenEditorSessionAsTheWaitingAction() {
        this.world.place(POSITION, "a");
        this.sessions.startFromGame(this.player, TARGET);

        this.actions.status(this.player);

        Assertions.assertEquals(this.replies.status(0, 0, this.slots.current(this.player),
                LinePatch.EMPTY), this.audience.received);
        Assertions.assertTrue(this.audience.received.contains(this.replies.status(0, 0,
                new PendingAction.OpenEditor(false), LinePatch.EMPTY).get(1)));
    }

    @Test
    void aSubmissionIsReportedLikeAnyEdit() {
        this.actions.reportSubmission(this.player, new EditResult.Forbidden());

        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_FORBIDDEN)), this.audience.received);
    }

    @Test
    void forgettingAPlayerEndsEverythingAndSendsNothing() {
        this.world.place(POSITION, "a");
        this.targeter.inView = TARGET;
        this.actions.request(this.player, setLine(0, "X"));
        this.clipboards.copy(this.player, TARGET, LineSelection.ALL);
        this.targeter.inView = null;
        this.actions.request(this.player, new PendingAction.Wax());
        this.audience.received.clear();

        this.actions.forget(this.player);

        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertTrue(this.clipboards.contents(this.player).isEmpty());
        Assertions.assertEquals(0, this.history.undoCount(this.player));
        Assertions.assertTrue(this.audience.received.isEmpty());
    }

    @Test
    void aPlayerWhoIsNoLongerOnlineGetsNoReplyAndNoError() {
        UUID gone = UUID.randomUUID();

        Assertions.assertDoesNotThrow(() -> this.actions.request(gone, new PendingAction.Wax()));
        Assertions.assertDoesNotThrow(() -> this.actions.status(gone));
    }

    @Test
    void anActionOnTheSignInViewAlsoReplacesWhatWasOutstanding() {
        this.world.place(POSITION, "a");
        this.sessions.startFromGame(this.player, TARGET);
        this.targeter.inView = TARGET;

        this.actions.request(this.player, setLine(0, "X"));

        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertTrue(this.world.calls.contains("real"));
    }

    @Test
    void aFailureWhileApplyingAPendingActionIsLoggedReportedAndStillClaimsTheClick() {
        this.world.place(POSITION, "a");
        this.world.signChange = staged -> {
            throw new IllegalStateException("another plugin broke");
        };
        this.actions.request(this.player, setLine(0, "X"));
        this.audience.received.clear();

        Assertions.assertTrue(this.actions.completePending(this.player, POSITION));

        Assertions.assertEquals(List.of(key(MessageKeys.COMMON_ERROR)), this.audience.received);
        Assertions.assertEquals(Level.SEVERE, this.wiring.logged.getFirst().getLevel());
        Assertions.assertNotNull(this.wiring.logged.getFirst().getThrown());
    }

    @Test
    void aFailureAbandonsWhatThePlayerHadOutstanding() {
        this.world.place(POSITION, "a");
        this.sessions.startFromGame(this.player, TARGET);

        this.actions.failed(this.player, "A test failure.", new IllegalStateException("broken"));

        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertEquals("real", this.world.calls.getLast());
        Assertions.assertEquals(List.of(key(MessageKeys.COMMON_ERROR)), this.audience.received);
    }

    @Test
    void theTextInViewIsGivenTheWayAPlayerWouldTypeIt() {
        this.world.place(POSITION, "a", "b");
        this.world.signs.get(POSITION).lines.put(SignFace.FRONT, List.of(
                Component.text("Hi", NamedTextColor.RED), Component.text("b"), Component.empty(), Component.empty()));

        Assertions.assertEquals(List.of(), this.actions.textInView(this.player, LineSelection.ALL));
        this.targeter.inView = TARGET;
        Assertions.assertEquals(List.of("&cHi", "b"),
                this.actions.textInView(this.player, LineSelectionParser.parse("1-2")));
    }

    @Test
    void aClickOnABlockThatIsNotASignLeavesTheActionWaiting() {
        this.actions.request(this.player, new PendingAction.Wax());
        this.targeter.signThere = false;

        Assertions.assertFalse(this.actions.completePending(this.player, POSITION));

        Assertions.assertEquals(new PendingAction.Wax(), this.slots.current(this.player));
    }

    @Test
    void aSessionTheGameGaveUpOnIsEndedAndThePlayerIsTold() {
        this.world.place(POSITION, "a").waxed = true;
        this.targeter.inView = TARGET;
        this.actions.request(this.player, new PendingAction.OpenEditor(true));
        this.actions.endOrphanedSessions();
        Assertions.assertInstanceOf(EditorSession.class, this.slots.current(this.player));

        this.world.editors.remove(POSITION);
        this.actions.endOrphanedSessions();

        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_EDITOR_CLOSED)), this.audience.received);
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void aSignAnotherPlayerHasOpenIsNotOpenedAgain() {
        this.world.place(POSITION, "a");
        this.world.editors.put(POSITION, UUID.randomUUID());
        this.targeter.inView = TARGET;

        this.actions.request(this.player, new PendingAction.OpenEditor(false));

        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_EDITOR_IN_USE)), this.audience.received);
        Assertions.assertNull(this.slots.current(this.player));
    }
}
