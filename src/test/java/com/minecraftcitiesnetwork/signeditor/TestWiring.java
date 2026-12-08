package com.minecraftcitiesnetwork.signeditor;

import com.minecraftcitiesnetwork.signeditor.clipboard.Clipboards;
import com.minecraftcitiesnetwork.signeditor.edit.FakeSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignEditService;
import com.minecraftcitiesnetwork.signeditor.edit.WaxSuspensions;
import com.minecraftcitiesnetwork.signeditor.editor.EditorSessions;
import com.minecraftcitiesnetwork.signeditor.history.SignHistory;
import com.minecraftcitiesnetwork.signeditor.message.SignReplies;
import com.minecraftcitiesnetwork.signeditor.target.FakeSignTargeter;
import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import com.minecraftcitiesnetwork.signeditor.waiting.WaitingSlots;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.LogRecord;
import net.kyori.adventure.audience.Audience;
import org.jetbrains.annotations.NotNull;

/**
 * The plugin's own wiring, {@link SignEditorWiring}, over an in-memory world. One player, whose replies are
 * recorded.
 */
public final class TestWiring {

    public final UUID player = UUID.randomUUID();
    public final FakeSignAccess world = new FakeSignAccess();
    public final FakeSignTargeter targeter = new FakeSignTargeter();
    public final RecordingAudience audience = new RecordingAudience();
    public final List<LogRecord> logged = new ArrayList<>();
    /** Set to make the next reply fail once, which stands in for any unexpected failure. */
    public boolean failNextReply;

    private final SignEditorWiring wiring = SignEditorWiring.over(this.world, this.targeter,
            TestFiles.shippedMessages(), this::audienceOf, TestLogs.recordingInto(this.logged));
    public final SignHistory history = this.wiring.history();
    public final WaxSuspensions suspensions = this.wiring.suspensions();
    public final WaitingSlots slots = this.wiring.slots();
    public final SignEditService service = this.wiring.service();
    public final Clipboards clipboards = this.wiring.clipboards();
    public final EditorSessions sessions = this.wiring.sessions();
    public final SignReplies replies = this.wiring.replies();
    public final SignActions actions = this.wiring.actions();

    private Audience audienceOf(@NotNull UUID id) {
        if (this.failNextReply) {
            this.failNextReply = false;
            throw new IllegalStateException("reply failed");
        }
        return id.equals(this.player) ? this.audience : null;
    }
}
