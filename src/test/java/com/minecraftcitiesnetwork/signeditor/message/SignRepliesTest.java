package com.minecraftcitiesnetwork.signeditor.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.TestFiles;
import com.minecraftcitiesnetwork.signeditor.clipboard.CopyResult;
import com.minecraftcitiesnetwork.signeditor.clipboard.CutResult;
import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.HistoryResult;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.edit.SignFace;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.edit.WaxResult;
import com.minecraftcitiesnetwork.signeditor.editor.OpenResult;
import com.minecraftcitiesnetwork.signeditor.help.HelpPages;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionError;
import com.minecraftcitiesnetwork.signeditor.waiting.EditorSession;
import com.minecraftcitiesnetwork.signeditor.waiting.PendingAction;
import com.minecraftcitiesnetwork.signeditor.waiting.Waiting;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SignRepliesTest {

    private final MessageContainer messages = TestFiles.shippedMessages();
    private final SignReplies replies = new SignReplies(this.messages);

    private Component key(String key) {
        return this.messages.messageFor(key);
    }

    private Component line(String key, int number, Component text) {
        return this.messages.messageFor(key, MessageContainer.value("number", String.valueOf(number)),
                MessageContainer.markup("text", text));
    }

    private Component unset(int number) {
        return this.messages.messageFor(MessageKeys.EDIT_LINE_UNSET, MessageContainer.value("number", String.valueOf(number)));
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void aChangeIsReportedBeforeAndAfterWithItsChangedLinesMarked() {
        EditResult.Changed changed = new EditResult.Changed(FakeSignAccess.lines("a", "b"),
                FakeSignAccess.lines("a", "X"), FakeSignAccess.lines("a", "X"));

        Assertions.assertEquals(List.of(
                key(MessageKeys.EDIT_BEFORE_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")),
                line(MessageKeys.EDIT_LINE_CHANGED_BEFORE, 2, Component.text("b")),
                line(MessageKeys.EDIT_LINE, 3, Component.empty()),
                line(MessageKeys.EDIT_LINE, 4, Component.empty()),
                key(MessageKeys.EDIT_AFTER_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")),
                line(MessageKeys.EDIT_LINE_CHANGED_AFTER, 2, Component.text("X")),
                line(MessageKeys.EDIT_LINE, 3, Component.empty()),
                line(MessageKeys.EDIT_LINE, 4, Component.empty())), this.replies.edit(changed));
    }

    @Test
    void aResultAlteredByAnotherPluginUsesTheModifiedHeader() {
        EditResult.Changed changed = new EditResult.Changed(FakeSignAccess.lines("a"),
                FakeSignAccess.lines("X"), FakeSignAccess.lines("***"));

        Assertions.assertEquals(key(MessageKeys.EDIT_AFTER_HEADER_MODIFIED), this.replies.edit(changed).get(5));
    }

    @Test
    void everyOtherEditOutcomeHasOneMessage() {
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_UNCHANGED)),
                this.replies.edit(new EditResult.Unchanged(FakeSignAccess.lines("a"))));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_FORBIDDEN)), this.replies.edit(new EditResult.Forbidden()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)), this.replies.edit(new EditResult.SignGone()));
        Assertions.assertEquals(List.of(key(MessageKeys.WAX_FORBIDDEN_WAXED)),
                this.replies.edit(new EditResult.WaxedForbidden()));
    }

    @Test
    void historyOutcomesHaveTheirMessages() {
        Assertions.assertEquals(List.of(key(MessageKeys.HISTORY_NOTHING_TO_UNDO)),
                this.replies.history(new HistoryResult.NothingToUndo()));
        Assertions.assertEquals(List.of(key(MessageKeys.HISTORY_NOTHING_TO_REDO)),
                this.replies.history(new HistoryResult.NothingToRedo()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)),
                this.replies.history(new HistoryResult.Applied(new EditResult.SignGone())));
    }

    @Test
    void waxOutcomesHaveTheirMessages() {
        Assertions.assertEquals(List.of(key(MessageKeys.WAX_APPLIED)), this.replies.wax(new WaxResult.Applied()));
        Assertions.assertEquals(List.of(key(MessageKeys.WAX_REMOVED)), this.replies.wax(new WaxResult.Removed()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_UNCHANGED)), this.replies.wax(new WaxResult.Unchanged()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)), this.replies.wax(new WaxResult.SignGone()));
    }

    @Test
    void aCopyListsFourLinesAndMarksTheOnesNotCopied() {
        CopyResult copied = new CopyResult.Copied(FakeSignAccess.patch(0, Component.text("a"), 2, Component.empty()));

        Assertions.assertEquals(List.of(key(MessageKeys.CLIPBOARD_COPIED_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")), unset(2),
                line(MessageKeys.EDIT_LINE, 3, Component.empty()), unset(4)), this.replies.copied(copied));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)), this.replies.copied(new CopyResult.SignGone()));
    }

    @Test
    void aCutListsTheClipboardAndAnyLinesThatWereNotBlanked() {
        CutResult clean = new CutResult.Cut(FakeSignAccess.patch(0, Component.text("a")), FakeSignAccess.patch());
        CutResult partial = new CutResult.Cut(FakeSignAccess.patch(0, Component.text("a")), FakeSignAccess.patch(0, Component.text("kept")));

        Assertions.assertEquals(List.of(key(MessageKeys.CLIPBOARD_CUT_HEADER),
                line(MessageKeys.EDIT_LINE, 1, Component.text("a")), unset(2), unset(3), unset(4)), this.replies.cut(clean));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_AFTER_HEADER_MODIFIED),
                line(MessageKeys.EDIT_LINE, 1, Component.text("kept"))), this.replies.cut(partial).subList(5, 7));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_FORBIDDEN)),
                this.replies.cut(new CutResult.Rejected(new EditResult.Forbidden())));
    }

    @Test
    void openingTheEditorRepliesOnlyWhenItDidNotOpen() {
        Assertions.assertTrue(this.replies.open(new OpenResult.Opened()).isEmpty());
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_SIGN_GONE)), this.replies.open(new OpenResult.Refused(new EditResult.SignGone())));
        Assertions.assertEquals(List.of(key(MessageKeys.WAX_FORBIDDEN_WAXED)),
                this.replies.open(new OpenResult.Refused(new EditResult.WaxedForbidden())));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_EDITOR_IN_USE)), this.replies.open(new OpenResult.InUse()));
        Assertions.assertEquals(List.of(key(MessageKeys.EDIT_EDITOR_FAILED)), this.replies.open(new OpenResult.Failed()));
    }

    @Test
    void statusNamesEachKindOfWaitingAction() {
        LineSelection all = LineSelection.ALL;
        Assertions.assertEquals(waitingLine(MessageKeys.ACTION_COPY), waitingLine(new PendingAction.Copy(all)));
        Assertions.assertEquals(waitingLine(MessageKeys.ACTION_CUT), waitingLine(new PendingAction.Cut(all, false)));
        Assertions.assertEquals(waitingLine(MessageKeys.ACTION_PASTE),
                waitingLine(new PendingAction.Paste(LinePatch.EMPTY, false)));
        Assertions.assertEquals(waitingLine(MessageKeys.ACTION_CHANGE_TEXT),
                waitingLine(new PendingAction.ChangeText(LinePatch.EMPTY, false)));
        Assertions.assertEquals(waitingLine(MessageKeys.ACTION_OPEN_EDITOR),
                waitingLine(new PendingAction.OpenEditor(false)));
        Assertions.assertEquals(waitingLine(MessageKeys.ACTION_WAX), waitingLine(new PendingAction.Wax()));
        Assertions.assertEquals(waitingLine(MessageKeys.ACTION_UNWAX), waitingLine(new PendingAction.Unwax()));
    }

    private Component waitingLine(String nameKey) {
        return this.messages.messageFor(MessageKeys.STATUS_PENDING, MessageContainer.markup("action", key(nameKey)));
    }

    private Component waitingLine(Waiting waiting) {
        return this.replies.status(0, 0, waiting, LinePatch.EMPTY).get(1);
    }

    @Test
    void statusWithNothingWaitingAndAnEmptyClipboardIsThreeLines() {
        Assertions.assertEquals(List.of(
                this.messages.messageFor(MessageKeys.STATUS_HISTORY, MessageContainer.value("undos", "2"),
                        MessageContainer.value("redos", "1")),
                key(MessageKeys.STATUS_PENDING_NONE),
                key(MessageKeys.STATUS_CLIPBOARD_EMPTY)), this.replies.status(2, 1, null, LinePatch.EMPTY));
    }

    @Test
    void statusWithAWaitingActionAndAClipboardListsBoth() {
        Component name = key(MessageKeys.ACTION_WAX);

        List<Component> status = this.replies.status(0, 0, new PendingAction.Wax(),
                FakeSignAccess.patch(3, Component.text("d")));

        Assertions.assertEquals(List.of(
                this.messages.messageFor(MessageKeys.STATUS_HISTORY, MessageContainer.value("undos", "0"),
                        MessageContainer.value("redos", "0")),
                this.messages.messageFor(MessageKeys.STATUS_PENDING, MessageContainer.markup("action", name)),
                key(MessageKeys.STATUS_PENDING_HINT),
                key(MessageKeys.STATUS_CLIPBOARD_HEADER),
                unset(1), unset(2), unset(3), line(MessageKeys.EDIT_LINE, 4, Component.text("d"))), status);
    }

    @Test
    void statusWithAnOpenSignEditorDoesNotSayToRightClick() {
        EditorSession session = new EditorSession.Open(
                new SignSide(new SignPosition(UUID.randomUUID(), 0, 64, 0), SignFace.FRONT), List.of("", "", "", ""));

        List<Component> status = this.replies.status(0, 0, session, LinePatch.EMPTY);

        Assertions.assertEquals(3, status.size());
        Assertions.assertFalse(status.contains(key(MessageKeys.STATUS_PENDING_HINT)));
    }

    @Test
    void selectionErrorsCarryTheirValues() {
        Assertions.assertTrue(plain(this.replies.selectionError(new LineSelectionError.NotANumber("a"))).contains("'a'"));
        Assertions.assertTrue(plain(this.replies.selectionError(new LineSelectionError.OutOfRange("7"))).contains("from 1 to 4, but you typed 7"));
        Assertions.assertTrue(plain(this.replies.selectionError(new LineSelectionError.ReversedRange(3, 1))).contains("3-1"));
        Assertions.assertTrue(plain(this.replies.selectionError(new LineSelectionError.MalformedRange("1-2-3"))).contains("'1-2-3'"));
    }

    @Test
    void helpShowsANumberedHeaderOnlyWhenThereIsMoreThanOnePage() {
        List<HelpPages.HelpEntry> one = List.of(HelpPages.ENTRIES.getFirst());

        Assertions.assertEquals(List.of(key(MessageKeys.HELP_HEADER_SINGLE), key(MessageKeys.HELP_USAGE_HELP)),
                this.replies.help(new HelpPages.Page(one, 1, 1)));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HELP_HEADER, MessageContainer.value("page", "2"),
                MessageContainer.value("pages", "3")), this.replies.help(new HelpPages.Page(one, 2, 3)).getFirst());
    }

    @Test
    void theVersionIsInsertedAsText() {
        Assertions.assertTrue(plain(this.replies.version("1.2.3")).contains("1.2.3"));
    }

    @Test
    void typedTextIsNeverParsedAsMarkupAndSignLinesKeepTheirFormatting() {
        Component red = Component.text("hi", NamedTextColor.RED);
        List<Component> report = this.replies.copied(new CopyResult.Copied(FakeSignAccess.patch(0, red, 1, Component.text("<red>raw"))));

        Assertions.assertEquals(line(MessageKeys.EDIT_LINE, 1, red), report.get(1));
        Assertions.assertTrue(plain(report.get(2)).contains("<red>raw"));
        Assertions.assertTrue(plain(this.replies.selectionError(new LineSelectionError.NotANumber("<b>"))).contains("<b>"));
    }
}
