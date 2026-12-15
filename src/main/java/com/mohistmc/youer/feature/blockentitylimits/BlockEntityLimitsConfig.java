package com.mohistmc.youer.feature.blockentitylimits;

import com.mohistmc.youer.feature.config.YouerPluginConfig;
import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * {@code youer-config/blockentitylimits.yml}
 *
 * <pre>
 * default:
 *   minecraft:hopper: 64
 * world:
 *   world:
 *     minecraft:hopper: 128
 * hysteresis: 0
 * log: false
 * </pre>
 *
 * <p>The parsed result is cached as plain maps, so the hot path never touches YAML or builds strings.</p>
 *
 * @author Mgazul
 */
public class BlockEntityLimitsConfig extends YouerPluginConfig {

    private static final List<String> HEADER = List.of(
            "Youer - Block Entity Per-Chunk Limits",
            "",
            "When the number of a monitored block entity type inside one chunk exceeds",
            "its limit, every block entity of that chunk stops ticking.",
            "Saves, block updates, container interaction and redstone keep working normally.",
            "",
            "default:",
            "  <type>: <limit>        Limits used by every world without its own section.",
            "world:",
            "  <world name>:",
            "    <type>: <limit>      Replaces 'default' for that world (not merged).",
            "hysteresis: 0            Ticking resumes only after the count drops to",
            "                         limit - hysteresis. 0 resumes immediately.",
            "log: false               Log freeze / resume transitions to the console.",
            "",
            "<type> is the block entity type id, e.g. minecraft:hopper, minecraft:furnace.",
            "",
            "Example (uncomment to use):",
            "",
            "default:",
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

    public BlockEntityLimitsConfig(File file) {
        super(file);
        if (this.yaml.getKeys(false).isEmpty()) {
            this.yaml.options().setHeader(HEADER);
            save();
        } else if (hasLegacyHeader()) {
            // Older builds wrote a bilingual header; refresh it once so existing installs get the English one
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
     * @return the effective limits for a world: its own section when present, otherwise {@code default}
     */
    public Map<String, Integer> getLimits(String worldName) {
        Map<String, Integer> limits = this.worldLimits.get(worldName);
        return limits != null ? limits : this.defaultLimits;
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

    public void setLimit(String worldName, String typeName, int limit) {
        this.yaml.set("world." + worldName + "." + typeName, limit);
        save();
        reloadRuntime();
    }

    public void removeLimit(String worldName, String typeName) {
        this.yaml.set("world." + worldName + "." + typeName, null);
        save();
        reloadRuntime();
    }

    /**
     * Re-reads the file and lets the runtime refresh every cached table plus all loaded chunks, so a
     * {@code /belimits set} takes effect immediately instead of on the next restart.
     */
    private static void reloadRuntime() {
        BlockEntityLimits limits = BlockEntityLimits.INSTANCE;
        if (limits != null) {
            limits.reload();
        }
    }

    /**
     * Re-reads the file from disk. Called on reload and after every {@code set}/{@code remove}.
     */
    public void reloadConfig() {
        parse(YamlConfiguration.loadConfiguration(this.config));
    }

    private void parse(FileConfiguration source) {
        Map<String, Integer> defaults = readSection(source.getConfigurationSection("default"));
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
    }

    private static Map<String, Integer> readSection(ConfigurationSection section) {
        if (section == null) {
            return Map.of();
        }
        Map<String, Integer> limits = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            int limit = section.getInt(key, -1);
            if (limit >= 0) {
                limits.put(key.trim(), limit);
            }
        }
        return limits;
    }
}
