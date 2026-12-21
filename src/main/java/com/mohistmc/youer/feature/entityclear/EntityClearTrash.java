package com.mohistmc.youer.feature.entityclear;

import com.mohistmc.youer.YouerConfig;
import com.mohistmc.youer.api.gui.DemoGUI;
import com.mohistmc.youer.api.gui.GUIItem;
import com.mohistmc.youer.api.gui.ItemStackFactory;
import com.mohistmc.youer.util.I18n;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.thread.NamedThreadFactory;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Item trash can: cleared dropped items go here, players can freely take them out.
 * The overworld day index (fullTime / 24000) increments once per game day;
 * the trash is automatically emptied after the configured number of days (default: 1).
 *
 * @author Mgazul
 * @date 2026/8/11
 */
public class EntityClearTrash {

    private static final double NEARBY_PLAYER_RANGE = 64.0D;

    // Shared trash item list
    private static final List<TrashEntry> trashItems = new ArrayList<>();
    // Per-player DemoGUI cache to preserve page state across refreshes
    private static final Map<UUID, DemoGUI> playerGUIs = new HashMap<>();
    // Day index of the last cleanup
    private static long lastTrashDay = -1;

    private static final class TrashEntry {
        final ItemStack stack;
        final Set<String> chunks = new LinkedHashSet<>();
        final Set<String> nearbyPlayers = new LinkedHashSet<>();

        TrashEntry(ItemStack stack, String chunk, Collection<String> players) {
            this.stack = stack;
            this.chunks.add(chunk);
            this.nearbyPlayers.addAll(players);
        }

        TrashEntry(ItemStack stack, Collection<String> chunks, Collection<String> players) {
            this.stack = stack;
            this.chunks.addAll(chunks);
            this.nearbyPlayers.addAll(players);
        }

        void merge(TrashEntry other) {
            this.chunks.addAll(other.chunks);
            this.nearbyPlayers.addAll(other.nearbyPlayers);
        }
    }

    public static final ScheduledExecutorService TRASH = new ScheduledThreadPoolExecutor(1, new NamedThreadFactory("EntityClear - Trash"));

    public static void start() {
        init();
        // Check the overworld day index every 5 seconds (fullTime increases each tick, unaffected by doDaylightCycle)
        TRASH.scheduleAtFixedRate(EntityClearTrash::checkDay, 0, 5, TimeUnit.SECONDS);
    }

    public static void stop() {
        TRASH.shutdown();
    }

    public static void init() {
        World overworld = Bukkit.getWorlds().get(0);
        if (overworld != null) {
            lastTrashDay = overworld.getFullTime() / 24000;
        }
    }

