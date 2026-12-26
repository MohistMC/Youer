package com.mohistmc.youer.api.gui;

import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import com.mohistmc.youer.api.ColorAPI;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.craftbukkit.util.CraftChatMessage;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.plugin.Plugin;

/**
 * Packet-only GUI backend. Windows are sent with {@code ClientboundOpenScreenPacket}
 * and {@code ClientboundContainerSetContentPacket}; no Bukkit {@code Inventory} or
 * {@code AbstractContainerMenu} is created on the server, so display items cannot be taken.
 *
 * - Container IDs stay in {@code 101..127} (real menus use {@code 1..100}; inbound IDs are signed bytes).
 * - Each redraw bumps {@code stateId}; clicks carrying an outdated state are dropped and resynced.
 * - Clicks are intercepted in {@code ServerGamePacketListenerImpl} and forwarded to
 *   {@code GUI.clickHandler} or {@code GUIItem.ClickAction}; all slot and inventory logic belongs to plugins.
 * - Closing, quitting, or plugin disable sends a close packet and resyncs the real inventory.
 */
public final class VirtualGuiManager {

    private static final Logger LOGGER = LogManager.getLogger("VirtualGui");
    private static final int MIN_ID = 101;
    private static final int ID_RANGE = 27;
    private static final int MAX_CLOSED_IDS = 8;
    private static final AtomicInteger NEXT_ID = new AtomicInteger(MIN_ID);
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, Deque<Integer>> SERVER_CLOSED = new ConcurrentHashMap<>();

    /**
     * Currently open GUI per player; kept for compatibility.
     */
    public static Map<Player, GUI> openGUI = new ConcurrentHashMap<>();

    private VirtualGuiManager() {
    }

    private static final class Session {
        final int containerId;
        final GUI gui;
        final String titleKey;
        final ClassLoader owner;
        final Plugin ownerPlugin;
        volatile int stateId;
        long lastResyncNanos;
        org.bukkit.inventory.ItemStack carried;

        Session(int containerId, GUI gui, String titleKey, ClassLoader owner, Plugin ownerPlugin) {
            this.containerId = containerId;
            this.gui = gui;
            this.titleKey = titleKey;
            this.owner = owner;
            this.ownerPlugin = ownerPlugin;
            this.carried = gui.carried;
        }
    }

    /**
     * Opens a GUI, or redraws it when the same instance and title are already open.
     *
     * @param player target player
     * @param gui virtual GUI
     * @throws NullPointerException if {@code gui.type} has no menu preset
     */
    public static void open(Player player, GUI gui) {
        if (gui.type == null || gui.type.getMenuType() == null) {
            throw new NullPointerException("Canceled or non-existent GUI");
        }
        ClassLoader owner = ownerLoader(gui);
        openSession(player, gui, owner, findPlugin(owner));
    }

    private static void openSession(Player player, GUI gui, ClassLoader owner, Plugin ownerPlugin) {
        ServerPlayer handle = ((CraftPlayer) player).getHandle();
        String titleKey = gui.tempName == null ? "" : ColorAPI.string(gui.tempName);
        UUID uuid = player.getUniqueId();
        Session current = SESSIONS.get(uuid);
        if (current != null && current.gui == gui && current.titleKey.equals(titleKey)) {
            openGUI.put(player, gui);
            sendContent(handle, current);
            return;
        }
        Session old = SESSIONS.remove(uuid);
        if (old != null) {
            closeSession(uuid, old, handle);
        }
        SERVER_CLOSED.remove(uuid);
        int id = nextId();
        Session session = new Session(id, gui, titleKey, owner, ownerPlugin);
        SESSIONS.put(uuid, session);
        openGUI.put(player, gui);
        Component title = CraftChatMessage.fromStringOrNull(titleKey);
        handle.connection.send(new ClientboundOpenScreenPacket(id, gui.type.getMenuType(),
                title == null ? Component.literal("") : title));
        sendContent(handle, session);
    }

    /**
     * Resends the current window contents to a player.
     *
     * @param player target player
     */
    public static void refresh(Player player) {
        Session session = SESSIONS.get(player.getUniqueId());
        if (session != null) {
            session.carried = session.gui.carried;
            sendContent(((CraftPlayer) player).getHandle(), session);
        }
    }

    /**
     * Closes the player's virtual window and resyncs the real inventory.
     *
     * @param player target player
     */
    public static void close(Player player) {
        UUID uuid = player.getUniqueId();
        Session session = SESSIONS.get(uuid);
        if (session == null) {
            return;
        }
        closeSession(uuid, session, ((CraftPlayer) player).getHandle());
    }

