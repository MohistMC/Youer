package com.mohistmc.youer.feature.blockentitylimits;

import com.mohistmc.youer.feature.config.YouerPluginConfig;
import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Config for {@code youer-config/blockentitylimits.yml}.
 */
public class BlockEntityLimitsConfig extends YouerPluginConfig {

    private static final List<String> HEADER = List.of(
            "Youer - Block Entity Per-Chunk Limits",
            "",
            "When the number of a monitored block entity type inside one chunk exceeds",
            "its limit, every block entity of that chunk stops ticking.",
            "Saves, block updates, container interaction and redstone keep working normally.",
            "",
            "global:",
            "  <type>: <limit>        Global limits applied to all worlds.",
            "world:",
            "  <world name>:",
            "    <type>: <limit>      Overrides 'global' for that world (other types inherit global).",
            "hysteresis: 0            Ticking resumes only after the count drops to",
            "                         limit - hysteresis. 0 resumes immediately.",
            "log: false               Log freeze / resume transitions to the console.",
            "prevent_place: true      Block placing a block when its block entity type",
            "                         has reached the per-chunk limit; player is warned.",
            "",
            "<type> is the block entity type id, e.g. minecraft:hopper, minecraft:furnace.",
            "",
            "Example (uncomment to use):",
            "",
            "global:",
            "  minecraft:hopper: 64",
            "  minecraft:furnace: 32",
            "world:",
            "  world:",
            "    minecraft:hopper: 128"
    );

    public static BlockEntityLimitsConfig INSTANCE;

    private volatile Map<String, Integer> defaultLimits = Map.of();
    private volatile Map<String, Map<String, Integer>> worldLimits = Map.of();
    private volatile int hysteresis;
    private volatile boolean log;
    private volatile boolean preventPlace;

    public BlockEntityLimitsConfig(File file) {
        super(file);
        if (this.yaml.getKeys(false).isEmpty()) {
            this.yaml.options().setHeader(HEADER);
            save();
        } else if (hasLegacyHeader()) {
            // Refresh the old bilingual header once
            this.yaml.options().setHeader(HEADER);
            save();
        }
        parse(YamlConfiguration.loadConfiguration(this.config));
    }

    private boolean hasLegacyHeader() {
        List<String> header = this.yaml.options().getHeader();
        if (header == null) {
            return false;
        }
        for (String line : header) {
            if (line != null && line.contains("方块实体每区块数量上限")) {
                return true;
            }
        }
        return false;
    }

    public static void init() {
        INSTANCE = new BlockEntityLimitsConfig(new File(CONFIG_FILE, "blockentitylimits.yml"));
        BlockEntityLimits.init(INSTANCE);
    }

    /**
     * Returns global limits merged with world-specific overrides.
     */
    public Map<String, Integer> getLimits(String worldName) {
        Map<String, Integer> world = this.worldLimits.get(worldName);
        if (world == null || world.isEmpty()) {
            return this.defaultLimits;
        }
        if (this.defaultLimits.isEmpty()) {
            return world;
        }
        Map<String, Integer> merged = new LinkedHashMap<>(this.defaultLimits);
        merged.putAll(world);
        return merged;
    }

    public boolean isEmpty() {
        return this.defaultLimits.isEmpty() && this.worldLimits.isEmpty();
    }

    public int hysteresis() {
        return this.hysteresis;
    }

    public boolean log() {
        return this.log;
    }

    public boolean preventPlace() {
        return this.preventPlace;
    }

    public void setLimit(String worldName, String typeName, int limit) {
        this.yaml.set("world." + worldName + "." + typeName, limit);
        save();
        reloadRuntime();
    }

    public void setGlobalLimit(String typeName, int limit) {
        this.yaml.set("global." + typeName, limit);
        save();
        reloadRuntime();
    }

    public void removeLimit(String worldName, String typeName) {
        this.yaml.set("world." + worldName + "." + typeName, null);
        save();
        reloadRuntime();
    }

    /**
     * Applies config changes to runtime and loaded chunks immediately.
     */
    private static void reloadRuntime() {
        BlockEntityLimits limits = BlockEntityLimits.INSTANCE;
        if (limits != null) {
            limits.reload();
        }
    }

    /**
     * Re-reads the file from disk.
     */
    public void reloadConfig() {
        YamlConfiguration loaded = YamlConfiguration.loadConfiguration(this.config);
        loaded.options().setHeader(HEADER);
        this.yaml = loaded;
        parse(loaded);
    }

    private void parse(FileConfiguration source) {
        Map<String, Integer> defaults = new LinkedHashMap<>();
        ConfigurationSection defaultSection = source.getConfigurationSection("default");
        if (defaultSection != null) {
            defaults.putAll(readSection(defaultSection));
        }
        ConfigurationSection globalSection = source.getConfigurationSection("global");
        if (globalSection != null) {
            defaults.putAll(readSection(globalSection));
        }
        Map<String, Map<String, Integer>> worlds = new HashMap<>();
        ConfigurationSection worldSection = source.getConfigurationSection("world");
        if (worldSection != null) {
            for (String worldName : worldSection.getKeys(false)) {
                Map<String, Integer> limits = readSection(worldSection.getConfigurationSection(worldName));
                if (!limits.isEmpty()) {
                    worlds.put(worldName, limits);
                }
            }
        }
        this.defaultLimits = defaults;
        this.worldLimits = worlds;
        this.hysteresis = Math.max(0, source.getInt("hysteresis", 0));
        this.log = source.getBoolean("log", false);
        this.preventPlace = source.getBoolean("prevent_place", true);
    }

    private static Map<String, Integer> readSection(ConfigurationSection section) {
        if (section == null) {
            return Map.of();
        }
        Map<String, Integer> limits = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            int limit = section.getInt(key, -1);
            if (limit >= 0) {
                limits.put(key.trim().toLowerCase(Locale.ROOT), limit);
            }
        }
        return limits;
    }
}
