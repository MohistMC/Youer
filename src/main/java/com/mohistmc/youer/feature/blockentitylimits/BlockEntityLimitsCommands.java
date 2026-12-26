package com.mohistmc.youer.feature.blockentitylimits;

import com.mohistmc.youer.api.ColorAPI;
import com.mohistmc.youer.api.ItemAPI;
import com.mohistmc.youer.api.WorldAPI;
import com.mohistmc.youer.api.gui.DemoGUI;
import com.mohistmc.youer.api.gui.GUIItem;
import com.mohistmc.youer.api.gui.ItemStackFactory;
import com.mohistmc.youer.api.gui.VirtualGuiManager;
import com.mohistmc.youer.util.I18n;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * {@code /belimits} (alias {@code /blockentitylimits}) command and GUI.
 */
public class BlockEntityLimitsCommands extends Command {

    private static final List<String> PARAMS = List.of("set", "reload", "check");
    private static final Map<BlockEntityType<?>, Material> ICONS = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingDelete> PENDING_DELETE = new ConcurrentHashMap<>();
    private static final long DELETE_CONFIRM_MS = 10_000L;
    private static final int HIGHLIGHT_MAX_BLOCKS = 200;
    private static final int HIGHLIGHT_BURSTS = 10;
    private static final long HIGHLIGHT_INTERVAL_MS = 500L;
    private static final ScheduledExecutorService HIGHLIGHT_SCHEDULER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "BlockEntityLimits-Highlight");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<UUID, List<ScheduledFuture<?>>> HIGHLIGHT_TASKS = new ConcurrentHashMap<>();

    private static final class PendingDelete {
        final String worldName;
        final String typeName;
        final long expiresAt;

        PendingDelete(String worldName, String typeName, long expiresAt) {
            this.worldName = worldName;
            this.typeName = typeName;
            this.expiresAt = expiresAt;
        }

        boolean matches(String worldName, String typeName, long now) {
            return this.worldName.equals(worldName) && this.typeName.equals(typeName) && now < this.expiresAt;
        }
    }

    public BlockEntityLimitsCommands(String name) {
        super(name);
        this.description = "Youer block entity per-chunk limits";
        this.usageMessage = I18n.as("blockentitylimits.help");
        this.setAliases(List.of("blockentitylimits"));
    }

    private static boolean canManage(CommandSender sender) {
        return !(sender instanceof Player) || sender.isOp() || sender.hasPermission("youer.command.blockentitylimits");
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 1) {
            boolean manage = canManage(sender);
            for (String param : PARAMS) {
                if ((manage || param.equals("check")) && param.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    list.add(param);
                }
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("set") && canManage(sender)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (World candidate : Bukkit.getWorlds()) {
                String name = candidate.getName();
                if (name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    list.add(name);
                }
            }
        }
        return list;
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        BlockEntityLimits limits = BlockEntityLimits.INSTANCE;
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!canManage(sender)) {
                return false;
            }
            if (limits == null) {
                sender.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.unavailable"));
                return false;
            }
            limits.reload();
            sender.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.reload.success"));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + I18n.as("error.notplayer"));
            return false;
        }
        if (limits == null) {
            player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.unavailable"));
            return false;
        }
        World world = player.getWorld();
        if (args.length == 0) {
            if (!canManage(player)) {
                return false;
            }
            PENDING_DELETE.remove(player.getUniqueId());
            openGui(player, world, limits);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "set": {
                if (!canManage(player)) {
                    return false;
                }
                if (args.length < 2 || args.length > 3) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.set.usage"));
                    return false;
                }
                String targetWorldName = null;
                int limit;
                if (args.length == 2) {
                    limit = parseInt(player, args[1]);
                } else {
                    Integer firstNumber = null;
                    try {
                        firstNumber = Integer.parseInt(args[1]);
                    } catch (NumberFormatException ignored) {
                    }
                    if (firstNumber != null) {
                        limit = parseInt(player, args[1]);
                        targetWorldName = args[2];
                    } else {
                        targetWorldName = args[1];
                        limit = parseInt(player, args[2]);
                    }
                }
                if (limit < 0) {
                    return false;
                }
                if (targetWorldName != null) {
                    World targetWorld = Bukkit.getWorld(targetWorldName);
                    if (targetWorld == null) {
                        for (World candidate : Bukkit.getWorlds()) {
                            if (candidate.getName().equalsIgnoreCase(targetWorldName)) {
                                targetWorld = candidate;
                                break;
                            }
                        }
                    }
                    if (targetWorld == null) {
                        player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.set.noworld").formatted(targetWorldName));
                        return false;
                    }
                    targetWorldName = targetWorld.getName();
                }
                BlockEntityType<?> type = heldBlockEntityType(player);
                if (type == null) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.set.noitem"));
                    return false;
                }
                String typeName = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString();
                if (targetWorldName == null) {
                    limits.config().setGlobalLimit(typeName, limit);
                    player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.set.global.success").formatted(typeName, limit));
                } else {
                    limits.config().setLimit(targetWorldName, typeName, limit);
                    player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.set.success").formatted(typeName, targetWorldName, limit));
                }
                return true;
            }
            case "check": {
                checkCurrentChunk(player, world, limits);
                return true;
            }
            default:
                for (String line : this.usageMessage.split("\n")) {
                    player.sendMessage(line);
                }
                return false;
        }
    }

    private void checkCurrentChunk(Player player, World world, BlockEntityLimits limits) {
        BlockEntityLimitsTable table = limits.table(world.getName());
        if (table.isEmpty()) {
            player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.no.limit"));
            return;
        }
        int chunkX = player.getLocation().getBlockX() >> 4;
        int chunkZ = player.getLocation().getBlockZ() >> 4;
        LevelChunk chunk = WorldAPI.getServerLevel(world).getChunkSource().getChunkAtIfLoadedImmediately(chunkX, chunkZ);
        if (chunk == null) {
            player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.check.nochunk"));
            return;
        }
        player.sendMessage(ChatColor.GOLD + I18n.as("blockentitylimits.check.header").formatted(chunkX, chunkZ));
        boolean found = false;
        Set<BlockEntityType<?>> overLimitTypes = new HashSet<>();
        for (int i = 0; i < table.size(); i++) {
            int count = chunk.youer$countBlockEntityType(table.typeAt(i));
            if (count <= table.limitAt(i)) {
                continue;
            }
            found = true;
            overLimitTypes.add(table.typeAt(i));
            String entry = I18n.as("blockentitylimits.check.entry");
            int placeholder = entry.indexOf("%s");
            String prefix = placeholder > 0 ? entry.substring(0, placeholder) : "";
            String suffix = String.format(entry.substring(placeholder + 2), count, table.limitAt(i));
            Component typeName = Component.text(table.nameAt(i), NamedTextColor.YELLOW)
                    .hoverEvent(new ItemStack(iconOf(table.typeAt(i))).asHoverEvent());
            player.sendMessage(ColorAPI.adventure(prefix).append(typeName).append(ColorAPI.adventure(suffix)));
        }
        if (!found) {
            player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.check.none"));
        } else {
            highlightBlocks(player, world, chunk, overLimitTypes);
        }
        if (chunk.youer$isBlockEntityTickFrozen()) {
            player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.check.frozen"));
        }
    }

    private static void highlightBlocks(Player player, World world, LevelChunk chunk, Set<BlockEntityType<?>> types) {
        List<BlockPos> positions = new ArrayList<>();
        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            if (!types.contains(blockEntity.getType())) {
                continue;
            }
            positions.add(blockEntity.getBlockPos());
            if (positions.size() >= HIGHLIGHT_MAX_BLOCKS) {
                break;
            }
        }
        if (positions.isEmpty()) {
            return;
        }
        UUID playerId = player.getUniqueId();
        List<ScheduledFuture<?>> previous = HIGHLIGHT_TASKS.remove(playerId);
        if (previous != null) {
            for (ScheduledFuture<?> future : previous) {
                future.cancel(false);
            }
        }
        List<ScheduledFuture<?>> tasks = new ArrayList<>(HIGHLIGHT_BURSTS);
        HIGHLIGHT_TASKS.put(playerId, tasks);
        for (int burst = 0; burst < HIGHLIGHT_BURSTS; burst++) {
            final int currentBurst = burst;
            tasks.add(HIGHLIGHT_SCHEDULER.schedule(() -> {
                MinecraftServer server = MinecraftServer.getServer();
                if (server == null || server.hasStopped() || !player.isOnline()) {
                    HIGHLIGHT_TASKS.remove(playerId, tasks);
                    return;
                }
                server.execute(() -> {
                    try {
                        if (!player.isOnline() || !player.getWorld().equals(world)) {
                            return;
                        }
                        for (BlockPos pos : positions) {
                            player.spawnParticle(Particle.GLOW,
                                    pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                                    1, 0.2D, 0.2D, 0.2D, 0.0D);
                        }
                    } finally {
                        if (currentBurst == HIGHLIGHT_BURSTS - 1) {
                            HIGHLIGHT_TASKS.remove(playerId, tasks);
                        }
                    }
                });
            }, burst * HIGHLIGHT_INTERVAL_MS, TimeUnit.MILLISECONDS));
        }
    }

    private int parseInt(Player player, String input) {
        try {
            int limit = Integer.parseInt(input);
            if (limit < 0) {
                player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.invalidnumber"));
                return -1;
            }
            return limit;
        } catch (NumberFormatException e) {
            player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.invalidnumber"));
            return -1;
        }
    }

    /**
     * Resolves the block entity type of the held block, preferring its own factory for multi-type blocks.
     */
    private static BlockEntityType<?> heldBlockEntityType(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item == null || item.getType().isAir()) {
            return null;
        }
        net.minecraft.world.item.ItemStack nmsItem = ItemAPI.toNMSItem(item);
        if (!(nmsItem.getItem() instanceof BlockItem blockItem)) {
            return null;
        }
        Block block = blockItem.getBlock();
        BlockState state = block.defaultBlockState();
        if (block instanceof EntityBlock entityBlock) {
            try {
                BlockEntity blockEntity = entityBlock.newBlockEntity(BlockPos.ZERO, state);
                if (blockEntity != null) {
                    return blockEntity.getType();
                }
            } catch (Throwable ignored) {
                // fall back to registry scan
            }
        }
        for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            if (type.isValid(state)) {
                return type;
            }
        }
        return null;
    }



    /**
     * Right click arms a 10s confirmation; second click removes the limit.
     */
    private void handleGuiDelete(Player player, World world, BlockEntityLimits limits, String typeName) {
        UUID key = player.getUniqueId();
        long now = System.currentTimeMillis();
        PendingDelete pending = PENDING_DELETE.get(key);
        if (pending != null && pending.matches(world.getName(), typeName, now)) {
            PENDING_DELETE.remove(key);
            Map<String, Integer> configured = limits.config().getLimits(world.getName());
            String configuredKey = null;
            for (String k : configured.keySet()) {
                if (k.equalsIgnoreCase(typeName)) {
                    configuredKey = k;
                    break;
                }
            }
            if (configuredKey == null) {
                player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.remove.unknown").formatted(typeName));
                openGui(player, world, limits);
            } else {
                limits.config().removeLimit(world.getName(), configuredKey);
                player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.remove.success").formatted(typeName, world.getName()));
                if (limits.table(world.getName()).isEmpty()) {
                    VirtualGuiManager.close(player); // nothing left to show
                } else {
                    openGui(player, world, limits);
                }
            }
            return;
        }
        PENDING_DELETE.put(key, new PendingDelete(world.getName(), typeName, now + DELETE_CONFIRM_MS));
        player.sendMessage(ChatColor.YELLOW + I18n.as("blockentitylimits.gui.delete.confirm").formatted(typeName));
        openGui(player, world, limits);
    }

    private void openGui(Player player, World world, BlockEntityLimits limits) {
        BlockEntityLimitsTable table = limits.table(world.getName());
        if (table.isEmpty()) {
            player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.no.limit"));
            return;
        }
        int size = table.size();
        int[] totals = new int[size];
        int[] peaks = new int[size];
        int[][] peakPos = new int[size][];
        int[] frozenChunks = new int[size];
        int[] loadedChunks = new int[1];

        BlockEntityLimits.forEachLoadedChunk(world, chunk -> {
            loadedChunks[0]++;
            boolean frozen = chunk.youer$isBlockEntityTickFrozen();
            for (int i = 0; i < size; i++) {
                int count = chunk.youer$countBlockEntityType(table.typeAt(i));
                if (count <= 0) {
                    continue;
                }
                totals[i] += count;
                if (frozen) {
                    frozenChunks[i]++;
                }
                if (count > peaks[i]) {
                    peaks[i] = count;
                    peakPos[i] = new int[]{chunk.getPos().x, chunk.getPos().z};
                }
            }
        });

        DemoGUI gui = new DemoGUI(I18n.as("blockentitylimits.gui.title").formatted(world.getName()));
        long now = System.currentTimeMillis();
        PendingDelete pending = PENDING_DELETE.get(player.getUniqueId());
        for (int i = 0; i < size; i++) {
            final int count = totals[i];
            final int peak = peaks[i];
            final int[] chunk = peakPos[i];
            final String typeName = table.nameAt(i);
            final boolean armed = pending != null && pending.matches(world.getName(), typeName, now);

            List<String> lore = new ArrayList<>();
            lore.add("§7====================");
            lore.add(I18n.as("blockentitylimits.gui.limit").formatted(table.limitAt(i)));
            lore.add(I18n.as("blockentitylimits.gui.total").formatted(count));
            lore.add(I18n.as("blockentitylimits.gui.topchunk")
                    .formatted(chunk == null ? I18n.as("blockentitylimits.gui.unknown") : chunk[0] + "," + chunk[1], peak));
            lore.add(I18n.as("blockentitylimits.gui.chunks").formatted(frozenChunks[i], loadedChunks[0]));
            lore.add("");
            lore.add(I18n.as("blockentitylimits.gui.tip"));
            lore.add(armed ? I18n.as("blockentitylimits.gui.delete.armed")
                    : I18n.as("blockentitylimits.gui.delete.hint"));
            lore.add("§7====================");

            gui.addItem(new GUIItem(new ItemStackFactory(iconOf(table.typeAt(i)))
                    .setLore(lore)
                    .build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                    if (type.isRightClick()) {
                        handleGuiDelete(u, u.getWorld(), limits, typeName);
                        return;
                    }
                    if (chunk == null || !type.isLeftClick()) {
                        return;
                    }
                    Location location = u.getWorld().getHighestBlockAt(chunk[0] * 16 + 8, chunk[1] * 16 + 8)
                            .getLocation().add(0.5, 1, 0.5);
                    u.teleport(location);
                    u.sendMessage(I18n.as("blockentitylimits.gui.teleported").formatted(chunk[0], chunk[1], peak));
                }
            });
        }
        gui.openGUI(player);
    }

    /**
     * Returns a cached block item icon for the type.
     */
    private static Material iconOf(BlockEntityType<?> type) {
        Material cached = ICONS.get(type);
        if (cached != null) {
            return cached;
        }
        Material icon = Material.CHEST;
        for (Block block : BuiltInRegistries.BLOCK) {
            BlockState state = block.defaultBlockState();
            if (!state.hasBlockEntity() || !type.isValid(state)) {
                continue;
            }
            Material material = block.asItem().getDefaultInstance().asBukkitCopy().getType();
            if (material.isAir()) {
                continue;
            }
            icon = material;
            break;
        }
        ICONS.put(type, icon);
        return icon;
    }
}
