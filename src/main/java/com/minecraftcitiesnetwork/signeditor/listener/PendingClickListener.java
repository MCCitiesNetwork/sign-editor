package com.minecraftcitiesnetwork.signeditor.listener;

import com.minecraftcitiesnetwork.signeditor.edit.PaperSignAccess;
import com.minecraftcitiesnetwork.signeditor.target.SignActions;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;

/** Completes a pending action when its player right-clicks a sign. */
public final class PendingClickListener implements Listener {

    private final SignActions actions;

    public PendingClickListener(@NotNull SignActions actions) {
        this.actions = actions;
    }

    // Last before monitor, so other plugins see the click first; a click they cancelled is left alone.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(@NotNull PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND || block == null) {
            return;
        }
        // Nearly every click on the server stops inside this call, at its first line: nothing is pending.
        if (this.actions.completePending(event.getPlayer().getUniqueId(), PaperSignAccess.positionOf(block))) {
            event.setCancelled(true);
        }
    }
}
