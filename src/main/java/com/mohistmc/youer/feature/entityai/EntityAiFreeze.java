package com.mohistmc.youer.feature.entityai;

import com.mohistmc.youer.YouerConfig;
import com.mohistmc.youer.util.YamlUtils;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Freezes the AI of every living entity inside chunks that hold no player.
 */
public final class EntityAiFreeze {

    private static final Map<ServerLevel, PlayerChunks> CACHE = new ConcurrentHashMap<>();
    private static final String WHITELIST_KEY = "entity.freeze_ai_world_whitelist";
    private static volatile Set<String> exemptWorlds;
    private static volatile Set<String> exemptExact;
    private static volatile List<String> exemptPrefixes;

    static {
        applyExemptWorlds(loadExemptWorlds());
    }

    private EntityAiFreeze() {
    }

    private static Set<String> loadExemptWorlds() {
        Set<String> worlds = new HashSet<>();
        for (String name : YouerConfig.yml.getStringList(WHITELIST_KEY)) {
            if (name != null && !name.isEmpty()) {
                worlds.add(name);
            }
        }
        return worlds;
    }

    private static void applyExemptWorlds(Set<String> worlds) {
        Set<String> exact = new HashSet<>();
        List<String> prefixes = new ArrayList<>();
        for (String entry : worlds) {
            if (entry.endsWith("*")) {
                String prefix = entry.substring(0, entry.length() - 1);
                if (!prefix.isEmpty()) {
                    prefixes.add(prefix);
                }
            } else {
                exact.add(entry);
            }
        }
        exemptWorlds = Set.copyOf(worlds);
        exemptExact = Set.copyOf(exact);
        exemptPrefixes = List.copyOf(prefixes);
    }

    public static Set<String> exemptWorlds() {
        return exemptWorlds;
    }

    public static boolean addWorld(String world) {
        Set<String> updated = new HashSet<>(exemptWorlds);
        boolean added = updated.add(world);
        if (added) {
            saveExemptWorlds(updated);
        }
        return added;
    }

    public static boolean removeWorld(String world) {
        Set<String> updated = new HashSet<>(exemptWorlds);
        boolean removed = updated.remove(world);
        if (removed) {
            saveExemptWorlds(updated);
        }
        return removed;
    }

    private static void saveExemptWorlds(Set<String> worlds) {
        applyExemptWorlds(Set.copyOf(worlds));
        YouerConfig.yml.set(WHITELIST_KEY, List.copyOf(worlds));
        YamlUtils.save(YouerConfig.youeryml, YouerConfig.yml);
    }

    public static void setEnabled(boolean enabled) {
        YouerConfig.freeze_ai_without_player = enabled;
        YouerConfig.yml.set("entity.freeze_ai_without_player", enabled);
        YamlUtils.save(YouerConfig.youeryml, YouerConfig.yml);
        CACHE.clear();
    }

    public static boolean isCategory(String type) {
        return type.equals("animals") || type.equals("projectiles") || type.equals("monsters") || type.equals("others");
    }

    public static boolean categoryEnabled(String type) {
        return switch (type) {
            case "animals" -> YouerConfig.freeze_animals_without_player;
            case "projectiles" -> YouerConfig.freeze_projectiles_without_player;
            case "monsters" -> YouerConfig.freeze_monsters_without_player;
            case "others" -> YouerConfig.freeze_others_without_player;
            default -> false;
        };
    }

    public static void setCategoryEnabled(String type, boolean enabled) {
        String key = switch (type) {
            case "animals" -> "entity.freeze_animals_without_player";
            case "projectiles" -> "entity.freeze_projectiles_without_player";
            case "monsters" -> "entity.freeze_monsters_without_player";
            case "others" -> "entity.freeze_others_without_player";
            default -> null;
        };
        if (key == null) {
            return;
        }
        switch (type) {
            case "animals" -> YouerConfig.freeze_animals_without_player = enabled;
            case "projectiles" -> YouerConfig.freeze_projectiles_without_player = enabled;
            case "monsters" -> YouerConfig.freeze_monsters_without_player = enabled;
            case "others" -> YouerConfig.freeze_others_without_player = enabled;
        }
        YouerConfig.yml.set(key, enabled);
        YamlUtils.save(YouerConfig.youeryml, YouerConfig.yml);
    }

    public static void forget(ServerLevel level) {
        CACHE.remove(level);
    }

    public static boolean shouldFreeze(Entity entity) {
        if (!YouerConfig.freeze_ai_without_player || entity instanceof Player) {
            return false;
        }
        if (!(entity.level() instanceof ServerLevel level)) {
            return false;
        }
        if (isExempt(level.getWorld().getName())) {
            return false;
        }
        if (!categoryEnabled(entity)) {
            return false;
        }
        return !playerChunks(level).contains(entity.chunkPosition().toLong());
    }

    private static boolean categoryEnabled(Entity entity) {
        if (entity instanceof Projectile) {
            return YouerConfig.freeze_projectiles_without_player;
        }
        MobCategory category = entity.getType().getCategory();
        if (entity instanceof Monster || category == MobCategory.MONSTER) {
            return YouerConfig.freeze_monsters_without_player;
        }
        if (entity instanceof Animal || isAnimalCategory(category)) {
            return YouerConfig.freeze_animals_without_player;
        }
        return YouerConfig.freeze_others_without_player;
    }

    private static boolean isAnimalCategory(MobCategory category) {
        return category == MobCategory.CREATURE
                || category == MobCategory.WATER_CREATURE
                || category == MobCategory.WATER_AMBIENT
                || category == MobCategory.AMBIENT
                || category == MobCategory.AXOLOTLS
                || category == MobCategory.UNDERGROUND_WATER_CREATURE;
    }

    public static boolean isExempt(String worldName) {
        if (exemptExact.contains(worldName)) {
            return true;
        }
        for (String prefix : exemptPrefixes) {
            if (worldName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static LongOpenHashSet playerChunks(ServerLevel level) {
        long gameTime = level.getGameTime();
        PlayerChunks cached = CACHE.get(level);
        if (cached != null && cached.gameTime == gameTime) {
            return cached.chunks;
        }
        LongOpenHashSet chunks = new LongOpenHashSet();
        for (ServerPlayer player : level.players()) {
            chunks.add(player.chunkPosition().toLong());
        }
        CACHE.put(level, new PlayerChunks(gameTime, chunks));
        return chunks;
    }

    private static final class PlayerChunks {
        private final long gameTime;
        private final LongOpenHashSet chunks;

        private PlayerChunks(long gameTime, LongOpenHashSet chunks) {
            this.gameTime = gameTime;
            this.chunks = chunks;
        }
    }
}
