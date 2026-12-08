package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.text.LineLeaves;
import java.util.List;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Whether sign lines are the same. One line can be held as more than one tree of components, and the game,
 * this plugin and other plugins do not all build the same one. So lines are compared by their leaves
 * ({@link LineLeaves}) and by the click on their root, the one thing about a tree's shape the game acts on.
 * Where it cannot tell, the comparison says "different":
 * a hover's value or a translation's arguments are compared as they are held.
 */
public final class SignLines {

    private SignLines() {
    }

    public static boolean same(@NotNull Component first, @NotNull Component second) {
        // Equal trees are the usual case, and need not be taken apart.
        if (first.equals(second)) {
            return true;
        }
        // The game runs a line's click only from the root of its tree, so where the click sits does matter.
        return Objects.equals(first.clickEvent(), second.clickEvent())
                && LineLeaves.of(first).equals(LineLeaves.of(second));
    }

    /** Whether two sides have the same number of lines, each the same as its counterpart. */
    public static boolean same(@NotNull List<Component> first, @NotNull List<Component> second) {
        if (first.size() != second.size()) {
            return false;
        }
        for (int index = 0; index < first.size(); index++) {
            if (!same(first.get(index), second.get(index))) {
                return false;
            }
        }
        return true;
    }
}
