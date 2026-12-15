package com.mohistmc.youer.feature.blockentitylimits;

import com.mohistmc.youer.api.WorldAPI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.Bukkit;
import org.bukkit.World;

/**
 * Runtime side of the per-chunk block entity limit: keeps one immutable {@link BlockEntityLimitsTable} per world
 * and bumps a version whenever the config changes so chunks refresh lazily.
 *
 * <p>Nothing here is called from the tick path: chunks only read their own frozen flag.</p>
 *
 * @author Mgazul
 */
public final class BlockEntityLimits {

    public static volatile BlockEntityLimits INSTANCE;

    private final BlockEntityLimitsConfig config;
    private final AtomicInteger version = new AtomicInteger();
    /** Keyed by world name, never by {@link Level}: holding a level reference would pin an unloaded world. */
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
     * Re-reads the config, invalidates every cached table and rebuilds the counters of all loaded chunks.
     * O(total block entities) but only ever runs on an admin command.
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
     * Called on freeze/resume transitions only, for logging.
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
     * Iterates the fully loaded chunks of a world without allocating Bukkit chunk wrappers.
     */
    public static void forEachLoadedChunk(World world, Consumer<LevelChunk> action) {
        ServerLevel serverLevel = WorldAPI.getServerLevel(world);
        for (ChunkHolder holder : serverLevel.getChunkSource().chunkMap.visibleChunkMap.values()) {
            LevelChunk chunk = holder.getFullChunkNow();
            if (chunk != null) {
                action.accept(chunk);
            }
        }
    }
}
