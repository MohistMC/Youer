package com.mohistmc.youer.api.gui;

import com.mohistmc.youer.util.I18n;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * 6-row paginated GUI with 45 item slots (0..44) and fixed bottom controls.
 * {@code openGUI} and {@code getGUI} call {@code render()}; paging buttons update {@code pageChoose} and
 * redraw the same {@code GUI} instance without reopening the window.
 *
 * @author LSeng
 */
public class DemoGUI {

    private static final GUIItem EMPTY_SLOT = new GUIItem(new ItemStack(Material.AIR));

    GUI gui;
    List<GUIItem> items = new ArrayList<>();
    int pageChoose = 0;

    /**
     * Creates a paginated GUI with close, previous/next page buttons.
     *
     * @param name window title
     */
    public DemoGUI(String name) {
        this.gui = new GUI(GUIType.SIXBYNINE, name);

        this.gui.setItem(new GUIItem(new ItemStackFactory(Material.GRAY_STAINED_GLASS_PANE)
                .hideTooltip()
                .build()), 45, 47, 48, 49, 50);

        this.gui.setItem(46, new GUIItem(new ItemStackFactory(Material.BARRIER)
                .setDisplayName(I18n.as("demogui.close"))
                .build()) {
            @Override
            public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                if (!type.isShiftClick() && type.isLeftClick()) {
                    VirtualGuiManager.close(u);
                }
            }
        });
    }

    /**
     * Returns a paginated item by index.
     *
     * @param index index in the full item list
     * @return display item
     */
    public final GUIItem getItem(int index) {
        return this.items.get(index);
    }

    /**
     * Removes a paginated item by index.
     *
     * @param index index in the full item list
     */
    public final void removeItem(int index) {
        this.items.remove(index);
    }

    /**
     * Removes a paginated item.
     *
     * @param item item to remove
     */
    public final void removeItem(GUIItem item) {
        this.items.remove(item);
    }

    /**
     * Appends an item to the paginated list.
     *
     * @param item display item
     */
    public final void addItem(GUIItem item) {
        this.items.add(item);
    }

    /**
     * Sets a raw GUI slot, bypassing pagination.
     *
     * @param slot target slot
     * @param item display item
     */
    public final void setItem(int slot, GUIItem item) {
        this.gui.setItem(slot, item);
    }

    /**
     * Appends items to the paginated list.
     *
     * @param items display items
     */
    public final void addItem(List<GUIItem> items) {
        for (GUIItem item : items) {
            addItem(item);
        }
    }

    /**
     * Appends items to the paginated list.
     *
     * @param items display items
     */
    public final void addItem(GUIItem... items) {
        for (GUIItem item : items) {
            addItem(item);
        }
    }

    /**
     * Returns the paginated item list.
     *
     * @return mutable item list
     */
    public final List<GUIItem> getItems() {
        return this.items;
    }

    /**
     * Clears all paginated items.
     */
    public final void clearItems() {
        this.items.clear();
    }

    /**
     * Sets the zero-based page index.
     *
     * @param page page index, clamped to {@code >= 0}
     */
    public final void setPage(int page) {
        this.pageChoose = Math.max(0, page);
    }

    /**
     * Returns the zero-based page index.
     *
     * @return current page
     */
    public final int getPage() {
        return this.pageChoose;
    }

    /**
     * Overrides a bottom bar slot. Call before {@code openGUI}; later changes need {@code refresh}.
     *
     * @param slot bottom bar slot
     * @param item display item
     */
    public void setBottomItem(int slot, GUIItem item) {
        this.gui.setItem(slot, item);
    }

    /**
     * Rebuilds the current page and returns the backing {@code GUI}.
     *
     * @return rendered GUI
     */
    public GUI getGUI() {
        return render();
    }

    private GUI render() {
        int page = items.isEmpty() ? 1 : (items.size() + 44) / 45;
        if (pageChoose >= page) {
            pageChoose = Math.max(0, page - 1);
        }
        for (int i = 0; i < 45; i++) {
            gui.setItem(i, EMPTY_SLOT);
        }

        int index = 0;
        int start = pageChoose * 45;
        int end = Math.min(start + 45, items.size());
        for (int i = start; i < end; i++) {
            gui.setItem(index, items.get(i));
            index++;
        }

        if (this.pageChoose == 0) {
            gui.setItem(51, new GUIItem(new ItemStackFactory(Material.RED_STAINED_GLASS_PANE)
                    .setDisplayName(I18n.as("demogui.homepage"))
                    .build()));
        } else {
            gui.setItem(51, new GUIItem(new ItemStackFactory(Material.RED_STAINED_GLASS_PANE)
                    .setDisplayName(I18n.as("demogui.ppage"))
                    .build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                    DemoGUI.this.pageChoose--;
                    render();
                }
            });
        }

        gui.setItem(52, new GUIItem(new ItemStackFactory(Material.PAPER, pageChoose + 1)
                .setDisplayName(I18n.as("demogui.nowpage", (pageChoose + 1), page))
                .build()));

        if (this.pageChoose < page - 1) {
            gui.setItem(53, new GUIItem(new ItemStackFactory(Material.LIME_STAINED_GLASS_PANE)
                    .setDisplayName(I18n.as("demogui.npage"))
                    .build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                    DemoGUI.this.pageChoose++;
                    render();
                }
            });
        } else {
            gui.setItem(53, new GUIItem(new ItemStackFactory(Material.LIME_STAINED_GLASS_PANE)
                    .setDisplayName(I18n.as("demogui.lastpage"))
                    .build()));
        }

        return this.gui;
    }

    /**
     * Renders the current page and sends it to a player.
     *
     * @param p target player
     */
    public void openGUI(Player p) {
        render().openGUI(p);
    }

}