package com.minecraftcitiesnetwork.signeditor.text;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import org.jetbrains.annotations.NotNull;

/**
 * A sign line taken apart into what a reader meets from left to right. A line is a tree of components, and
 * many trees give the same line: styles may sit on a parent or be repeated on each child, text may be whole or
 * split. All those trees have the same leaves.
 */
public final class LineLeaves {

    /**
     * One stretch of a line.
     *
     * @param atom the component by itself, with no children and no style: text, or anything else a line holds
     * @param style everything that applies to it, its own and inherited: colour, decorations that are on,
     *              click, hover and the rest
     */
    public record Leaf(@NotNull Component atom, @NotNull Style style) {
    }

    private LineLeaves() {
    }

    /** The line's leaves in order. Empty text is left out, and neighbouring text of one style is joined. */
    public static @NotNull List<Leaf> of(@NotNull Component line) {
        List<Leaf> leaves = new ArrayList<>();
        collect(line, Style.empty(), leaves);
        return List.copyOf(leaves);
    }

    private static void collect(@NotNull Component component, @NotNull Style inherited, @NotNull List<Leaf> leaves) {
        Style style = component.style().merge(inherited, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
        add(leaves, component.children(List.of()).style(Style.empty()), withoutOffDecorations(style));
        for (Component child : component.children()) {
            collect(child, style, leaves);
        }
    }

    private static void add(@NotNull List<Leaf> leaves, @NotNull Component atom, @NotNull Style style) {
        if (!(atom instanceof TextComponent text)) {
            leaves.add(new Leaf(atom, style));
        } else if (!text.content().isEmpty()) {
            if (!leaves.isEmpty() && leaves.getLast().atom() instanceof TextComponent before
                    && leaves.getLast().style().equals(style)) {
                leaves.removeLast();
                leaves.add(new Leaf(Component.text(before.content() + text.content()), style));
            } else {
                leaves.add(new Leaf(atom, style));
            }
        }
    }

    // A decoration that is switched off reads the same as one that was never set.
    private static @NotNull Style withoutOffDecorations(@NotNull Style style) {
        Style result = style;
        for (TextDecoration decoration : TextDecoration.values()) {
            if (style.decoration(decoration) == TextDecoration.State.FALSE) {
                result = result.decoration(decoration, TextDecoration.State.NOT_SET);
            }
        }
        return result;
    }
}
