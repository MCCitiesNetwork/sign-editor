package com.minecraftcitiesnetwork.signeditor.target;

import com.minecraftcitiesnetwork.signeditor.edit.PaperSignAccess;
import com.minecraftcitiesnetwork.signeditor.edit.SignPosition;
import com.minecraftcitiesnetwork.signeditor.edit.SignSide;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Server;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.jetbrains.annotations.NotNull;

/** Finds signs with the server's ray trace and the game's own rule for which side faces a player. */
public final class PaperSignTargeter implements SignTargeter {

    private final Server server;

    public PaperSignTargeter(@NotNull Server server) {
        this.server = server;
    }

    @Override
    public @NotNull Optional<SignSide> inView(@NotNull UUID player) {
        Player viewer = this.server.getPlayer(player);
        RayTraceResult hit = viewer == null ? null : viewer.rayTraceBlocks(reach(viewer));
        Block block = hit == null ? null : hit.getHitBlock();
        // Standing, wall, hanging and wall hanging signs all share the Sign state type.
        return block != null && block.getState(false) instanceof Sign sign ? Optional.of(facing(viewer, sign))
                : Optional.empty();
    }

    @Override
    public @NotNull Optional<SignSide> facing(@NotNull UUID player, @NotNull SignPosition position) {
        Player viewer = this.server.getPlayer(player);
        Sign sign = PaperSignAccess.liveSignAt(this.server, position);
        return viewer == null || sign == null ? Optional.empty() : Optional.of(facing(viewer, sign));
    }

    // How far the game lets this player reach a block: 4.5 blocks unless changed, and further in creative mode.
    private static double reach(@NotNull Player viewer) {
        AttributeInstance reach = viewer.getAttribute(Attribute.BLOCK_INTERACTION_RANGE);
        if (reach == null) {
            throw new IllegalStateException(viewer.getName() + " has no block interaction range.");
        }
        return reach.getValue();
    }

    private static @NotNull SignSide facing(@NotNull Player viewer, @NotNull Sign sign) {
        return PaperSignAccess.signSide(sign.getBlock(), sign.getInteractableSideFor(viewer));
    }
}
