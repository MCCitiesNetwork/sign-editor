package com.minecraftcitiesnetwork.signeditor.editor;

import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.SignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignEditService;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.edit.WaxSuspensions;
import com.minecraftcitiesnetwork.signeditor.text.SignTextFormat;
import com.minecraftcitiesnetwork.signeditor.waiting.EditorSession;
import com.minecraftcitiesnetwork.signeditor.waiting.WaitingSlots;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Sign editor sessions: showing the player the typed form of the text, converting what they submit, and
 * reporting what came of it. Main thread only.
 */
public final class EditorSessions {

    private final SignAccess access;
    private final WaitingSlots slots;
    private final SignEditService service;
    private final WaxSuspensions suspensions;

    public EditorSessions(@NotNull SignAccess access, @NotNull WaitingSlots slots, @NotNull SignEditService service,
                          @NotNull WaxSuspensions suspensions) {
        this.access = access;
        this.slots = slots;
        this.service = service;
        this.suspensions = suspensions;
    }

    /** Starts a session and opens the editor, for {@code /sign ui}. */
    public @NotNull OpenResult open(@NotNull UUID player, @NotNull SignSide side, boolean mayBypassWax) {
        Optional<EditResult.Refused> refusal = this.service.refusal(side, mayBypassWax);
        if (refusal.isPresent()) {
            return new OpenResult.Refused(refusal.get());
        }
        UUID editor = this.access.editorOf(side.position());
        if (editor != null && !editor.equals(player)) {
            return new OpenResult.InUse();
        }
        begin(player, side);
        // The game refuses what a player submits to a waxed sign, so the wax is off while the session lasts.
        this.slots.takeWaxOff(player);
        if (this.access.openEditor(player, side)) {
            return new OpenResult.Opened();
        }
        this.slots.clear(player);
        return new OpenResult.Failed();
    }

    /** The game is opening the editor itself: start a session and send the typed form, but open nothing. */
    public void startFromGame(@NotNull UUID player, @NotNull SignSide side) {
        begin(player, side);
    }

    /**
     * Whether the game must not open its editor on that sign for this player: the sign is waxed, and only has
     * its wax off for someone else's session.
     */
    public boolean keepsClosed(@NotNull UUID player, @NotNull SignPosition position) {
        return this.suspensions.isSuspendedForOthers(position, player);
    }

    /**
     * The player has submitted the editor: turns the text into sign lines. A line the player left as it was
     * shown keeps the component the sign has now, so untouched lines lose nothing.
     *
     * @return the lines to write into the event, or empty when this is not the submission of an open session
     */
    public @NotNull Optional<List<Component>> submitted(@NotNull UUID player, @NotNull SignSide side,
                                                        @NotNull List<String> texts) {
        if (!(this.slots.current(player) instanceof EditorSession.Open session) || !session.side().equals(side)) {
            return Optional.empty();
        }
        List<Component> before = this.access.readLines(side);
        if (before == null) {
            throw new IllegalStateException("The sign of an editor submission is gone.");
        }
        List<Component> staged = new ArrayList<>();
        for (int index = 0; index < before.size(); index++) {
            String text = texts.get(index);
            staged.add(text.equals(session.shown().get(index)) ? before.get(index) : SignTextFormat.toComponent(text));
        }
        EditorSession.Submitted submitted = new EditorSession.Submitted(side, before, staged);
        this.slots.advance(player, submitted);
        return Optional.of(submitted.staged());
    }

    /**
     * Every other plugin has seen the submission: ends the session.
     *
     * @param finalLines the lines the event ended with, which the game writes to the sign once the event returns
     * @return what to report, or empty when this is not a submission {@link #submitted} took up
     */
    public @NotNull Optional<EditResult> finish(@NotNull UUID player, @NotNull SignSide side, boolean cancelled,
                                                @NotNull List<Component> finalLines) {
        if (!(this.slots.current(player) instanceof EditorSession.Submitted session)
                || !session.side().equals(side)) {
            return Optional.empty();
        }
        // The game checked the wax and whose submission this is before it raised the event, so the wax can go
        // back on now and the player's leave to submit can end.
        if (cancelled) {
            // Nothing is written, so the session ends as an abandoned one does.
            this.slots.clear(player);
            return Optional.of(new EditResult.Forbidden());
        }
        this.slots.complete(player);
        return Optional.of(this.service.conclude(player, side, session.before(), session.staged(), finalLines));
    }

    /**
     * Ends every session whose player the game would no longer take a submission from: the player is too far
     * from the sign, the sign is gone, or someone else has it open. No event tells the plugin of any of these.
     *
     * @return the players whose sessions were ended
     */
    public @NotNull List<UUID> endOrphaned() {
        Map<UUID, EditorSession> sessions = this.slots.sessions();
        if (sessions.isEmpty()) {
            return List.of();
        }
        List<UUID> ended = new ArrayList<>();
        sessions.forEach((player, session) -> {
            if (!player.equals(this.access.editorOf(session.side().position()))) {
                this.slots.clear(player);
                ended.add(player);
            }
        });
        return ended;
    }

    private void begin(@NotNull UUID player, @NotNull SignSide side) {
        List<Component> lines = this.access.readLines(side);
        if (lines == null) {
            return;
        }
        List<String> shown = lines.stream().map(SignTextFormat::toEditable).toList();
        this.slots.replace(player, new EditorSession.Open(side, shown));
        this.access.sendPreview(player, side, shown.stream().map(text -> (Component) Component.text(text)).toList());
    }
}
