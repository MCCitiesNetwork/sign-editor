package com.minecraftcitiesnetwork.signeditor.command;

import com.minecraftcitiesnetwork.signeditor.message.SignReplies;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionException;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelectionParser;
import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.MessageComponentSerializer;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The argument types of /sign. On the wire each is a greedy string, the only string a client reads past a
 * comma, so {@code 1,3} arrives whole. The server turns it into a selection while it parses the command, so a
 * bad selection is a syntax error before any handler runs.
 */
@SuppressWarnings("UnstableApiUsage")
public final class LineArguments {

    private final SignReplies replies;
    private final SignActions actions;

    public LineArguments(@NotNull SignReplies replies, @NotNull SignActions actions) {
        this.replies = replies;
        this.actions = actions;
    }

    /** {@code <lines>} and nothing after it: text after the selection fails, as a space is no line number. */
    public @NotNull ArgumentType<LineSelection> lines() {
        return new Typed<>(LineSelectionParser::parse, false, false);
    }

    /** {@code <lines> [<text>]}. */
    public @NotNull ArgumentType<LinesAndText> linesAndText() {
        return new Typed<>(LinesAndText::parse, true, false);
    }

    /**
     * {@code <lines> [<text>]} in the place of a subcommand. A word that does not start with a digit is not a
     * selection at all there, so it is an unknown command and not a bad line number.
     */
    public @NotNull ArgumentType<LinesAndText> shorthand() {
        return new Typed<>(LinesAndText::parse, true, true);
    }

    private final class Typed<T> implements CustomArgumentType.Converted<T, String> {

        private final Function<String, T> parser;
        private final boolean withText;
        private final boolean digitLedOnly;

        private Typed(@NotNull Function<String, T> parser, boolean withText, boolean digitLedOnly) {
            this.parser = parser;
            this.withText = withText;
            this.digitLedOnly = digitLedOnly;
        }

        @Override
        public @NotNull T convert(@NotNull String typed) throws CommandSyntaxException {
            if (this.digitLedOnly && !LinesAndText.startsLikeSelection(typed)) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().create();
            }
            try {
                return this.parser.apply(typed);
            } catch (LineSelectionException rejected) {
                throw new SimpleCommandExceptionType(MessageComponentSerializer.message()
                        .serialize(LineArguments.this.replies.selectionError(rejected.error()))).create();
            }
        }

        @Override
        public @NotNull ArgumentType<String> getNativeType() {
            return StringArgumentType.greedyString();
        }

        @Override
        public <S> @NotNull CompletableFuture<Suggestions> listSuggestions(
                @NotNull CommandContext<S> context, @NotNull SuggestionsBuilder builder) {
            return suggest(context, builder, this.withText);
        }
    }

    private <S> @NotNull CompletableFuture<Suggestions> suggest(@NotNull CommandContext<S> context,
                                                               @NotNull SuggestionsBuilder builder,
                                                               boolean withText) {
        try {
            SignSuggestions.Suggested suggested = SignSuggestions.arguments(builder.getRemaining(), withText,
                    selection -> context.getSource() instanceof CommandSourceStack source
                            && source.getExecutor() instanceof Player player
                            ? this.actions.textInView(player.getUniqueId(), selection) : List.of());
            SuggestionsBuilder offset = builder.createOffset(builder.getStart() + suggested.offset());
            suggested.values().forEach(offset::suggest);
            return offset.buildFuture();
        } catch (RuntimeException ex) {
            // Suggestions never raise an error.
            return builder.buildFuture();
        }
    }
}
