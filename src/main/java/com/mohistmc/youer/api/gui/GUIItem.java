package com.mohistmc.youer.api.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * A display item with an optional click handler for {@code GUI}.
 * {@code display} is sent to the client as packet data only; it never enters a server inventory.
 *
 * @author LSeng
 */
public class GUIItem {

    /**
     * Displayed item, sent via {@code ClientboundContainerSetContentPacket}.
     */
    ItemStack display;

    /**
     * Creates an item with no click action.
     *
     * @param display item shown to the client
     */
    public GUIItem(ItemStack display) {
        this.display = display;
    }

    /**
     * Called when the player clicks this slot in a virtual GUI.
     * Override to handle clicks; the window is redrawn after this returns.
     *
     * @param type click type
     * @param p clicking player
     * @param itemStack the displayed {@code ItemStack}
     */
    public void ClickAction(ClickType type, Player p, ItemStack itemStack) {

    }

    /**
     * Returns the displayed item.
     *
     * @return display item
     */
    public ItemStack getDisplay() {
        return display;
    }
}
