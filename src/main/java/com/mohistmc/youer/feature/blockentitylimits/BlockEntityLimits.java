package com.mohistmc.youer.feature.blockentitylimits;

import com.mohistmc.youer.api.WorldAPI;
import com.mohistmc.youer.util.I18n;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.Bukkit;
import org.bukkit.World;

/**
 * Runtime for per-chunk block entity limits.
 */
public final class BlockEntityLimits {

    public static volatile BlockEntityLimits INSTANCE;

    private final BlockEntityLimitsConfig config;
    private final AtomicInteger version = new AtomicInteger();
    private final Map<String, BlockEntityLimitsTable> tables = new ConcurrentHashMap<>();

    private BlockEntityLimits(BlockEntityLimitsConfig config) {
        this.config = config;
    }

    public static void init(BlockEntityLimitsConfig config) {
        INSTANCE = new BlockEntityLimits(config);
    }

    public BlockEntityLimitsConfig config() {
        return this.config;
    }

    public int version() {
        return this.version.get();
    }

    public BlockEntityLimitsTable table(Level level) {
        World world = level.getWorld();
        if (world == null) {
            return BlockEntityLimitsTable.EMPTY;
        }
        return this.table(world.getName());
    }

    public BlockEntityLimitsTable table(String worldName) {
        BlockEntityLimitsTable table = this.tables.get(worldName);
        if (table == null) {
            table = build(worldName);
            this.tables.put(worldName, table);
        }
        return table;
    }

    private BlockEntityLimitsTable build(String worldName) {
        Map<String, Integer> configured = this.config.getLimits(worldName);
        if (configured.isEmpty()) {
            return BlockEntityLimitsTable.EMPTY;
        }
        List<BlockEntityType<?>> types = new ArrayList<>(configured.size());
        List<String> names = new ArrayList<>(configured.size());
        List<Integer> limits = new ArrayList<>(configured.size());
        for (Map.Entry<String, Integer> entry : configured.entrySet()) {
            String name = entry.getKey().toLowerCase(Locale.ROOT);
            ResourceLocation key = ResourceLocation.tryParse(name);
            BlockEntityType<?> type = key == null ? null : BuiltInRegistries.BLOCK_ENTITY_TYPE.get(key);
            if (type == null) {
                Bukkit.getLogger().warning("[Youer] blockentitylimits.yml: unknown block entity type '" + entry.getKey() + "' (world " + worldName + ")");
                continue;
            }
            types.add(type);
            names.add(name);
            limits.add(entry.getValue());
        }
        if (types.isEmpty()) {
            return BlockEntityLimitsTable.EMPTY;
        }
        return BlockEntityLimitsTable.of(types, names, limits, this.config.hysteresis());
    }

    /**
     * Reloads config and rebuilds counts for all loaded chunks.
     */
    public void reload() {
        this.config.reloadConfig();
        this.version.incrementAndGet();
        this.tables.clear();
        for (World world : Bukkit.getWorlds()) {
            forEachLoadedChunk(world, LevelChunk::youer$rebuildBlockEntityCounts);
        }
    }

    /**
     * Logs freeze/resume transitions.
     */
    public void onChunkStateChanged(Level level, ChunkPos pos, boolean frozen) {
        if (!this.config.log()) {
            return;
        }
        World world = level.getWorld();
        String worldName = world == null ? "?" : world.getName();
        Bukkit.getLogger().info("[Youer] block entity tick " + (frozen ? "frozen" : "resumed")
                + " @ " + worldName + " " + pos.x + "," + pos.z);
    }

    /**
     * Returns true if placing the block would exceed the per-chunk limit. Ops bypass this check.
     */
    public static boolean denyPlacement(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state) {
        BlockEntityLimits limits = INSTANCE;
        if (limits == null || !limits.config.preventPlace() || !state.hasBlockEntity() || player.getBukkitEntity().isOp()) {
            return false;
        }
        BlockEntityLimitsTable table = limits.table(level);
        if (table.isEmpty()) {
            return false;
        }
        BlockEntity existing = level.getBlockEntity(pos);
        for (int i = 0, size = table.size(); i < size; i++) {
            BlockEntityType<?> type = table.typeAt(i);
            if (!type.isValid(state)) {
                continue;
            }
            // Replacing the same type keeps the count unchanged.
            if (existing != null && existing.getType() == type) {
                continue;
            }
            LevelChunk chunk = level.getChunkAt(pos);
            int count = chunk.youer$countBlockEntityType(type);
            int limit = table.limitAt(i);
            if (count >= limit) {
                player.getBukkitEntity().sendMessage(
                        I18n.as("blockentitylimits.place.denied", table.nameAt(i), limit));
                return true;
            }
        }
        return false;
    }

    /**
     * Runs action for every fully loaded chunk of a world.
     */
    public static void forEachLoadedChunk(World world, Consumer<LevelChunk> action) {
        ServerLevel serverLevel = WorldAPI.getServerLevel(world);
        for (ChunkHolder holder : serverLevel.getChunkSource().chunkMap.updatingChunkMap.values()) {
            LevelChunk chunk = holder.getFullChunkNow();
            if (chunk != null) {
                action.accept(chunk);
            }
        }
    }
}
