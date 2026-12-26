package com.mohistmc.youer.api.gui;

import lombok.Getter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.MenuType;

/**
 * Window presets for {@code GUI}. Each preset maps to a vanilla {@code MenuType} and declares
 * the exact number of display slots; the client appends 36 player inventory slots.
 * {@code CANCEL} marks a canceled GUI and throws on {@code GUI.openGUI};
 * {@code UNKNOWN} is returned by {@code fromRows} for unsupported row counts.
 *
 * @author LSeng
 */
@Getter
public enum GUIType {

    /**
     * 1 row chest, 9 slots.
     */
    ONEBYNINE(1, 9, MenuType.GENERIC_9x1),
    /**
     * 2 row chest, 18 slots.
     */
    TWOBYNINE(2, 18, MenuType.GENERIC_9x2),
    /**
     * 3 row chest, 27 slots.
     */
    THREEBYNINE(3, 27, MenuType.GENERIC_9x3),
    /**
     * 4 row chest, 36 slots.
     */
    FOURBYNINE(4, 36, MenuType.GENERIC_9x4),
    /**
     * 5 row chest, 45 slots.
     */
    FIVEBYNINE(5, 45, MenuType.GENERIC_9x5),
    /**
     * 6 row chest, 54 slots.
     */
    SIXBYNINE(6, 54, MenuType.GENERIC_9x6),
    /**
     * Dispenser or dropper, 9 slots.
     */
    DISPENSER(0, 9, MenuType.GENERIC_3x3),
    /**
     * Hopper, 5 slots.
     */
    HOPPER(0, 5, MenuType.HOPPER),
    /**
     * Anvil, 3 slots.
     */
    ANVIL(0, 3, MenuType.ANVIL),
    /**
     * Grindstone, 3 slots.
     */
    GRINDSTONE(0, 3, MenuType.GRINDSTONE),
    /**
     * Smithing table, 4 slots.
     */
    SMITHING(0, 4, MenuType.SMITHING),
    /**
     * Cartography table, 3 slots.
     */
    CARTOGRAPHY_TABLE(0, 3, MenuType.CARTOGRAPHY_TABLE),
    /**
     * Stonecutter, 2 slots.
     */
    STONECUTTER(0, 2, MenuType.STONECUTTER),
    /**
     * Loom, 4 slots.
     */
    LOOM(0, 4, MenuType.LOOM),
    /**
     * Furnace, 3 slots.
     */
    FURNACE(0, 3, MenuType.FURNACE),
    /**
     * Blast furnace, 3 slots.
     */
    BLAST_FURNACE(0, 3, MenuType.BLAST_FURNACE),
    /**
     * Smoker, 3 slots.
     */
    SMOKER(0, 3, MenuType.SMOKER),
    /**
     * Brewing stand, 5 slots.
     */
    BREWING_STAND(0, 5, MenuType.BREWING_STAND),
    /**
     * Enchanting table, 2 slots.
     */
    ENCHANTMENT(0, 2, MenuType.ENCHANTMENT),
    /**
     * Crafting table, 10 slots.
     */
    CRAFTING(0, 10, MenuType.CRAFTING),
    /**
     * Shulker box, 27 slots.
     */
    SHULKER_BOX(0, 27, MenuType.SHULKER_BOX),
    /**
     * Beacon, 1 slot.
     */
    BEACON(0, 1, MenuType.BEACON),
    /**
     * Unsupported row count.
     */
    UNKNOWN(-1, 0, null),
    /**
     * Canceled GUI marker; throws on {@code GUI.openGUI}.
     */
    CANCEL(0, 0, null);

    private final int rows;
    private final int size;
    private final MenuType<?> menuType;

    GUIType(int rows, int size, MenuType<?> menuType) {
        this.rows = rows;
        this.size = size;
        this.menuType = menuType;
    }

    /**
     * Returns the vanilla menu registry id, or an empty string for invalid presets.
     *
     * @return menu id such as {@code generic_3x3} or {@code anvil}
     */
    public String getMenuId() {
        return menuType == null ? "" : BuiltInRegistries.MENU.getKey(menuType).getPath();
    }

    /**
     * Finds the chest preset for a row count.
     *
     * @param rows row count, 1 to 6
     * @return matching chest type, or {@code UNKNOWN}
     */
    public static GUIType fromRows(int rows) {
        return switch (rows) {
            case 1 -> ONEBYNINE;
            case 2 -> TWOBYNINE;
            case 3 -> THREEBYNINE;
            case 4 -> FOURBYNINE;
            case 5 -> FIVEBYNINE;
            case 6 -> SIXBYNINE;
            default -> UNKNOWN;
        };
    }
}
