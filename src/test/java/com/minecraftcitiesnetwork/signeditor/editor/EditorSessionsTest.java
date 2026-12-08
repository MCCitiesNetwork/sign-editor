package com.minecraftcitiesnetwork.signeditor.editor;

import com.minecraftcitiesnetwork.signeditor.TestWiring;
import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.history.HistoryEntry;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import com.minecraftcitiesnetwork.signeditor.text.SignTextFormat;
import com.minecraftcitiesnetwork.signeditor.waiting.EditorSession;
import com.minecraftcitiesnetwork.signeditor.waiting.PendingAction;
import com.minecraftcitiesnetwork.signeditor.waiting.WaitingSlots;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EditorSessionsTest {

    private static final SignPosition POSITION = new SignPosition(UUID.randomUUID(), 3, 64, 3);
    private static final SignPosition OTHER = new SignPosition(POSITION.world(), 9, 64, 9);
    private static final SignSide FRONT = new SignSide(POSITION, SignFace.FRONT);
    private static final SignSide BACK = new SignSide(POSITION, SignFace.BACK);
    private static final SignSide OTHER_FRONT = new SignSide(OTHER, SignFace.FRONT);
    private static final Component RICH = Component.text("Shop", NamedTextColor.RED)
            .clickEvent(ClickEvent.runCommand("/shop"));
    private static final List<Component> ORIGINAL = List.of(RICH, Component.text("b"), Component.empty(), Component.empty());
    private static final List<String> SHOWN = List.of("&cShop", "b", "", "");
    private static final Component NEW = SignTextFormat.toComponent("&aNew");

    private final TestWiring wiring = new TestWiring();
    private final UUID player = this.wiring.player;
    private final FakeSignAccess world = this.wiring.world;
    private final WaitingSlots slots = this.wiring.slots;
    private final SignHistory history = this.wiring.history;
    private final EditorSessions sessions = this.wiring.sessions;

    @BeforeEach
    void placeTheSign() {
        this.world.place(POSITION).lines.put(SignFace.FRONT, ORIGINAL);
    }

    private List<Component> submit(String... texts) {
        return this.sessions.submitted(this.player, FRONT, List.of(texts)).orElseThrow();
    }

    @Test
    void openingShowsThePlayerTheEditableFormThenOpensTheEditor() {
        OpenResult result = this.sessions.open(this.player, FRONT, false);

        Assertions.assertInstanceOf(OpenResult.Opened.class, result);
        Assertions.assertEquals(List.of("preview", "open"), this.world.calls);
        Assertions.assertEquals(List.of(Component.text("&cShop"), Component.text("b"), Component.empty(), Component.empty()),
                this.world.previews.getFirst());
        Assertions.assertEquals(ORIGINAL, this.world.readLines(FRONT));
        Assertions.assertEquals(new EditorSession.Open(FRONT, SHOWN), this.slots.current(this.player));
    }

    @Test
    void openingABlockThatIsNotASignIsGone() {
        Assertions.assertEquals(new OpenResult.Refused(new EditResult.SignGone()),
                this.sessions.open(this.player, OTHER_FRONT, false));
        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void aWaxedSignIsRefusedWithoutTheBypass() {
        this.world.signs.get(POSITION).waxed = true;

        Assertions.assertEquals(new OpenResult.Refused(new EditResult.WaxedForbidden()),
                this.sessions.open(this.player, FRONT, false));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void aSignAnotherPlayerHasOpenIsInUse() {
        this.world.editors.put(POSITION, UUID.randomUUID());

        Assertions.assertInstanceOf(OpenResult.InUse.class, this.sessions.open(this.player, FRONT, false));

        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertTrue(this.world.calls.isEmpty());
    }

    @Test
    void aSignThePlayerAlreadyHasOpenIsOpenedAgain() {
        this.sessions.open(this.player, FRONT, false);

        Assertions.assertInstanceOf(OpenResult.Opened.class, this.sessions.open(this.player, BACK, false));
        Assertions.assertEquals(BACK, ((EditorSession) this.slots.current(this.player)).side());
    }

    @Test
    void withTheBypassTheWaxIsOffWhileTheSessionLasts() {
        this.world.signs.get(POSITION).waxed = true;

        this.sessions.open(this.player, FRONT, true);

        Assertions.assertEquals(List.of("preview", "wax-off", "open"), this.world.calls);
        Assertions.assertFalse(this.world.isWaxed(POSITION));
    }

    @Test
    void whenTheEditorCannotOpenTheSessionEndsWithItsCleanUp() {
        this.world.signs.get(POSITION).waxed = true;
        this.world.editorOpens = false;

        OpenResult result = this.sessions.open(this.player, FRONT, true);

        Assertions.assertInstanceOf(OpenResult.Failed.class, result);
        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertEquals(List.of("preview", "wax-off", "open", "wax-on", "real"), this.world.calls);
    }

    @Test
    void theGameOpeningTheEditorStartsASessionWithoutOpeningItAgain() {
        this.sessions.startFromGame(this.player, FRONT);

        Assertions.assertEquals(List.of("preview"), this.world.calls);
        Assertions.assertEquals(new EditorSession.Open(FRONT, SHOWN), this.slots.current(this.player));
    }

    @Test
    void theGameOpeningTheEditorOnABlockThatIsNotASignStartsNothing() {
        this.sessions.startFromGame(this.player, OTHER_FRONT);

        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void startingASessionDropsAPendingAction() {
        this.slots.replace(this.player, new PendingAction.Wax());

        this.sessions.startFromGame(this.player, FRONT);

        Assertions.assertInstanceOf(EditorSession.class, this.slots.current(this.player));
    }

    @Test
    void aPlayerWhoRightClicksTheWaxedSignTheyHaveOpenKeepsItsWaxOffUntilTheySubmit() {
        this.world.signs.get(POSITION).waxed = true;
        this.sessions.open(this.player, FRONT, true);

        this.sessions.startFromGame(this.player, BACK);
        boolean waxedWhileOpen = this.world.isWaxed(POSITION);
        this.sessions.finish(this.player, BACK, false,
                this.sessions.submitted(this.player, BACK, List.of("x", "", "", "")).orElseThrow());

        Assertions.assertFalse(waxedWhileOpen);
        Assertions.assertTrue(this.world.isWaxed(POSITION));
    }

    @Test
    void linesThePlayerDidNotTouchKeepTheirOriginalComponent() {
        this.sessions.open(this.player, FRONT, false);

        List<Component> converted = submit("&cShop", "&aNew", "", "");

        Assertions.assertEquals(List.of(RICH, NEW, Component.empty(), Component.empty()), converted);
        Assertions.assertEquals(new EditorSession.Submitted(FRONT, ORIGINAL, converted), this.slots.current(this.player));
    }

    @Test
    void aSignThatChangedWhileTheEditorWasOpenIsComparedAsItIsAtSubmission() {
        this.sessions.open(this.player, FRONT, false);
        List<Component> changedMeanwhile = FakeSignAccess.lines("other", "b");
        this.world.signs.get(POSITION).lines.put(SignFace.FRONT, changedMeanwhile);

        List<Component> converted = submit("&cShop", "&aNew", "", "");
        EditResult result = this.sessions.finish(this.player, FRONT, false, converted).orElseThrow();

        // The first line was left as shown, so it keeps what the sign has now, not what it had at opening.
        Assertions.assertEquals(List.of(Component.text("other"), NEW, Component.empty(), Component.empty()), converted);
        Assertions.assertEquals(new EditResult.Changed(changedMeanwhile, converted, converted), result);
        Assertions.assertEquals(new HistoryEntry(FRONT, FakeSignAccess.patch(1, NEW), changedMeanwhile),
                this.history.nextUndo(this.player).orElseThrow());
    }

    @Test
    void aSubmissionWithoutASessionIsNotTheirs() {
        Assertions.assertTrue(this.sessions.submitted(this.player, FRONT, List.of("a", "", "", "")).isEmpty());
        Assertions.assertTrue(this.sessions.finish(this.player, FRONT, false, ORIGINAL).isEmpty());
    }

    @Test
    void aSubmissionForAnotherSignOrSideIsNotTheirs() {
        this.sessions.open(this.player, FRONT, false);

        Assertions.assertTrue(this.sessions.submitted(this.player, OTHER_FRONT, List.of("a", "", "", "")).isEmpty());
        Assertions.assertTrue(this.sessions.submitted(this.player, BACK, List.of("a", "", "", "")).isEmpty());
        Assertions.assertTrue(this.sessions.finish(this.player, OTHER_FRONT, false, ORIGINAL).isEmpty());
        Assertions.assertInstanceOf(EditorSession.Open.class, this.slots.current(this.player));
    }

    @Test
    void aSubmissionIsFinishedOnlyOnceItWasTakenUp() {
        this.sessions.open(this.player, FRONT, false);

        Assertions.assertTrue(this.sessions.finish(this.player, FRONT, false, ORIGINAL).isEmpty());
        Assertions.assertInstanceOf(EditorSession.Open.class, this.slots.current(this.player));
    }

    @Test
    void aSubmissionIsTakenUpOnlyOnce() {
        this.sessions.open(this.player, FRONT, false);
        submit("x", "b", "", "");

        Assertions.assertTrue(this.sessions.submitted(this.player, FRONT, List.of("y", "b", "", "")).isEmpty());
    }

    @Test
    void aSubmittedChangeIsReportedAndRecordedInHistory() {
        this.sessions.open(this.player, FRONT, false);
        List<Component> converted = submit("&cShop", "&aNew", "", "");

        EditResult result = this.sessions.finish(this.player, FRONT, false, converted).orElseThrow();

        Assertions.assertEquals(new EditResult.Changed(ORIGINAL, converted, converted), result);
        Assertions.assertEquals(new HistoryEntry(FRONT, FakeSignAccess.patch(1, NEW), ORIGINAL),
                this.history.nextUndo(this.player).orElseThrow());
        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void aSubmissionThatChangesNothingIsUnchangedAndNotRecorded() {
        this.sessions.open(this.player, FRONT, false);
        List<Component> converted = submit("&cShop", "b", "", "");

        EditResult result = this.sessions.finish(this.player, FRONT, false, converted).orElseThrow();

        Assertions.assertEquals(new EditResult.Unchanged(ORIGINAL), result);
        Assertions.assertEquals(0, this.history.undoCount(this.player));
    }

    @Test
    void aCancelledSubmissionIsForbiddenAndTheRealSignIsSentAgain() {
        this.sessions.open(this.player, FRONT, false);
        List<Component> converted = submit("x", "", "", "");

        EditResult result = this.sessions.finish(this.player, FRONT, true, converted).orElseThrow();

        Assertions.assertInstanceOf(EditResult.Forbidden.class, result);
        Assertions.assertEquals("real", this.world.calls.getLast());
        Assertions.assertEquals(0, this.history.undoCount(this.player));
        Assertions.assertNull(this.slots.current(this.player));
    }

    @Test
    void linesAlteredByAnotherPluginAreReportedAsModified() {
        this.sessions.open(this.player, FRONT, false);
        submit("x", "b", "", "");
        List<Component> censored = FakeSignAccess.lines("***", "b");

        EditResult result = this.sessions.finish(this.player, FRONT, false, censored).orElseThrow();

        Assertions.assertTrue(Assertions.assertInstanceOf(EditResult.Changed.class, result).modifiedByAnotherPlugin());
    }

    @Test
    void aSubmissionPutBackByAnotherPluginIsForbidden() {
        this.sessions.open(this.player, FRONT, false);
        submit("x", "b", "", "");

        EditResult result = this.sessions.finish(this.player, FRONT, false, ORIGINAL).orElseThrow();

        Assertions.assertInstanceOf(EditResult.Forbidden.class, result);
    }

    @Test
    void theWaxIsBackWhenTheSubmissionIsFinishedWhetherItWasAllowedOrCancelled() {
        this.world.signs.get(POSITION).waxed = true;
        for (boolean cancelled : List.of(false, true)) {
            this.sessions.open(this.player, FRONT, true);
            List<Component> converted = submit("x" + cancelled, "", "", "");
            // The game checks the wax before it raises the event.
            Assertions.assertFalse(this.world.isWaxed(POSITION));

            this.sessions.finish(this.player, FRONT, cancelled, converted);

            Assertions.assertTrue(this.world.isWaxed(POSITION));
        }
    }

    @Test
    void aSessionTheGameStillTakesASubmissionFromIsLeftOpen() {
        this.sessions.open(this.player, FRONT, false);

        Assertions.assertEquals(List.of(), this.sessions.endOrphaned());
        Assertions.assertInstanceOf(EditorSession.Open.class, this.slots.current(this.player));
    }

    @Test
    void aSessionTheGameNoLongerTakesASubmissionFromIsEnded() {
        this.world.signs.get(POSITION).waxed = true;
        this.sessions.open(this.player, FRONT, true);
        this.world.editors.put(POSITION, UUID.randomUUID());

        Assertions.assertEquals(List.of(this.player), this.sessions.endOrphaned());

        Assertions.assertNull(this.slots.current(this.player));
        Assertions.assertTrue(this.world.isWaxed(POSITION));
        Assertions.assertEquals("real", this.world.calls.getLast());
    }

    @Test
    void aSessionWhoseSignIsGoneIsEnded() {
        this.sessions.open(this.player, FRONT, false);
        this.world.signs.remove(POSITION);

        Assertions.assertEquals(List.of(this.player), this.sessions.endOrphaned());
        Assertions.assertNull(this.slots.current(this.player));
    }
}
