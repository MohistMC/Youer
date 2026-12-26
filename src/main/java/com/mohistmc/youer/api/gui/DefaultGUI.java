package com.mohistmc.youer.api.gui;

import java.util.Arrays;
import java.util.List;
import org.bukkit.entity.Player;

/**
 * Direct slot-access wrapper over {@code GUI}, without pagination.
 */
public class DefaultGUI {

    GUI gui;

    /**
     * Creates a GUI with the given size and title.
     *
     * @param type window size preset
     * @param name window title
     */
    public DefaultGUI(GUIType type, String name) {
        this.gui = new GUI(type, name);
    }

    /**
     * Returns the item at a slot.
     *
     * @param index target slot
     * @return display item
     */
    public final GUIItem getItem(int index) {
        return this.gui.getItem(index);
    }

    /**
     * Places an item at a slot.
     *
     * @param slot target slot
     * @param item display item
     */
    public final void setItem(int slot, GUIItem item) {
        this.gui.setItem(slot, item);
    }

    /**
     * Returns a snapshot of all slot items.
     *
     * @return unmodifiable list of display items
     */
    public final List<GUIItem> getItems() {
        return Arrays.stream(this.gui.items).toList();
    }

    /**
     * Returns the underlying {@code GUI}.
     *
     * @return backing GUI
     */
    public GUI getGUI() {
        return this.gui;
    }

    /**
     * Sends this GUI to a player.
     *
     * @param p target player
     */
    public void openGUI(Player p) {
        getGUI().openGUI(p);
    }
}

