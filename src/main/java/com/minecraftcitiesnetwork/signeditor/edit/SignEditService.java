package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.history.HistoryEntry;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The edit pipeline: every text change made by command goes through it, so other plugins can veto or rewrite
 * the change through the sign change event. Main thread only.
 */
public final class SignEditService {

    private final SignAccess access;
    private final SignHistory history;
    private final WaxSuspensions suspensions;

    public SignEditService(@NotNull SignAccess access, @NotNull SignHistory history,
                           @NotNull WaxSuspensions suspensions) {
        this.access = access;
        this.history = history;
        this.suspensions = suspensions;
    }

    /**
     * The one rule for who may change a sign's text.
     *
     * @return why this player may not edit that side, or empty when they may
     */
    public @NotNull Optional<EditResult.Refused> refusal(@NotNull SignSide side, boolean mayBypassWax) {
        return refusal(this.access.readLines(side), side.position(), mayBypassWax);
    }

    /** Runs an edit and remembers it, so the player can undo it. */
    public @NotNull EditResult apply(@NotNull EditRequest request) {
        EditResult result = write(request);
        remember(request.player(), request.side(), result, request.staged());
        return result;
    }

    /**
     * Names the outcome of an edit the game wrote itself, a sign editor submission, and remembers it.
     *
     * @param staged the side as the player submitted it
     */
    public @NotNull EditResult conclude(@NotNull UUID player, @NotNull SignSide side, @NotNull List<Component> before,
                                        @NotNull List<Component> staged, @NotNull List<Component> after) {
        EditResult result = EditResult.of(before, staged, after);
        if (result instanceof EditResult.Changed) {
            remember(player, side, result, LinePatch.difference(before, staged));
        }
        return result;
    }

    /** Puts back the lines the player's latest edit staged. Acts on the sign that edit recorded. */
    public @NotNull HistoryResult undo(@NotNull UUID player, boolean mayBypassWax) {
        Optional<HistoryEntry> next = this.history.nextUndo(player);
        if (next.isEmpty()) {
            return new HistoryResult.NothingToUndo();
        }
        HistoryEntry entry = next.get();
        EditResult result = write(new EditRequest(player, entry.side(), entry.staged().takenFrom(entry.before()),
                mayBypassWax));
        // A rejected or failed undo leaves the position where it was.
        if (result instanceof EditResult.Saved) {
            this.history.undone(player);
        }
        return new HistoryResult.Applied(result);
    }

    /** Writes the staged lines of the player's latest undone edit again. */
    public @NotNull HistoryResult redo(@NotNull UUID player, boolean mayBypassWax) {
        Optional<HistoryEntry> next = this.history.nextRedo(player);
        if (next.isEmpty()) {
            return new HistoryResult.NothingToRedo();
        }
        HistoryEntry entry = next.get();
        EditResult result = write(new EditRequest(player, entry.side(), entry.staged(), mayBypassWax));
        // The entry remembers what the redo replaced, so undoing it again restores exactly that.
        if (result instanceof EditResult.Saved saved) {
            this.history.redone(player, saved.before());
        }
        return new HistoryResult.Applied(result);
    }

    /** Applies or removes wax, with the game's own feedback. Never recorded in history. */
    public @NotNull WaxResult setWax(@NotNull SignPosition position, boolean waxed) {
        if (this.access.readLines(new SignSide(position, SignFace.FRONT)) == null) {
            return new WaxResult.SignGone();
        }
        if (isWaxed(position) == waxed) {
            return new WaxResult.Unchanged();
        }
        if (!waxed) {
            // A sign open in an editor counts as waxed: removing its wax also means not putting it back.
            this.suspensions.forget(position);
        }
        if (!this.access.setWaxed(position, waxed)) {
            return new WaxResult.SignGone();
        }
        this.access.playWaxFeedback(position, waxed);
        return waxed ? new WaxResult.Applied() : new WaxResult.Removed();
    }

    /** Runs an edit through the sign change event and writes what the event ended with. Remembers nothing. */
    private @NotNull EditResult write(@NotNull EditRequest request) {
        SignSide side = request.side();
        List<Component> before = this.access.readLines(side);
        Optional<EditResult.Refused> refusal = refusal(before, side.position(), request.mayBypassWax());
        if (before == null || refusal.isPresent()) {
            return refusal.orElseThrow();
        }
        List<Component> staged = request.staged().applyTo(before);
        Optional<List<Component>> allowed = this.access.callSignChange(request.player(), side, staged);
        if (allowed.isEmpty()) {
            return new EditResult.Forbidden();
        }
        // Wax does not stop the write, so a waxed sign stays waxed throughout.
        if (!this.access.writeLines(side, allowed.get())) {
            return new EditResult.SignGone();
        }
        List<Component> after = this.access.readLines(side);
        return after == null ? new EditResult.SignGone() : EditResult.of(before, staged, after);
    }

    private @NotNull Optional<EditResult.Refused> refusal(@Nullable List<Component> lines,
                                                          @NotNull SignPosition position, boolean mayBypassWax) {
        if (lines == null) {
            return Optional.of(new EditResult.SignGone());
        }
        return isWaxed(position) && !mayBypassWax ? Optional.of(new EditResult.WaxedForbidden()) : Optional.empty();
    }

    // A sign whose wax is off for an editor session is a waxed sign.
    private boolean isWaxed(@NotNull SignPosition position) {
        return this.access.isWaxed(position) || this.suspensions.isSuspended(position);
    }

    // Only an edit that changed the sign is remembered.
    private void remember(@NotNull UUID player, @NotNull SignSide side, @NotNull EditResult result,
                          @NotNull LinePatch staged) {
        if (result instanceof EditResult.Changed changed) {
            this.history.push(player, new HistoryEntry(side, staged, changed.before()));
        }
    }
}
