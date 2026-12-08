package com.minecraftcitiesnetwork.signeditor.edit;

import com.minecraftcitiesnetwork.signeditor.selection.LineSelection;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.block.SignChangeEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The only {@link SignAccess} that touches the server. Main thread only. */
public final class PaperSignAccess implements SignAccess {

    private final Server server;
    private final Logger logger;
    // The sign change event this class is dispatching right now, or null.
    private SignChangeEvent raising;

    public PaperSignAccess(@NotNull Server server, @NotNull Logger logger) {
        this.server = server;
        this.logger = logger;
    }

    public static @NotNull SignPosition positionOf(@NotNull Block block) {
        return new SignPosition(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }

    public static @NotNull SignSide signSide(@NotNull Block block, @NotNull Side side) {
        return new SignSide(positionOf(block), side == Side.FRONT ? SignFace.FRONT : SignFace.BACK);
    }

    /** The lines a sign change event holds; a line a plugin set to nothing is an empty one. */
    public static @NotNull List<Component> linesOf(@NotNull SignChangeEvent event) {
        List<Component> lines = new ArrayList<>();
        for (int index = 0; index < LineSelection.COUNT; index++) {
            Component line = event.line(index);
            lines.add(line == null ? Component.empty() : line);
        }
        return List.copyOf(lines);
    }

    /**
     * The sign at a position, read straight from the world without copying it. For reading only: a change
     * made to it is not saved. Never loads a chunk.
     */
    public static @Nullable Sign liveSignAt(@NotNull Server server, @NotNull SignPosition position) {
        Block block = blockAt(server, position);
        return block != null && block.getState(false) instanceof Sign sign ? sign : null;
    }

    /** Whether a sign change event is one this class raised for the plugin's own edit pipeline. */
    public boolean raised(@NotNull SignChangeEvent event) {
        return event == this.raising;
    }

    @Override
    public @Nullable List<Component> readLines(@NotNull SignSide side) {
        Sign sign = liveSignAt(this.server, side.position());
        return sign == null ? null : List.copyOf(sign.getSide(bukkitSide(side.face())).lines());
    }

    @Override
    public boolean writeLines(@NotNull SignSide side, @NotNull List<Component> lines) {
        Sign sign = snapshotAt(side.position());
        if (sign == null) {
            return false;
        }
        setLines(sign, side.face(), lines);
        // No physics, and never replace a block that stopped being a sign.
        return sign.update(false, false);
    }

    @Override
    public boolean isWaxed(@NotNull SignPosition position) {
        Sign sign = liveSignAt(this.server, position);
        return sign != null && sign.isWaxed();
    }

    @Override
    public boolean setWaxed(@NotNull SignPosition position, boolean waxed) {
        Sign sign = snapshotAt(position);
        if (sign == null) {
            return false;
        }
        sign.setWaxed(waxed);
        return sign.update(false, false);
    }

    @Override
    public @NotNull Optional<List<Component>> callSignChange(@NotNull UUID player, @NotNull SignSide side,
                                                             @NotNull List<Component> staged) {
        Player editor = this.server.getPlayer(player);
        Block block = blockAt(this.server, side.position());
        if (editor == null || block == null) {
            return Optional.empty();
        }
        SignChangeEvent event = new SignChangeEvent(block, editor, new ArrayList<>(staged), bukkitSide(side.face()));
        // A listener of this event may run an edit of its own, so the event raised before is put back after.
        SignChangeEvent outer = this.raising;
        this.raising = event;
        try {
            this.server.getPluginManager().callEvent(event);
        } finally {
            this.raising = outer;
        }
        return event.isCancelled() ? Optional.empty() : Optional.of(linesOf(event));
    }

    @Override
    public void sendPreview(@NotNull UUID player, @NotNull SignSide side, @NotNull List<Component> lines) {
        Player viewer = this.server.getPlayer(player);
        Sign sign = snapshotAt(side.position());
        if (viewer == null || sign == null) {
            return;
        }
        // The state is a copy: it is sent to this player and never written to the world.
        setLines(sign, side.face(), lines);
        viewer.sendBlockUpdate(sign.getLocation(), sign);
    }

    @Override
    public void sendRealSign(@NotNull UUID player, @NotNull SignPosition position) {
        Player viewer = this.server.getPlayer(player);
        Block block = blockAt(this.server, position);
        if (viewer == null || block == null) {
            return;
        }
        if (block.getState(false) instanceof Sign sign) {
            viewer.sendBlockUpdate(block.getLocation(), sign);
        } else {
            viewer.sendBlockChange(block.getLocation(), block.getBlockData());
        }
    }

    @Override
    public boolean openEditor(@NotNull UUID player, @NotNull SignSide side) {
        Player editor = this.server.getPlayer(player);
        Sign sign = liveSignAt(this.server, side.position());
        if (editor == null || sign == null) {
            return false;
        }
        try {
            // Opening raises an event another plugin may cancel, and says nothing when one does. The sign
            // itself records who it was opened for, so that is asked afterwards. A record of this player
            // from an earlier opening would answer for this one, so it is wiped first.
            revoke(player, sign);
            editor.openSign(sign, bukkitSide(side.face()));
            return player.equals(sign.getAllowedEditorUniqueId());
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not open the sign editor for " + editor.getName() + ".", ex);
            return false;
        }
    }

    @Override
    public @Nullable UUID editorOf(@NotNull SignPosition position) {
        Sign sign = liveSignAt(this.server, position);
        // The sign forgets an editor who has left, or has gone too far away, at the moment it is asked.
        return sign == null ? null : sign.getAllowedEditorUniqueId();
    }

    @Override
    public void revokeEditor(@NotNull UUID player, @NotNull SignPosition position) {
        Sign sign = liveSignAt(this.server, position);
        if (sign != null) {
            revoke(player, sign);
        }
    }

    private static void revoke(@NotNull UUID player, @NotNull Sign sign) {
        if (player.equals(sign.getAllowedEditorUniqueId())) {
            sign.setAllowedEditorUniqueId(null);
        }
    }

    @Override
    public void playWaxFeedback(@NotNull SignPosition position, boolean waxed) {
        Block block = blockAt(this.server, position);
        if (block == null) {
            return;
        }
        Location location = block.getLocation();
        block.getWorld().playEffect(location, waxed ? Effect.COPPER_WAX_ON : Effect.COPPER_WAX_OFF, 0);
        if (!waxed) {
            // The wax-off effect is particles only.
            block.getWorld().playSound(location, Sound.ITEM_AXE_WAX_OFF, SoundCategory.BLOCKS, 1.0f, 1.0f);
        }
    }

    private static void setLines(@NotNull Sign sign, @NotNull SignFace face, @NotNull List<Component> lines) {
        org.bukkit.block.sign.SignSide text = sign.getSide(bukkitSide(face));
        for (int index = 0; index < LineSelection.COUNT; index++) {
            text.line(index, lines.get(index));
        }
    }

    private static @NotNull Side bukkitSide(@NotNull SignFace face) {
        return face == SignFace.FRONT ? Side.FRONT : Side.BACK;
    }

    // A copy of the sign: changes to it reach the world only through update().
    private @Nullable Sign snapshotAt(@NotNull SignPosition position) {
        Block block = blockAt(this.server, position);
        return block != null && block.getState() instanceof Sign sign ? sign : null;
    }

    private static @Nullable Block blockAt(@NotNull Server server, @NotNull SignPosition position) {
        World world = server.getWorld(position.world());
        // Never load a chunk for a sign.
        if (world == null || !world.isChunkLoaded(position.x() >> 4, position.z() >> 4)) {
            return null;
        }
        return world.getBlockAt(position.x(), position.y(), position.z());
    }
}
