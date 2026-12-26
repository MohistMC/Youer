package com.mohistmc.youer.api.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * Raw click information forwarded from a packet-only window to its click handler.
 * Slot data, cursor items, and inventory edits belong to the plugin.
 */
public final class ClickContext {

    public final Player player;
    public final int slot;
    public final ClickType clickType;
    public final int button;
    public final ItemStack carried;
    public final int viewSize;
    public final boolean swap;
    public final boolean drop;

    ClickContext(Player player, int slot, ClickType clickType, int button, ItemStack carried,
            int viewSize, boolean swap, boolean drop) {
        this.player = player;
        this.slot = slot;
        this.clickType = clickType;
        this.button = button;
        this.carried = carried;
        this.viewSize = viewSize;
        this.swap = swap;
        this.drop = drop;
    }

    /**
     * Redraws the window from the backing {@code GUI}.
     */
    public void refresh() {
        VirtualGuiManager.refresh(player);
    }

    /**
     * Closes the window and resyncs the real inventory.
     */
    public void close() {
        VirtualGuiManager.close(player);
    }
}
