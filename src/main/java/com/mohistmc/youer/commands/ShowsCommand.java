package com.mohistmc.youer.commands;

import com.mohistmc.youer.api.ItemAPI;
import com.mohistmc.youer.api.PlayerAPI;
import com.mohistmc.youer.api.WorldAPI;
import com.mohistmc.youer.api.gui.DemoGUI;
import com.mohistmc.youer.api.gui.GUIItem;
import com.mohistmc.youer.api.gui.ItemStackFactory;
import com.mohistmc.youer.feature.chunkprofile.ChunkProfiler;
import com.mohistmc.youer.util.I18n;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.craftbukkit.block.CraftBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

/**
 * @author Mgazul by MohistMC
 * @date 2023/8/1 20:00:00
 */
public class ShowsCommand extends Command {

    private final List<String> params = List.of("sound", "entitys", "blockentitys", "chunk");

    public ShowsCommand(String name) {
        super(name);
        this.description = "Youer shows commands";
        this.usageMessage = "/shows [sound|entitys|blockentitys|chunk]";
        this.setPermission("youer.command.shows");
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 1 && (sender.isOp() || testPermission(sender))) {
            for (String param : params) {
                if (param.toLowerCase().startsWith(args[0].toLowerCase())) {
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

        if (args.length == 0) {
            sender.sendMessage(ChatColor.RED + "Usage: " + usageMessage);
            return false;
        }


        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + I18n.as("error.notplayer"));
            return false;
        }

        switch (args[0].toLowerCase(Locale.ENGLISH)) {
            case "sound" -> {
                DemoGUI wh = new DemoGUI("Sounds");

                Map<String, List<Sound>> soundsByNamespace = new HashMap<>();
                for (Sound s : Sound.values()) {
                    NamespacedKey key = s.getKey();
                    soundsByNamespace.computeIfAbsent(key.getNamespace(), k -> new ArrayList<>()).add(s);
                }

                wh.setItem(47, new GUIItem(new ItemStackFactory(Material.REDSTONE)
                        .setDisplayName(I18n.as("shows.sound.stopall"))
                        .build()) {
                    @Override
                    public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                        u.stopAllSounds();
                    }
                });
                for (Map.Entry<String, List<Sound>> entry : soundsByNamespace.entrySet()) {
                    String namespace = entry.getKey();
                    List<Sound> sounds = entry.getValue();

                    wh.addItem(new GUIItem(new ItemStackFactory(Material.CHEST)
                            .setDisplayName("§b" + namespace + " §7(" + sounds.size() + ")")
                            .build()) {
                        @Override
                        public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                            openSoundCategoryGUI(u, namespace, sounds);
                        }
                    });
                }
                wh.openGUI(player);
                return true;
            }
            case "entitys" -> {
                DemoGUI wh = new DemoGUI(I18n.as("shows.entitys.title", entityCount(player)));
                renderEntityList(wh, player);
                wh.openGUI(player);
                return true;
            }
            case "blockentitys" -> {
                DemoGUI wh = new DemoGUI(I18n.as("shows.blockentitys.title", blockEntityCount(player)));
                renderBlockEntityList(wh, player);
                wh.openGUI(player);
                return true;
            }
            case "chunk" -> {
                openChunkGUI(player, WorldAPI.getServerLevel(player.getWorld()));
                return true;
            }
            default -> {
                sender.sendMessage(ChatColor.RED + "Usage: " + usageMessage);
                return false;
            }
        }
    }

    private static String chunkKey(double x, double z) {
        return ((long) x >> 4) + "," + ((long) z >> 4);
    }

    /**
     * Ranks the chunks of this world by the tick time they cost, from the per-level
     * {@link ChunkProfiler} samples: block entities + entities + the chunk tick itself.
     */
    private void openChunkGUI(Player player, ServerLevel serverLevel) {
        ChunkProfiler profiler = serverLevel.youerChunkProfiler;
        Long2LongMap data = profiler.view();
        int samples = profiler.samples();
        if (samples <= 0 || data.isEmpty()) {
            player.sendMessage(I18n.as("shows.chunk.empty"));
            return;
        }

        long total = 0L;
        for (Long2LongMap.Entry entry : data.long2LongEntrySet()) {
            total += entry.getLongValue();
        }

        List<Long2LongMap.Entry> ranked = new ArrayList<>(data.long2LongEntrySet());
        ranked.sort((a, b) -> Long.compare(b.getLongValue(), a.getLongValue()));
        int shown = Math.min(ranked.size(), 270); // the GUI pages 45 items at a time, so cap at 6 pages

        Long2IntOpenHashMap entitiesPerChunk = new Long2IntOpenHashMap();
        for (Entity entity : serverLevel.getAllEntities()) {
            if (entity == null || entity.isRemoved()) {
                continue;
            }
            long key = entity.chunkPosition().toLong();
            entitiesPerChunk.put(key, entitiesPerChunk.get(key) + 1);
        }

        DemoGUI gui = new DemoGUI(I18n.as("shows.chunk.title", serverLevel.getWorld().getName(), String.valueOf(samples)));
        for (int i = 0; i < shown; i++) {
            Long2LongMap.Entry entry = ranked.get(i);
            long key = entry.getLongKey();
            int chunkX = ChunkPos.getX(key);
            int chunkZ = ChunkPos.getZ(key);
            double avgMs = entry.getLongValue() / (double) samples / 1_000_000.0;
            double share = total > 0L ? entry.getLongValue() * 100.0 / total : 0.0;
            LevelChunk chunk = serverLevel.getChunkSource().getChunkNow(chunkX, chunkZ);
            String beans = chunk == null
                    ? "-"
                    : chunk.youer$blockEntityCount() + " (" + chunk.youer$tickingBlockEntityCount() + ")";
            String entities = String.valueOf(entitiesPerChunk.get(key));

            List<String> lore = List.of(
                    "§7====================",
                    I18n.as("shows.chunk.lore.time", String.format(Locale.ROOT, "%.3f", avgMs)),
                    I18n.as("shows.chunk.lore.share", format(share)),
                    I18n.as("shows.chunk.lore.beans", beans),
                    I18n.as("shows.chunk.lore.entities", entities),
                    "",
                    I18n.as("shows.chunk.lore.click"),
                    "§7===================="
            );

            gui.addItem(new GUIItem(new ItemStackFactory(Material.COMPARATOR)
                    .setDisplayName(I18n.as("shows.chunk.item.name", String.valueOf(i + 1), chunkX + "," + chunkZ))
                    .setLore(lore)
                    .build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                    if (type.isShiftClick() || !type.isLeftClick()) {
                        return;
                    }
                    u.teleport(u.getWorld().getHighestBlockAt(chunkX * 16 + 8, chunkZ * 16 + 8).getLocation().add(0.5, 1, 0.5));
                    u.sendMessage(I18n.as("shows.chunk.teleport.success", String.valueOf(chunkX), String.valueOf(chunkZ)));
                }
            });
        }
        gui.openGUI(player);
    }

    private void teleportToChunk(Player player, String chunkKey, int count) {
        if (chunkKey.isEmpty()) {
            player.sendMessage(I18n.as("shows.entitys.chunk.notfound"));
            return;
        }
        String[] coords = chunkKey.split(",");
        if (coords.length != 2) {
            player.sendMessage(I18n.as("shows.entitys.teleport.error"));
            return;
        }
        try {
            int chunkX = Integer.parseInt(coords[0]);
            int chunkZ = Integer.parseInt(coords[1]);
            player.teleport(player.getWorld().getHighestBlockAt(chunkX * 16 + 8, chunkZ * 16 + 8).getLocation().add(0.5, 1, 0.5));
            player.sendMessage(I18n.as("shows.entitys.teleport.success", chunkX, chunkZ, count));
        } catch (NumberFormatException e) {
            player.sendMessage(I18n.as("shows.entitys.teleport.error"));
        }
    }

    private void teleportToPosition(Player player, double x, double y, double z) {
        if (!player.getWorld().isChunkLoaded((int) x >> 4, (int) z >> 4)) {
            player.sendMessage(I18n.as("shows.detail.chunk.unloaded"));
            return;
        }
        player.teleport(new Location(player.getWorld(), x, y, z));
        player.sendMessage(I18n.as("shows.detail.teleport.success", format(x), format(y), format(z)));
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private GUIItem backItem(Consumer<Player> onBack) {
        return new GUIItem(new ItemStackFactory(Material.ARROW)
                .setDisplayName(I18n.as("shows.detail.back"))
                .build()) {
            @Override
            public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                if (!type.isShiftClick() && type.isLeftClick()) {
                    onBack.accept(u);
                }
            }
        };
    }

    private Map<EntityType<?>, List<Entity>> entityByType(Player player) {
        ServerLevel serverLevel = WorldAPI.getServerLevel(player.getWorld());
        Map<EntityType<?>, List<Entity>> entityByType = new HashMap<>();
        for (Entity entity : serverLevel.getAllEntities()) {
            entityByType.computeIfAbsent(entity.getType(), k -> new ArrayList<>()).add(entity);
        }
        return entityByType;
    }

    private Map<Material, List<BlockPos>> posByMaterial(Player player) {
        ServerLevel serverLevel = WorldAPI.getServerLevel(player.getWorld());
        Map<Material, List<BlockPos>> posByMaterial = new HashMap<>();
        for (TickingBlockEntity blockEntityTicker : new ArrayList<>(serverLevel.blockEntityTickers)) {
            BlockPos pos = blockEntityTicker.getPos();
            if (pos == null) continue;
            Block block = CraftBlock.at(serverLevel, pos);
            Material material = block.getType();
            if (material.isAir() || material.asItemType() == null) continue;
            posByMaterial.computeIfAbsent(material, k -> new ArrayList<>()).add(pos);
        }
        return posByMaterial;
    }

    private int entityCount(Player player) {
        int allSize = 0;
        for (List<Entity> value : entityByType(player).values()) {
            allSize += value.size();
        }
        return allSize;
    }

    private int blockEntityCount(Player player) {
        int allSize = 0;
        for (List<BlockPos> value : posByMaterial(player).values()) {
            allSize += value.size();
        }
        return allSize;
    }

    private void renderEntityList(DemoGUI gui, Player player) {
        gui.clearItems();
        gui.setPage(0);
        gui.setBottomItem(47, new GUIItem(new ItemStackFactory(Material.GRAY_STAINED_GLASS_PANE).hideTooltip().build()));

        List<Map.Entry<EntityType<?>, List<Entity>>> infoIds = new ArrayList<>(entityByType(player).entrySet());
        infoIds.sort((o1, o2) -> Integer.compare(o2.getValue().size(), o1.getValue().size()));
        for (Map.Entry<EntityType<?>, List<Entity>> s : infoIds) {
            EntityType<?> entityType = s.getKey();
            List<Entity> entities = s.getValue();

            String topChunk = "";
            int maxCount = 0;
            Map<String, Integer> chunkCount = new HashMap<>();
            for (Entity entity : entities) {
                String chunkKey = chunkKey(entity.getX(), entity.getZ());
                int count = chunkCount.merge(chunkKey, 1, Integer::sum);
                if (count > maxCount) {
                    maxCount = count;
                    topChunk = chunkKey;
                }
            }
            final String finalTopChunk = topChunk;
            final int finalMaxCount = maxCount;

            gui.addItem(new GUIItem(new ItemStackFactory(ItemAPI.getEggMaterial(entityType))
                                   .setLore(List.of(
                                           "§7====================",
                                           I18n.as("shows.entitys.item.name", entities.size()),
                                           I18n.as("shows.entitys.item.entity", EntityType.getKey(entityType)),
                                           I18n.as("shows.entitys.item.chunk", topChunk, maxCount),
                                           "",
                                           I18n.as("shows.entitys.item.click"),
                                           I18n.as("shows.entitys.item.click.right"),
                                           "§7===================="
                                   ))
                                   .build()) {
                               @Override
                               public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                                   if (type.isShiftClick()) {
                                       return;
                                   }
                                   if (type.isRightClick()) {
                                       renderEntityDetail(gui, entityType, entities);
                                       return;
                                   }
                                   if (type.isLeftClick()) {
                                       teleportToChunk(u, finalTopChunk, finalMaxCount);
                                   }
                               }
                           }
            );
        }
        gui.getGUI();
    }

    private void renderBlockEntityList(DemoGUI gui, Player player) {
        gui.clearItems();
        gui.setPage(0);
        gui.setBottomItem(47, new GUIItem(new ItemStackFactory(Material.GRAY_STAINED_GLASS_PANE).hideTooltip().build()));

        List<Map.Entry<Material, List<BlockPos>>> infoIds = new ArrayList<>(posByMaterial(player).entrySet());
        infoIds.sort((o1, o2) -> Integer.compare(o2.getValue().size(), o1.getValue().size()));
        for (Map.Entry<Material, List<BlockPos>> s : infoIds) {
            Material material = s.getKey();
            List<BlockPos> positions = s.getValue();

            String topChunk = "";
            int maxCount = 0;
            Map<String, Integer> chunkCount = new HashMap<>();
            for (BlockPos pos : positions) {
                String chunkKey = chunkKey(pos.getX(), pos.getZ());
                int count = chunkCount.merge(chunkKey, 1, Integer::sum);
                if (count > maxCount) {
                    maxCount = count;
                    topChunk = chunkKey;
                }
            }
            final String finalTopChunk = topChunk;
            final int finalMaxCount = maxCount;

            gui.addItem(new GUIItem(new ItemStackFactory(material)
                                   .setLore(List.of(
                                           "§7====================",
                                           I18n.as("shows.entitys.item.name", positions.size()),
                                           I18n.as("shows.blockentitys.item.entity", material),
                                           I18n.as("shows.entitys.item.chunk", topChunk, maxCount),
                                           "",
                                           I18n.as("shows.entitys.item.click"),
                                           I18n.as("shows.entitys.item.click.right"),
                                           "§7===================="
                                   ))
                                   .build()) {
                               @Override
                               public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                                   if (type.isShiftClick()) {
                                       return;
                                   }
                                   if (type.isRightClick()) {
                                       renderBlockEntityDetail(gui, material, positions);
                                       return;
                                   }
                                   if (type.isLeftClick()) {
                                       teleportToChunk(u, finalTopChunk, finalMaxCount);
                                   }
                               }
                           }
            );
        }
        gui.getGUI();
    }

    private void renderEntityDetail(DemoGUI gui, EntityType<?> entityType, List<Entity> entities) {
        List<Entity> sorted = new ArrayList<>(entities);
        sorted.sort(Comparator.<Entity>comparingDouble(Entity::getX)
                .thenComparingDouble(Entity::getY)
                .thenComparingDouble(Entity::getZ));

        gui.clearItems();
        gui.setPage(0);
        gui.setItem(47, backItem(u -> renderEntityList(gui, u)));

        for (Entity entity : sorted) {
            List<String> lore = new ArrayList<>();
            lore.add("§7====================");
            lore.add(I18n.as("shows.entitys.item.entity", EntityType.getKey(entityType)));
            lore.add(I18n.as("shows.entitys.detail.item.name", entity.getName().getString()));
            lore.add(I18n.as("shows.entitys.detail.item.pos", format(entity.getX()), format(entity.getY()), format(entity.getZ())));
            lore.add(I18n.as("shows.entitys.detail.item.chunk", chunkKey(entity.getX(), entity.getZ())));
            lore.add(I18n.as("shows.entitys.detail.item.uuid", entity.getUUID()));
            if (entity instanceof LivingEntity living) {
                lore.add(I18n.as("shows.entitys.detail.item.health", format(living.getHealth()), format(living.getMaxHealth())));
            }
            lore.add(I18n.as("shows.entitys.detail.item.alive", entity.isAlive(), !entity.isRemoved()));
            lore.add("");
            lore.add(I18n.as("shows.entitys.detail.item.click"));
            lore.add("§7====================");

            double x = entity.getX();
            double y = entity.getY();
            double z = entity.getZ();
            gui.addItem(new GUIItem(new ItemStackFactory(ItemAPI.getEggMaterial(entityType)).setLore(lore).build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                    if (!type.isShiftClick() && type.isLeftClick()) {
                        teleportToPosition(u, x, y, z);
                    }
                }
            });
        }
        gui.getGUI();
    }

    private void renderBlockEntityDetail(DemoGUI gui, Material material, List<BlockPos> positions) {
        List<BlockPos> sorted = new ArrayList<>(positions);
        sorted.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getY)
                .thenComparingInt(BlockPos::getZ));

        gui.clearItems();
        gui.setPage(0);
        gui.setItem(47, backItem(u -> renderBlockEntityList(gui, u)));

        for (BlockPos pos : sorted) {
            List<String> lore = new ArrayList<>();
            lore.add("§7====================");
            lore.add(I18n.as("shows.blockentitys.item.entity", material));
            lore.add(I18n.as("shows.blockentitys.detail.item.pos", pos.getX(), pos.getY(), pos.getZ()));
            lore.add(I18n.as("shows.entitys.detail.item.chunk", chunkKey(pos.getX(), pos.getZ())));
            lore.add("");
            lore.add(I18n.as("shows.entitys.detail.item.click"));
            lore.add("§7====================");

            gui.addItem(new GUIItem(new ItemStackFactory(material).setLore(lore).build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                    if (!type.isShiftClick() && type.isLeftClick()) {
                        teleportToPosition(u, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
                    }
                }
            });
        }
        gui.getGUI();
    }

    private void openSoundCategoryGUI(Player player, String namespace, List<Sound> sounds) {
        DemoGUI categoryGUI = new DemoGUI(namespace + " Sounds");

        categoryGUI.setItem(47, new GUIItem(new ItemStackFactory(Material.ARROW)
                .setDisplayName("§cBack")
                .build()) {
            @Override
            public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                execute(u, "shows", new String[]{"sound"});
            }
        });

        for (Sound s : sounds) {
            String soundId = s.getKey().toString();
            categoryGUI.addItem(new GUIItem(new ItemStackFactory(Material.NOTE_BLOCK)
                    .setDisplayName(s.name())
                    .setLore(List.of(
                            "§7" + soundId,
                            I18n.as("shows.sound.click.left"),
                            I18n.as("shows.sound.click.right")
                    ))
                    .build()) {
                @Override
                public void ClickAction(ClickType type, Player u, ItemStack itemStack) {
                    if (type.isRightClick()) {
                        PlayerAPI.sendMessageByCopy(u, I18n.as("shows.sound.copy"), soundId);
                    } else if (type.isLeftClick()) {
                        u.playSound(u.getLocation(), s, 1f, 1.0f);
                    }
                }
            });
        }

        categoryGUI.openGUI(player);
    }
}
