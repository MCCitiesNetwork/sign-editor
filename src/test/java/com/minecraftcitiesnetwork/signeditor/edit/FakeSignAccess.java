package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** An in-memory world of signs. Records what the plugin asked the server to do. */
public final class FakeSignAccess implements SignAccess {

    public static final class FakeSign {
        public final Map<SignFace, List<Component>> lines = new EnumMap<>(SignFace.class);
        public boolean waxed;
    }

    public final Map<SignPosition, FakeSign> signs = new HashMap<>();
    /** Stands in for other plugins: staged lines in, final lines out, or empty to cancel. */
    public Function<List<Component>, Optional<List<Component>>> signChange = Optional::of;
    /** False stands in for a server that cannot open the editor, or a plugin that cancels the opening. */
    public boolean editorOpens = true;
    /** In order: "event", "write", "preview", "real", "open", "wax-on", "wax-off", "feedback-on", "feedback-off". */
    public final List<String> calls = new ArrayList<>();
    public final List<List<Component>> previews = new ArrayList<>();
    /** Who the game would take an editor submission from, by sign. A test removes an entry to stand in for the game forgetting the editor. */
    public final Map<SignPosition, UUID> editors = new HashMap<>();

    /** Four lines of plain text; missing lines are empty. */
    public static @NotNull List<Component> lines(@NotNull String... texts) {
        List<Component> lines = new ArrayList<>();
        for (int index = 0; index < LineSelection.COUNT; index++) {
            lines.add(index < texts.length && !texts[index].isEmpty() ? Component.text(texts[index]) : Component.empty());
        }
        return List.copyOf(lines);
    }

    /** A patch from pairs of a line index (0 to 3) and its component. */
    public static @NotNull LinePatch patch(@NotNull Object... pairs) {
        SortedMap<Integer, Component> lines = new TreeMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            lines.put((Integer) pairs[index], (Component) pairs[index + 1]);
        }
        return new LinePatch(lines);
    }

    /** Places a sign whose front lines are these plain texts; missing lines and the back are empty. */
    public @NotNull FakeSign place(@NotNull SignPosition position, @NotNull String... front) {
        FakeSign sign = new FakeSign();
        sign.lines.put(SignFace.FRONT, lines(front));
        sign.lines.put(SignFace.BACK, lines());
        this.signs.put(position, sign);
        return sign;
    }

    /** The front lines of the sign at that position. */
    public @NotNull List<Component> front(@NotNull SignPosition position) {
        return this.signs.get(position).lines.get(SignFace.FRONT);
    }

    @Override
    public @Nullable List<Component> readLines(@NotNull SignSide side) {
        FakeSign sign = this.signs.get(side.position());
        return sign == null ? null : sign.lines.get(side.face());
    }

    @Override
    public boolean writeLines(@NotNull SignSide side, @NotNull List<Component> lines) {
        FakeSign sign = this.signs.get(side.position());
        if (sign == null) {
            return false;
        }
        this.calls.add("write");
        sign.lines.put(side.face(), List.copyOf(lines));
        return true;
    }

    @Override
    public boolean isWaxed(@NotNull SignPosition position) {
        FakeSign sign = this.signs.get(position);
        return sign != null && sign.waxed;
    }

    @Override
    public boolean setWaxed(@NotNull SignPosition position, boolean waxed) {
        FakeSign sign = this.signs.get(position);
        if (sign == null) {
            return false;
        }
        this.calls.add(waxed ? "wax-on" : "wax-off");
        sign.waxed = waxed;
        return true;
    }

    @Override
    public @NotNull Optional<List<Component>> callSignChange(@NotNull UUID player, @NotNull SignSide side,
                                                             @NotNull List<Component> staged) {
        this.calls.add("event");
        return this.signChange.apply(staged);
    }

    @Override
    public void sendPreview(@NotNull UUID player, @NotNull SignSide side, @NotNull List<Component> lines) {
        this.calls.add("preview");
        this.previews.add(List.copyOf(lines));
    }

    @Override
    public void sendRealSign(@NotNull UUID player, @NotNull SignPosition position) {
        this.calls.add("real");
    }

    @Override
    public boolean openEditor(@NotNull UUID player, @NotNull SignSide side) {
        this.calls.add("open");
        if (this.editorOpens) {
            this.editors.put(side.position(), player);
        }
        return this.editorOpens;
    }

    @Override
    public @Nullable UUID editorOf(@NotNull SignPosition position) {
        return this.signs.containsKey(position) ? this.editors.get(position) : null;
    }

    @Override
    public void revokeEditor(@NotNull UUID player, @NotNull SignPosition position) {
        this.editors.remove(position, player);
    }

    @Override
    public void playWaxFeedback(@NotNull SignPosition position, boolean waxed) {
        this.calls.add(waxed ? "feedback-on" : "feedback-off");
    }
}