    // Put a cleared dropped item into the trash
    public static void addItem(Item itemEntity) {
        ItemStack itemStack = itemEntity.getItemStack();
        if (itemStack == null || itemStack.isEmpty()) return;
        World world = itemEntity.getWorld();
        Location location = itemEntity.getLocation();
        String chunk = world.getName() + " (" + (location.getBlockX() >> 4) + ", " + (location.getBlockZ() >> 4) + ")";
        List<String> nearbyPlayers = new ArrayList<>();
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(location) <= NEARBY_PLAYER_RANGE * NEARBY_PLAYER_RANGE) {
                nearbyPlayers.add(player.getName());
            }
        }
        synchronized (trashItems) {
            // Try to stack with existing items first
            for (TrashEntry existing : trashItems) {
                if (existing.stack.isSimilar(itemStack) && existing.stack.getAmount() < existing.stack.getMaxStackSize()) {
                    int space = existing.stack.getMaxStackSize() - existing.stack.getAmount();
                    int toAdd = Math.min(space, itemStack.getAmount());
                    existing.stack.setAmount(existing.stack.getAmount() + toAdd);
                    existing.chunks.add(chunk);
                    existing.nearbyPlayers.addAll(nearbyPlayers);
                    itemStack.setAmount(itemStack.getAmount() - toAdd);
                    if (itemStack.getAmount() <= 0) return;
                }
            }
            // Remainder that didn't fit into existing stacks
            trashItems.add(new TrashEntry(itemStack.clone(), chunk, nearbyPlayers));
        }
    }

    /**
     * Merge identical items in the list so that each type occupies as few slots as possible.
     */
    private static void compactItems() {
        for (int i = 0; i < trashItems.size(); i++) {
            TrashEntry base = trashItems.get(i);
            if (base.stack == null || base.stack.isEmpty()) continue;
            int maxStack = base.stack.getMaxStackSize();
            if (base.stack.getAmount() >= maxStack) continue;
            Iterator<TrashEntry> iter = trashItems.listIterator(i + 1);
            while (iter.hasNext()) {
                TrashEntry other = iter.next();
                if (base.stack.isSimilar(other.stack)) {
                    int space = maxStack - base.stack.getAmount();
                    if (space <= 0) break;
                    int toAdd = Math.min(space, other.stack.getAmount());
                    base.stack.setAmount(base.stack.getAmount() + toAdd);
                    other.stack.setAmount(other.stack.getAmount() - toAdd);
                    base.merge(other);
                    if (other.stack.getAmount() <= 0) {
                        iter.remove();
                    }
                }
            }
        }
    }

    private static void checkDay() {
        if (MinecraftServer.getServer().hasStopped()) return;
        MinecraftServer.getServer().execute(() -> {
            if (!YouerConfig.trash_enable) return;
            World overworld = Bukkit.getWorlds().getFirst();
            if (overworld == null) return;
            long day = overworld.getFullTime() / 24000;
            if (lastTrashDay < 0) {
                lastTrashDay = day;
                return;
            }
            if (day - lastTrashDay >= YouerConfig.trash_days) {
                synchronized (trashItems) {
                    trashItems.clear();
                }
                lastTrashDay = day;
            }
        });
    }

    // drop the cached GUI so it isn't held after the player leaves
    public static void removeGUI(UUID uuid) {
        playerGUIs.remove(uuid);
    }

    private static ItemStack decorateTrashItem(TrashEntry entry) {
        ItemStack display = entry.stack.clone();
        ItemMeta meta = display.getItemMeta();
        if (meta == null) {
            return display;
        }
        List<String> lore = new ArrayList<>();
        if (meta.hasLore() && meta.getLore() != null) {
            lore.addAll(meta.getLore());
            lore.add("");
        }
        lore.add(I18n.as("entityclear.trash.chunk").formatted(String.join(", ", entry.chunks)));
        lore.add(I18n.as("entityclear.trash.players").formatted(
                entry.nearbyPlayers.isEmpty()
                        ? I18n.as("entityclear.trash.players.none")
                        : String.join(", ", entry.nearbyPlayers)));
        meta.setLore(lore);
        display.setItemMeta(meta);
        return display;
    }

    public static void openTrash(Player player) {
        DemoGUI demoGUI = playerGUIs.computeIfAbsent(player.getUniqueId(),
                k -> new DemoGUI(I18n.as("entityclear.trash.title")));
        demoGUI.clearItems();

        synchronized (trashItems) {
            // Compact identical items before displaying to reduce page count
            compactItems();
            // Reverse iteration: newest items (appended last) appear first in the GUI
            for (int i = trashItems.size() - 1; i >= 0; i--) {
                final TrashEntry entry = trashItems.get(i);
                GUIItem guiItem = new GUIItem(decorateTrashItem(entry)) {
                    @Override
                    public void ClickAction(ClickType type, Player p, ItemStack itemStack) {
                        if (!type.isShiftClick() && type.isLeftClick()) {
                            synchronized (trashItems) {
                                Iterator<TrashEntry> iter = trashItems.iterator();
                                while (iter.hasNext()) {
                                    TrashEntry current = iter.next();
                                    if (current == entry) {
                                        iter.remove();
                                        // Give the item to the player; if inventory is full, put it back
                                        for (ItemStack leftover : p.getInventory().addItem(entry.stack.clone()).values()) {
                                            trashItems.add(new TrashEntry(leftover, entry.chunks, entry.nearbyPlayers));
                                        }
                                        break;
                                    }
                                }
                            }
                            openTrash(p);
                        }
                    }
                };
                demoGUI.addItem(guiItem);
            }
        }

        demoGUI.openGUI(player);

        // Add "Back to first page" button at slot 45 (replaces gray glass pane)
        demoGUI.setBottomItem(45, new GUIItem(new ItemStackFactory(Material.COMPASS)
                .setDisplayName(I18n.as("entityclear.trash.back_to_first"))
                .build()) {
            @Override
            public void ClickAction(ClickType type, Player p, ItemStack itemStack) {
                if (!type.isShiftClick() && type.isLeftClick()) {
                    demoGUI.setPage(0);
                    openTrash(p);
                }
            }
        });
    }
}