package com.minecraftcitiesnetwork.signeditor;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.signeditor.clipboard.Clipboards;
import com.minecraftcitiesnetwork.signeditor.edit.SignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignEditService;
import com.minecraftcitiesnetwork.signeditor.edit.WaxSuspensions;
import com.minecraftcitiesnetwork.signeditor.editor.EditorSessions;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import com.minecraftcitiesnetwork.signeditor.message.SignReplies;
import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import com.minecraftcitiesnetwork.signeditor.target.SignTargeter;
import com.minecraftcitiesnetwork.signeditor.waiting.WaitingSlots;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import org.jetbrains.annotations.NotNull;

/**
 * The plugin's objects, built from the seams to the server. The plugin class builds it over the real server
 * and the tests over an in-memory one, so both run the same wiring.
 *
 * @param history every player's undo and redo
 * @param suspensions the signs whose wax is off for an editor session
 * @param slots what each player has outstanding
 * @param service the edit pipeline
 * @param clipboards every player's clipboard
 * @param sessions the sign editor round trip
 * @param replies results to messages
 * @param actions what each command does
 */
public record SignEditorWiring(@NotNull SignHistory history, @NotNull WaxSuspensions suspensions,
                               @NotNull WaitingSlots slots, @NotNull SignEditService service,
                               @NotNull Clipboards clipboards, @NotNull EditorSessions sessions,
                               @NotNull SignReplies replies, @NotNull SignActions actions) {

    /**
     * @param audiences finds an online player to reply to; gives null for a player who has left
     */
    public static @NotNull SignEditorWiring over(@NotNull SignAccess access, @NotNull SignTargeter targeter,
                                                 @NotNull MessageContainer messages,
                                                 @NotNull Function<UUID, Audience> audiences,
                                                 @NotNull Logger logger) {
        SignHistory history = new SignHistory();
        WaxSuspensions suspensions = new WaxSuspensions(access);
        WaitingSlots slots = new WaitingSlots(access, suspensions);
        SignEditService service = new SignEditService(access, history, suspensions);
        Clipboards clipboards = new Clipboards(access, service);
        EditorSessions sessions = new EditorSessions(access, slots, service, suspensions);
        SignReplies replies = new SignReplies(messages);
        SignActions actions = new SignActions(targeter, access, slots, service, clipboards, sessions, history,
                replies, audiences, logger);
        return new SignEditorWiring(history, suspensions, slots, service, clipboards, sessions, replies, actions);
    }
}