    /**
     * NMS click hook. Forwards the raw click to the GUI handler and redraws the window.
     *
     * @return {@code true} if the packet belonged to a virtual window and was consumed
     */
    public static boolean onClick(ServerPlayer player, ServerboundContainerClickPacket packet) {
        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);
        if (session == null || session.containerId != packet.getContainerId()) {
            return false;
        }
        player.resetLastActionTime();
        if (isOwnerDisabled(session)) {
            close(player.getBukkitEntity());
            return true;
        }
        if (player.isImmobile() || packet.getStateId() != session.stateId) {
            if (System.nanoTime() - session.lastResyncNanos >= 50_000_000L) {
                sendContent(player, session);
            }
            return true;
        }
        GUI gui = session.gui;
        gui.carried = session.carried;
        ClickType click = clickType(packet.getClickType(), packet.getButtonNum());
        if (gui.clickHandler != null) {
            org.bukkit.inventory.ItemStack carried = gui.carried == null
                ? new org.bukkit.inventory.ItemStack(Material.AIR) : gui.carried.clone();
            boolean swap = packet.getClickType() == net.minecraft.world.inventory.ClickType.SWAP;
            boolean drop = packet.getClickType() == net.minecraft.world.inventory.ClickType.THROW;
            gui.clickHandler.onClick(new ClickContext(player.getBukkitEntity(), packet.getSlotNum(),
                click, packet.getButtonNum(), carried, displaySlots(gui), swap, drop));
        } else {
            int slot = packet.getSlotNum();
            if (slot >= 0 && slot < displaySlots(gui)) {
                GUIItem item = gui.items[slot];
                if (item != null) {
                    item.ClickAction(click, player.getBukkitEntity(), item.display);
                }
            }
        }
        session.carried = gui.carried;
        Session current = SESSIONS.get(uuid);
        if (current == session && session.stateId == packet.getStateId()
                && session.containerId == packet.getContainerId()) {
            sendContent(player, session);
        }
        return true;
    }

    /**
     * NMS close hook. Drops the session and resyncs the real inventory.
     *
     * @return {@code true} if the close packet was consumed
     */
    public static boolean onClose(ServerPlayer player, ServerboundContainerClosePacket packet) {
        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);
        int id = packet.getContainerId();
        if (session != null && session.containerId == id) {
            closeSession(uuid, session, player);
            return true;
        }
        Deque<Integer> closed = SERVER_CLOSED.get(uuid);
        if (closed != null && closed.remove(id)) {
            if (closed.isEmpty()) {
                SERVER_CLOSED.remove(uuid, closed);
            }
            return true;
        }
        return id >= MIN_ID && id < MIN_ID + ID_RANGE;
    }

    /**
     * Drops all session state for a player without sending packets.
     *
     * @param player disconnecting player
     */
    public static void forget(Player player) {
        UUID uuid = player.getUniqueId();
        SESSIONS.remove(uuid);
        SERVER_CLOSED.remove(uuid);
        openGUI.remove(player);
    }

    /**
     * Drops all session state for a player UUID without sending packets.
     *
     * @param uuid player UUID
     */
    public static void forget(UUID uuid) {
        SESSIONS.remove(uuid);
        SERVER_CLOSED.remove(uuid);
        openGUI.keySet().removeIf(p -> p.getUniqueId().equals(uuid));
    }

    /**
     * Closes windows owned by a disabled plugin or a dead class loader.
     *
     * @param loader disabled plugin class loader
     * @param pluginName plugin name for logging
     */
    public static void closeByPlugin(ClassLoader loader, String pluginName) {
        if (loader == null || SESSIONS.isEmpty()) {
            return;
        }
        int closed = 0;
        for (Map.Entry<UUID, Session> entry : SESSIONS.entrySet()) {
            Session session = entry.getValue();
            if (session.owner != loader && !isOwnerDisabled(session)) {
                continue;
            }
            UUID uuid = entry.getKey();
            if (!SESSIONS.remove(uuid, session)) {
                continue;
            }
            closed++;
            Player player = Bukkit.getPlayer(uuid);
            if (player == null) {
                SERVER_CLOSED.remove(uuid);
                openGUI.keySet().removeIf(p -> p.getUniqueId().equals(uuid));
                continue;
            }
            closeSession(uuid, session, ((CraftPlayer) player).getHandle());
        }
        if (closed > 0) {
            LOGGER.info("[VirtualGui] Plugin disabled ({}), closed {} window(s)", pluginName, closed);
        }
    }

    /**
     * Checks whether a player currently has a virtual window with the given slot.
     *
     * @param player player to check
     * @param slot slot index
     * @return {@code true} if a virtual window is open and the slot is in range
     */
    public static boolean isOpen(Player player, int slot) {
        Session session = SESSIONS.get(player.getUniqueId());
        return session != null && slot >= 0 && slot < displaySlots(session.gui);
    }

    private static void closeSession(UUID uuid, Session session, ServerPlayer handle) {
        SESSIONS.remove(uuid, session);
        openGUI.remove(handle.getBukkitEntity());
        recordServerClosed(uuid, session.containerId);
        returnCarried(handle, session);
        handle.connection.send(new ClientboundContainerClosePacket(session.containerId));
        syncRealInventory(handle);
    }

    private static void recordServerClosed(UUID uuid, int id) {
        Deque<Integer> closed = SERVER_CLOSED.computeIfAbsent(uuid, k -> new ConcurrentLinkedDeque<>());
        if (closed.size() >= MAX_CLOSED_IDS) {
            closed.pollFirst();
        }
        closed.addLast(id);
    }

    private static boolean isOwnerDisabled(Session session) {
        if (session.owner == null) {
            return false;
        }
        if (session.ownerPlugin != null) {
            return !session.ownerPlugin.isEnabled();
        }
        for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
            if (plugin.getClass().getClassLoader() == session.owner) {
                return false;
            }
        }
        return true;
    }

    private static Plugin findPlugin(ClassLoader owner) {
        if (owner == null || owner == VirtualGuiManager.class.getClassLoader()) {
            return null;
        }
        for (Plugin plugin : Bukkit.getPluginManager().getPlugins()) {
            if (plugin.getClass().getClassLoader() == owner) {
                return plugin;
            }
        }
        return null;
    }

    private static ClassLoader ownerLoader(GUI gui) {
        ClassLoader self = VirtualGuiManager.class.getClassLoader();
        ClassLoader guiLoader = gui.getClass().getClassLoader();
        if (guiLoader != self) {
            return guiLoader;
        }
        if (gui.clickHandler != null) {
            ClassLoader loader = gui.clickHandler.getClass().getClassLoader();
            if (loader != self) {
                return loader;
            }
        }
        if (gui.items != null) {
            for (GUIItem item : gui.items) {
                if (item != null) {
                    ClassLoader loader = item.getClass().getClassLoader();
                    if (loader != self) {
                        return loader;
                    }
                }
            }
        }
        return null;
    }

    private static void syncRealInventory(ServerPlayer handle) {
        handle.connection.send(new ClientboundContainerSetContentPacket(
            handle.containerMenu.containerId, handle.containerMenu.getStateId(), handle.containerMenu.getItems(), ItemStack.EMPTY));
    }

    private static int nextId() {
        return MIN_ID + Math.floorMod(NEXT_ID.getAndIncrement(), ID_RANGE);
    }

    private static int displaySlots(GUI gui) {
        return gui.items == null ? 0 : gui.items.length;
    }

    private static void sendContent(ServerPlayer handle, Session session) {
        GUI gui = session.gui;
        int displaySlots = displaySlots(gui);
        int slots = displaySlots + 36;
        NonNullList<ItemStack> items = NonNullList.withSize(slots, ItemStack.EMPTY);
        for (int i = 0; i < displaySlots; i++) {
            GUIItem item = gui.items[i];
            if (item != null) {
                org.bukkit.inventory.ItemStack display = item.getDisplay();
                if (display != null && !display.getType().isAir()) {
                    items.set(i, CraftItemStack.asNMSCopy(display));
                }
            }
        }
        net.minecraft.world.entity.player.Inventory inv = handle.getInventory();
        for (int i = 0; i < 36; i++) {
            items.set(displaySlots + i, inv.getItem(playerInvIndex(i)));
        }
        ItemStack carried = session.carried == null || session.carried.getType().isAir()
            ? ItemStack.EMPTY : CraftItemStack.asNMSCopy(session.carried);
        session.lastResyncNanos = System.nanoTime();
        handle.connection.send(new ClientboundContainerSetContentPacket(
                session.containerId, ++session.stateId, items, carried));
    }

    private static int playerInvIndex(int offset) {
        return offset < 27 ? offset + 9 : offset - 27;
    }

    private static void returnCarried(ServerPlayer handle, Session session) {
        org.bukkit.inventory.ItemStack carried = session.carried;
        session.carried = null;
        session.gui.carried = null;
        if (carried == null || carried.getType().isAir()) {
            return;
        }
        ItemStack left = CraftItemStack.asNMSCopy(carried);
        insertPlayerInventory(handle, left);
        if (!left.isEmpty()) {
            handle.drop(left, false, false);
        }
    }

    private static void insertPlayerInventory(ServerPlayer handle, ItemStack moving) {
        net.minecraft.world.entity.player.Inventory inv = handle.getInventory();
        for (int pass = 0; pass < 2 && !moving.isEmpty(); pass++) {
            for (int i = 0; i < 36; i++) {
                ItemStack target = inv.getItem(i);
                if (target.isEmpty()) {
                    if (pass == 1) {
                        inv.setItem(i, moving.copy());
                        moving.setCount(0);
                        return;
                    }
                } else if (pass == 0 && ItemStack.isSameItemSameComponents(target, moving)
                        && target.getCount() < target.getMaxStackSize()) {
                    int n = Math.min(target.getMaxStackSize() - target.getCount(), moving.getCount());
                    target.grow(n);
                    moving.shrink(n);
                }
            }
        }
    }

    private static ClickType clickType(net.minecraft.world.inventory.ClickType type, int button) {
        return switch (type) {
            case PICKUP -> button == 1 ? ClickType.RIGHT : ClickType.LEFT;
            case QUICK_MOVE -> button == 1 ? ClickType.SHIFT_RIGHT : ClickType.SHIFT_LEFT;
            case SWAP -> ClickType.LEFT;
            case CLONE -> ClickType.MIDDLE;
            case THROW -> button == 1 ? ClickType.RIGHT : ClickType.LEFT;
            default -> ClickType.UNKNOWN;
        };
    }
}
