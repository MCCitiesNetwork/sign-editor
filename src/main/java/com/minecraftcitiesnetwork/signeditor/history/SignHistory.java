package com.minecraftcitiesnetwork.signeditor.history;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** Per-player undo and redo, shared across all signs and without a size limit. Main thread only. */
public final class SignHistory {

    /** A player's entries, and how many of them are currently applied. */
    private static final class Timeline {
        private final List<HistoryEntry> entries = new ArrayList<>();
        private int applied;
    }

    private final Map<UUID, Timeline> timelines = new HashMap<>();

    public void push(@NotNull UUID player, @NotNull HistoryEntry entry) {
        Timeline timeline = this.timelines.computeIfAbsent(player, id -> new Timeline());
        // A new edit discards everything that could have been redone.
        timeline.entries.subList(timeline.applied, timeline.entries.size()).clear();
        timeline.entries.add(entry);
        timeline.applied++;
    }

    public @NotNull Optional<HistoryEntry> nextUndo(@NotNull UUID player) {
        Timeline timeline = this.timelines.get(player);
        return timeline == null || timeline.applied == 0 ? Optional.empty()
                : Optional.of(timeline.entries.get(timeline.applied - 1));
    }

    public @NotNull Optional<HistoryEntry> nextRedo(@NotNull UUID player) {
        Timeline timeline = this.timelines.get(player);
        return timeline == null || timeline.applied == timeline.entries.size() ? Optional.empty()
                : Optional.of(timeline.entries.get(timeline.applied));
    }

    /** Moves the position back by one after an undo. */
    public void undone(@NotNull UUID player) {
        if (nextUndo(player).isPresent()) {
            this.timelines.get(player).applied--;
        }
    }

    /**
     * Moves the position forward by one after a redo.
     *
     * @param newBefore the sign's lines just before the redo, so undoing it again restores them
     */
    public void redone(@NotNull UUID player, @NotNull List<Component> newBefore) {
        Optional<HistoryEntry> entry = nextRedo(player);
        if (entry.isPresent()) {
            Timeline timeline = this.timelines.get(player);
            timeline.entries.set(timeline.applied, entry.get().withBefore(newBefore));
            timeline.applied++;
        }
    }

    public int undoCount(@NotNull UUID player) {
        Timeline timeline = this.timelines.get(player);
        return timeline == null ? 0 : timeline.applied;
    }

    public int redoCount(@NotNull UUID player) {
        Timeline timeline = this.timelines.get(player);
        return timeline == null ? 0 : timeline.entries.size() - timeline.applied;
    }

    public void forget(@NotNull UUID player) {
        this.timelines.remove(player);
    }
}
