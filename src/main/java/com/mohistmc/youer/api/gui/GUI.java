package com.mohistmc.youer.api.gui;

import java.util.Objects;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Fixed-size slot layout for a virtual window. Display items live only in {@code items};
 * no Bukkit {@code Inventory} is created on the server. Slot count and client screen
 * come from {@code type} (chest rows or workstation such as {@code DISPENSER} / {@code ANVIL}).
 *
 * @author LSeng
 */
public class GUI {

    /**
     * Handler receiving raw clicks; when set, {@code GUIItem.ClickAction} is bypassed.
     */
    @FunctionalInterface
    public interface ClickHandler {
        void onClick(ClickContext context);
    }

    /**
     * Slot contents, length {@code type.getSize()}.
     */
    public GUIItem[] items;

    /**
     * Legacy field; always {@code null} for virtual GUIs.
     */
    public Inventory inv;

    GUIType type;

    /**
     * Window title. Supports Youer color API and legacy section color codes.
     */
    public String tempName;

    /**
     * Cursor item shown to the client; {@code null} means empty.
     */
    public ItemStack carried;

    /**
     * Optional raw click handler for plugin-driven logic.
     */
    public ClickHandler clickHandler;

    private GUI() {
    }

    /**
     * Creates a GUI with {@code type.getSize()} slots.
     *
     * @param type window preset
     * @param name window title
     */
    public GUI(GUIType type, String name) {
        this.type = type;
        this.tempName = name;
        this.items = new GUIItem[type.getSize()];
    }

    /**
     * Returns the window preset.
     *
     * @return GUI type
     */
    public GUIType getType() {
        return type;
    }

    /**
     * Sets the raw click handler.
     *
     * @param handler click handler, or {@code null} to use {@code GUIItem.ClickAction}
     * @return this GUI
     */
    public GUI setClickHandler(ClickHandler handler) {
        this.clickHandler = handler;
        return this;
    }

    /**
     * Places the same item at multiple slots.
     *
     * @param item display item
     * @param index target slots
     */
    public final void setItem(GUIItem item, int... index) {
        for (int i : index) {
            setItem(i, item);
        }
    }

    /**
     * Places an item at one slot; {@code null} becomes an AIR placeholder.
     *
     * @param index target slot
     * @param item display item
     */
    public final void setItem(int index, GUIItem item) {
        this.items[index] = Objects.requireNonNullElseGet(item, () -> new GUIItem(new ItemStack(Material.AIR)));
    }

    /**
     * Returns the item at a slot.
     *
     * @param index target slot
     * @return display item, never {@code null} after {@code setItem}
     */
    public final GUIItem getItem(int index) {
        return this.items[index];
    }

    /**
     * Sends this GUI to a player as a packet-only window.
     *
     * @param p target player
     * @throws NullPointerException if {@code type} has no menu preset
     */
    public void openGUI(Player p) {
        VirtualGuiManager.open(p, this);
    }

}
