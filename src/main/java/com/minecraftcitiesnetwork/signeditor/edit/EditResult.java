package com.minecraftcitiesnetwork.signeditor.edit;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/** What a text edit came to: it was saved, or it was rejected. */
public sealed interface EditResult {

    /** The edit went through: the sign now holds {@link #after()}. */
    sealed interface Saved extends EditResult {

        /** The side's lines before the edit. */
        @NotNull List<Component> before();

        /** The side's lines now. */
        @NotNull List<Component> after();
    }

    /** The edit did not go through: the sign holds what it held before. */
    sealed interface Rejected extends EditResult {
    }

    /** The edit was turned down before any other plugin was asked. */
    sealed interface Refused extends Rejected {
    }

    /**
     * The text changed.
     *
     * @param before the side's lines before the edit
     * @param staged what the plugin proposed
     * @param after what was saved, which differs from staged when another plugin changed the result
     */
    record Changed(@NotNull List<Component> before, @NotNull List<Component> staged,
                   @NotNull List<Component> after) implements Saved {

        public Changed {
            before = List.copyOf(before);
            staged = List.copyOf(staged);
            after = List.copyOf(after);
        }

        public boolean modifiedByAnotherPlugin() {
            return !SignLines.same(this.staged, this.after);
        }
    }

    /**
     * The edit asked for the text the sign already had.
     *
     * @param lines the side's lines
     */
    record Unchanged(@NotNull List<Component> lines) implements Saved {

        public Unchanged {
            lines = List.copyOf(lines);
        }

        @Override
        public @NotNull List<Component> before() {
            return this.lines;
        }

        @Override
        public @NotNull List<Component> after() {
            return this.lines;
        }
    }

    /** Another plugin cancelled the sign change event, or put the old text back without cancelling. */
    record Forbidden() implements Rejected {
    }

    /** The block is not a sign, or stopped being one during the edit. */
    record SignGone() implements Refused {
    }

    /** The sign is waxed and the player may not bypass wax. */
    record WaxedForbidden() implements Refused {
    }

    /**
     * What an edit that was written came to.
     *
     * @param before the side's lines before the edit
     * @param staged what the plugin proposed
     * @param after the side's lines once every plugin had its say
     */
    static @NotNull EditResult of(@NotNull List<Component> before, @NotNull List<Component> staged,
                                  @NotNull List<Component> after) {
        if (!SignLines.same(before, after)) {
            return new Changed(before, staged, after);
        }
        return SignLines.same(staged, after) ? new Unchanged(after) : new Forbidden();
    }
}
