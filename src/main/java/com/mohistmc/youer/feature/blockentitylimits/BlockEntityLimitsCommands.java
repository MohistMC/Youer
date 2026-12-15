package com.mohistmc.youer.feature.blockentitylimits;

import com.mohistmc.youer.api.ItemAPI;
import com.mohistmc.youer.api.gui.DemoGUI;
import com.mohistmc.youer.api.gui.GUIItem;
import com.mohistmc.youer.api.gui.ItemStackFactory;
import com.mohistmc.youer.util.I18n;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * {@code /blockentitylimits} (alias {@code /belimits}) - manage the per-chunk block entity limits.
 *
 * <p>No arguments opens a GUI of the current world's limits, the same interaction style as
 * {@code /shows blockentitys} and {@code /entitylimits}.</p>
 *
 * @author Mgazul
 */
public class BlockEntityLimitsCommands extends Command {

    private static final List<String> PARAMS = List.of("add", "set", "remove", "reload");
    private static final Map<BlockEntityType<?>, Material> ICONS = new ConcurrentHashMap<>();

    public BlockEntityLimitsCommands(String name) {
        super(name);
        this.description = "Youer block entity per-chunk limits";
        this.usageMessage = "/blockentitylimits [add|set|remove|reload]";
        this.setPermission("youer.command.blockentitylimits");
        this.setAliases(List.of("belimits"));
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 1 && (sender.isOp() || testPermission(sender))) {
            for (String param : PARAMS) {
                if (param.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    list.add(param);
                }
            }
        }
        return list;
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        if (!testPermission(sender)) {
            return false;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + I18n.as("error.notplayer"));
            return false;
        }
        BlockEntityLimits limits = BlockEntityLimits.INSTANCE;
        if (limits == null) {
            player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.unavailable"));
            return false;
        }
        World world = player.getWorld();
        if (args.length == 0) {
            openGui(player, world, limits);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add": {
                if (!sender.isOp()) {
                    return false;
                }
                if (args.length < 2) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.add.usage"));
                    return false;
                }
                int limit = parseInt(player, args[1]);
                if (limit < 0) {
                    return false;
                }
                BlockEntityType<?> type = heldBlockEntityType(player);
                if (type == null) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.add.noitem"));
                    return false;
                }
                String typeName = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString();
                limits.config().setLimit(world.getName(), typeName, limit); // reloads the runtime and all loaded chunks
                player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.add.success").formatted(typeName, world.getName(), limit));
                return true;
            }
            case "set": {
                if (!sender.isOp()) {
                    return false;
                }
                if (args.length < 3) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.set.usage"));
                    return false;
                }
                BlockEntityType<?> type = parseType(args[1]);
                if (type == null) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.set.unknown").formatted(args[1]));
                    return false;
                }
                int limit = parseInt(player, args[2]);
                if (limit < 0) {
                    return false;
                }
                String typeName = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString();
                limits.config().setLimit(world.getName(), typeName, limit);
                player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.set.success").formatted(typeName, world.getName(), limit));
                return true;
            }
            case "remove": {
                if (!sender.isOp()) {
                    return false;
                }
                if (args.length < 2) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.remove.usage"));
                    return false;
                }
                BlockEntityType<?> type = parseType(args[1]);
                if (type == null) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.set.unknown").formatted(args[1]));
                    return false;
                }
                String typeName = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString();
                Map<String, Integer> configured = limits.config().getLimits(world.getName());
                String configuredKey = null;
                for (String key : configured.keySet()) {
                    if (key.equalsIgnoreCase(typeName)) {
                        configuredKey = key;
                        break;
                    }
                }
                if (configuredKey == null) {
                    player.sendMessage(ChatColor.RED + I18n.as("blockentitylimits.remove.unknown").formatted(typeName));
                    return false;
                }
                limits.config().removeLimit(world.getName(), configuredKey);
                player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.remove.success").formatted(typeName, world.getName()));
                return true;
            }
            case "reload": {
                if (!sender.isOp()) {
                    return false;
                }
                limits.reload();
                player.sendMessage(ChatColor.GREEN + I18n.as("blockentitylimits.reload.success"));
                return true;
            }
            default:
                player.sendMessage(ChatColor.RED + "Usage: " + this.usageMessage);
                return false;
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
     * Resolves the block entity type of the block the player holds, preferring the block's own factory so
     * multi-type blocks (signs, beds) resolve to what would actually be placed.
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
                // fall through to the registry scan
            }
        }
        for (BlockEntityType<?> type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            if (type.isValid(state)) {
                return type;
            }
        }
        return null;
    }

    private static BlockEntityType<?> parseType(String name) {
        ResourceLocation key = ResourceLocation.tryParse(name.toLowerCase(Locale.ROOT));
        return key == null ? null : BuiltInRegistries.BLOCK_ENTITY_TYPE.get(key);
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
        for (int i = 0; i < size; i++) {
            final int count = totals[i];
            final int peak = peaks[i];
            final int[] chunk = peakPos[i];

            List<String> lore = new ArrayList<>();
            lore.add("§7====================");
            lore.add(I18n.as("blockentitylimits.gui.limit").formatted(table.limitAt(i)));
            lore.add(I18n.as("blockentitylimits.gui.total").formatted(count));
            lore.add(I18n.as("blockentitylimits.gui.topchunk")
                    .formatted(chunk == null ? I18n.as("blockentitylimits.gui.unknown") : chunk[0] + "," + chunk[1], peak));
            lore.add(I18n.as("blockentitylimits.gui.chunks").formatted(frozenChunks[i], loadedChunks[0]));
            lore.add("");
            lore.add(I18n.as("blockentitylimits.gui.tip"));
            lore.add("§7====================");

            gui.addItem(new GUIItem(new ItemStackFactory(iconOf(table.typeAt(i)))
                    .setDisplayName("§b" + table.nameAt(i))
                    .setLore(lore)
                    .build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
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
     * @return a block item that renders this block entity type, cached because the lookup scans the block registry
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
