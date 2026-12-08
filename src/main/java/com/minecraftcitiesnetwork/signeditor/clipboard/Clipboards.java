package com.minecraftcitiesnetwork.signeditor.clipboard;

import com.minecraftcitiesnetwork.signeditor.edit.EditRequest;
import com.minecraftcitiesnetwork.signeditor.edit.EditResult;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.edit.SignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignEditService;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;

/**
 * Per-player clipboards, and the two commands that fill them. A clipboard belongs to a player only: it is not
 * tied to a sign, a side or a world. Main thread only.
 */
public final class Clipboards {

    private final SignAccess access;
    private final SignEditService service;
    private final Map<UUID, LinePatch> contents = new HashMap<>();

    public Clipboards(@NotNull SignAccess access, @NotNull SignEditService service) {
        this.access = access;
        this.service = service;
    }

    /** Stores the selected lines. Only reads the sign, so it works on waxed signs and calls no event. */
    public @NotNull CopyResult copy(@NotNull UUID player, @NotNull SignSide side, @NotNull LineSelection selection) {
        List<Component> lines = this.access.readLines(side);
        if (lines == null) {
            return new CopyResult.SignGone();
        }
        LinePatch selected = LinePatch.selected(selection, lines);
        this.contents.put(player, selected);
        return new CopyResult.Copied(selected);
    }

    /** Stores the selected lines and blanks them through the edit pipeline. */
    public @NotNull CutResult cut(@NotNull UUID player, @NotNull SignSide side, @NotNull LineSelection selection,
                                  boolean mayBypassWax) {
        EditResult result = this.service.apply(new EditRequest(player, side,
                LinePatch.of(selection, Component.empty()), mayBypassWax));
        return switch (result) {
            // The clipboard is replaced only when the edit went through.
            case EditResult.Rejected rejected -> new CutResult.Rejected(rejected);
            case EditResult.Saved saved -> cut(player, selection, saved);
        };
    }

    private @NotNull CutResult cut(@NotNull UUID player, @NotNull LineSelection selection,
                                   @NotNull EditResult.Saved saved) {
        SortedMap<Integer, Component> notEmptied = new TreeMap<>();
        for (int index : selection.indices()) {
            Component line = saved.after().get(index);
            if (!PlainTextComponentSerializer.plainText().serialize(line).isEmpty()) {
                notEmptied.put(index, line);
            }
        }
        LinePatch selected = LinePatch.selected(selection, saved.before());
        this.contents.put(player, selected);
        return new CutResult.Cut(selected, new LinePatch(notEmptied));
    }

    /** The player's clipboard; empty when nothing was copied. */
    public @NotNull LinePatch contents(@NotNull UUID player) {
        return this.contents.getOrDefault(player, LinePatch.EMPTY);
    }

    public void forget(@NotNull UUID player) {
        this.contents.remove(player);
    }
}
