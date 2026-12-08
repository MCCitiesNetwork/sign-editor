package com.minecraftcitiesnetwork.signeditor.command;

import com.minecraftcitiesnetwork.signeditor.Permissions;
import com.minecraftcitiesnetwork.signeditor.edit.LinePatch;
import com.minecraftcitiesnetwork.signeditor.help.HelpPages;
import com.minecraftcitiesnetwork.signeditor.message.MessageKeys;
import com.minecraftcitiesnetwork.signeditor.message.ReloadResult;
import com.minecraftcitiesnetwork.signeditor.message.SignReplies;
import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import com.minecraftcitiesnetwork.signeditor.text.SignTextFormat;
import com.minecraftcitiesnetwork.signeditor.waiting.PendingAction;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The /sign command tree. Each subcommand declares its own permission, so players are only offered, and can
 * only run, the subcommands they may use. This class only translates arguments in and messages out.
 */
@SuppressWarnings("UnstableApiUsage")
public final class SignCommand {

    public static final String DESCRIPTION = "Edit the text of existing signs.";
    public static final List<String> ALIASES = List.of("editsign", "se");

    private static final String PAGE = "page";
    private static final String LINES = "lines";

    /** What a subcommand does once the sender is known to be a player. */
    private interface PlayerBody {
        void run(@NotNull UUID player, @NotNull CommandSender sender, @NotNull CommandContext<CommandSourceStack> context)
                throws CommandSyntaxException;
    }

    /** What a subcommand does with the lines it was given, or with every line when it was given none. */
    private interface SelectionBody {
        void run(@NotNull UUID player, @NotNull CommandSender sender, @NotNull LineSelection selection);
    }

    private final SignActions actions;
    private final SignReplies replies;
    private final LineArguments arguments;
    private final Supplier<CompletableFuture<ReloadResult>> reload;
    private final Executor mainThread;
    private final String version;
    private final Logger logger;

    private SignCommand(@NotNull SignActions actions, @NotNull SignReplies replies,
                        @NotNull Supplier<CompletableFuture<ReloadResult>> reload, @NotNull Executor mainThread,
                        @NotNull String version, @NotNull Logger logger) {
        this.actions = actions;
        this.replies = replies;
        this.arguments = new LineArguments(replies, actions);
        this.reload = reload;
        this.mainThread = mainThread;
        this.version = version;
        this.logger = logger;
    }

    /**
     * @param reload reloads the messages off the main thread
     * @param mainThread the server's main-thread executor, for replying after a reload
     * @param version the plugin's version, from its descriptor
     */
    public static @NotNull LiteralCommandNode<CommandSourceStack> create(
            @NotNull SignActions actions, @NotNull SignReplies replies,
            @NotNull Supplier<CompletableFuture<ReloadResult>> reload, @NotNull Executor mainThread,
            @NotNull String version, @NotNull Logger logger) {
        return new SignCommand(actions, replies, reload, mainThread, version, logger).tree();
    }

    private @NotNull LiteralCommandNode<CommandSourceStack> tree() {
        return Commands.literal("sign")
                .executes(context -> help(context, 1))
                .then(Commands.literal("help").requires(has(Permissions.HELP))
                        .executes(context -> help(context, 1))
                        .then(Commands.argument(PAGE, IntegerArgumentType.integer(1))
                                .suggests(this::suggestPages)
                                .executes(context -> help(context, IntegerArgumentType.getInteger(context, PAGE)))))
                .then(Commands.literal("ui").requires(has(Permissions.UI))
                        .executes(player((id, sender, context) ->
                                this.actions.request(id, new PendingAction.OpenEditor(bypass(sender))))))
                .then(Commands.literal("set").requires(has(Permissions.SET))
                        .then(Commands.argument(LINES, this.arguments.linesAndText())
                                .executes(player((id, sender, context) ->
                                        set(id, sender, context.getArgument(LINES, LinesAndText.class))))))
                .then(withOptionalLines("clear", Permissions.CLEAR, this::clear))
                .then(withOptionalLines("copy", Permissions.COPY, (id, sender, selection) ->
                        this.actions.request(id, new PendingAction.Copy(selection))))
                .then(withOptionalLines("cut", Permissions.CUT, (id, sender, selection) ->
                        this.actions.request(id, new PendingAction.Cut(selection, bypass(sender)))))
                .then(Commands.literal("cancel").requires(has(Permissions.CANCEL))
                        .executes(player((id, sender, context) -> this.actions.cancel(id))))
                .then(Commands.literal("status").requires(has(Permissions.STATUS))
                        .executes(player((id, sender, context) -> this.actions.status(id))))
                .then(Commands.literal("paste").requires(has(Permissions.PASTE))
                        .executes(player((id, sender, context) -> this.actions.paste(id, bypass(sender)))))
                .then(Commands.literal("undo").requires(has(Permissions.UNDO))
                        .executes(player((id, sender, context) -> this.actions.undo(id, bypass(sender)))))
                .then(Commands.literal("redo").requires(has(Permissions.REDO))
                        .executes(player((id, sender, context) -> this.actions.redo(id, bypass(sender)))))
                .then(Commands.literal("wax").requires(has(Permissions.WAX))
                        .executes(player((id, sender, context) ->
                                this.actions.request(id, new PendingAction.Wax()))))
                .then(Commands.literal("unwax").requires(has(Permissions.UNWAX))
                        .executes(player((id, sender, context) ->
                                this.actions.request(id, new PendingAction.Unwax()))))
                .then(Commands.literal("version").requires(has(Permissions.VERSION))
                        .executes(context -> {
                            context.getSource().getSender().sendMessage(this.replies.version(this.version));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("reload").requires(has(Permissions.RELOAD))
                        .executes(this::reload))
                // The short form: "/sign <lines> <text>" sets, "/sign <lines>" clears.
                .then(Commands.argument(LINES, this.arguments.shorthand())
                        .requires(has(Permissions.SET).or(has(Permissions.CLEAR)))
                        .executes(player((id, sender, context) ->
                                shorthand(id, sender, context.getArgument(LINES, LinesAndText.class)))))
                .build();
    }

    // "/sign <name>" acts on every line, "/sign <name> <lines>" on those named.
    private @NotNull LiteralArgumentBuilder<CommandSourceStack> withOptionalLines(
            @NotNull String name, @NotNull String permission, @NotNull SelectionBody body) {
        return Commands.literal(name).requires(has(permission))
                .executes(player((id, sender, context) -> body.run(id, sender, LineSelection.ALL)))
                .then(Commands.argument(LINES, this.arguments.lines())
                        .executes(player((id, sender, context) ->
                                body.run(id, sender, context.getArgument(LINES, LineSelection.class)))));
    }

    // Only reads the permission: this also runs when the command tree is sent to a client.
    private static @NotNull Predicate<CommandSourceStack> has(@NotNull String permission) {
        return source -> source.getSender().hasPermission(permission);
    }

    // Read when the command runs, and stored with a pending action: permission is not checked again at the click.
    private static boolean bypass(@NotNull CommandSender sender) {
        return sender.hasPermission(Permissions.WAX_BYPASS);
    }

    private @NotNull Command<CommandSourceStack> player(@NotNull PlayerBody body) {
        return context -> {
            CommandSender sender = context.getSource().getSender();
            if (!(context.getSource().getExecutor() instanceof Player player)) {
                sender.sendMessage(this.replies.message(MessageKeys.COMMON_PLAYERS_ONLY));
                return 0;
            }
            try {
                body.run(player.getUniqueId(), sender, context);
                return Command.SINGLE_SUCCESS;
            } catch (RuntimeException ex) {
                this.actions.failed(player.getUniqueId(), "A /sign command failed.", ex);
                return 0;
            }
        };
    }

    private void set(@NotNull UUID player, @NotNull CommandSender sender, @NotNull LinesAndText argument) {
        Component line = argument.text() == null ? Component.empty() : SignTextFormat.toComponent(argument.text());
        this.actions.request(player, new PendingAction.ChangeText(
                LinePatch.of(argument.selection(), line), bypass(sender)));
    }

    private void clear(@NotNull UUID player, @NotNull CommandSender sender, @NotNull LineSelection selection) {
        this.actions.request(player, new PendingAction.ChangeText(
                LinePatch.of(selection, Component.empty()), bypass(sender)));
    }

    private void shorthand(@NotNull UUID player, @NotNull CommandSender sender, @NotNull LinesAndText argument)
            throws CommandSyntaxException {
        if (argument.text() != null) {
            require(sender, Permissions.SET);
            set(player, sender, argument);
        } else {
            require(sender, Permissions.CLEAR);
            clear(player, sender, argument.selection());
        }
    }

    // A subcommand the sender may not use does not exist for them.
    private static void require(@NotNull CommandSender sender, @NotNull String permission)
            throws CommandSyntaxException {
        if (!sender.hasPermission(permission)) {
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand().create();
        }
    }

    private int help(@NotNull CommandContext<CommandSourceStack> context, int page) throws CommandSyntaxException {
        CommandSender sender = context.getSource().getSender();
        require(sender, Permissions.HELP);
        this.replies.help(HelpPages.page(sender::hasPermission, page)).forEach(sender::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    private @NotNull CompletableFuture<Suggestions> suggestPages(
            @NotNull CommandContext<CommandSourceStack> context, @NotNull SuggestionsBuilder builder) {
        int pages = HelpPages.pageCount(context.getSource().getSender()::hasPermission);
        if (pages > 1) {
            for (int page = 1; page <= pages; page++) {
                if (String.valueOf(page).startsWith(builder.getRemaining())) {
                    builder.suggest(page);
                }
            }
        }
        return builder.buildFuture();
    }

    private int reload(@NotNull CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        this.reload.get().thenAcceptAsync(result -> {
            // The player may have left while the file was read.
            if (sender instanceof Player player && !player.isOnline()) {
                return;
            }
            sender.sendMessage(this.replies.reload(result));
        }, this.mainThread).exceptionally(ex -> {
            this.logger.log(Level.SEVERE, "Could not reply to /sign reload.", ex);
            return null;
        });
        return Command.SINGLE_SUCCESS;
    }
}
