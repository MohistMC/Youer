package com.mohistmc.youer;

import com.google.common.base.Throwables;
import com.mohistmc.i18n.i18n;
import com.mohistmc.youer.api.ColorAPI;
import com.mohistmc.youer.api.ServerAPI;
import com.mohistmc.youer.commands.DumpCommand;
import com.mohistmc.youer.commands.EnchantLimitCommand;
import com.mohistmc.youer.commands.EntityDamageCommand;
import com.mohistmc.youer.commands.InfoCommand;
import com.mohistmc.youer.commands.ItemsCommand;
import com.mohistmc.youer.commands.LogFilterCommand;
import com.mohistmc.youer.commands.PermissionCommand;
import com.mohistmc.youer.commands.PluginManagerCommand;
import com.mohistmc.youer.commands.PulseGraspCommand;
import com.mohistmc.youer.commands.ShowsCommand;
import com.mohistmc.youer.commands.YouerCommand;
import com.mohistmc.youer.feature.YouerPlugin;
import com.mohistmc.youer.feature.ban.BansCommand;
import com.mohistmc.youer.feature.blockentitylimits.BlockEntityLimitsConfig;
import com.mohistmc.youer.feature.create.CreateItemDrainCommand;
import com.mohistmc.youer.feature.create.PotionBanConfig;
import com.mohistmc.youer.feature.enchantlimit.EnchantLimitConfig;
import com.mohistmc.youer.feature.entitydamage.EntityDamageConfig;
import com.mohistmc.youer.feature.entitylimits.EntityLimitsConfig;
import com.mohistmc.youer.feature.logfilter.LogFilter;
import com.mohistmc.youer.feature.logfilter.LogFilterConfig;
import com.mohistmc.youer.util.I18n;
import com.mohistmc.youer.util.I18nOverrides;
import com.mohistmc.youer.util.YamlUtils;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.internal.versions.neoforge.NeoForgeVersion;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

public class YouerConfig {

    private static final List<String> HEADER = Arrays.asList("""
            This is the main configuration file for Youer.
            As you can see, there's tons to configure. Some options may impact gameplay, so use
            with caution, and make sure you know what each option does before configuring.
            For a reference for any variable inside this file, check out the Youer wiki at
            - [English Documentation](https://mohistmc.com/youer/docs)
            - [中文文档](https://www.mohistmc.cn/docs/youer)
            
            If you need help with the configuration or have any questions related to Spigot,
            join us at the Discord or drop by our forums and leave a post.
            
            Discord: https://discord.gg/mohistmc
            Forums: https://mohistmc.com/
            Forums (中文): https://www.mohistmc.cn/
            
            """.split("\\n"));
    /*========================================================================*/
    public static YamlConfiguration config;
    public static File youeryml = new File("youer-config", "youer.yml");
    public static YamlConfiguration yml = YamlConfiguration.loadConfiguration(youeryml);
    public static boolean show_logo;
    public static String youer_lang;
    public static boolean check_update;
    public static int maximumRepairCost;
    public static boolean enchantment_fix;
    public static int max_enchantment_level;
    public static int maxBees;
    public static boolean bookAnimationTick;
    public static boolean networkmanager_debug;
    public static List<String> networkmanager_intercept;
    public static boolean keepinventory_global;
    public static boolean keepinventory_inventory;
    public static boolean keepinventory_permission_enable;
    public static String keepinventory_inventory_permission;
    public static boolean keepinventory_exp;
    public static String keepinventory_exp_permission;
    // Async advancement loading (parses the player's advancement file off the main thread on login)
    public static boolean async_advancement_loading;
    // Async advancement saving (snapshots on the main thread, codec encode + Gson + file write on a worker)
    public static boolean async_advancement_saving;
    // Cache the WorldGenSettings NBT tag: its encode input (worldOptions + LEVEL_STEM registry) never
    // changes while the server runs, yet every autosave re-encodes it once per dimension (main world
    // and each dimension level.dat). Re-encoding dominated saveEverything in profiles of big modpacks.
    public static boolean cache_worldgen_settings;
    public static boolean clear_item;
    public static List<String> clear_item_whitelist;
    // Worlds whose dropped items are never touched by the item cleaner, regex matched on the name prefix
    public static List<String> clear_item_world_whitelist;
    public static int clear_item_time;
    public static boolean trash_enable;
    public static int trash_days;
    public static boolean clear_monster;
    public static List<String> clear_monster_whitelist;
    public static int clear_monster_time;
    public static String clear_item_mode;
    public static String clear_monster_mode;
    // Ban
    public static boolean ban_item_enable;
    public static boolean ban_block_enable;
    public static boolean ban_entity_enable;
    public static boolean no_vanilla_entity_enable;
    public static Set<String> no_vanilla_entity_whitelist;
    public static boolean ban_enchantment_enable;
    public static boolean ban_recipe_enable;
    public static boolean ban_world_enable;
    public static boolean ban_structure_enable;
    public static boolean ban_effect_enable;
    public static boolean ban_command_enable;
    public static boolean ban_eat_enable;
    public static String pingCommandOutput;
    // Ban events
    public static boolean doFireTick;
    public static boolean explosion;
    public static boolean farmlandTrample;
    public static boolean join_message;
    public static boolean quit_message;
    public static boolean bukkitpermissionshandler;
    public static boolean recipe_warn;
    public static boolean pluginchannel_debug;
    public static boolean deepseek_enable;
    public static String deepseek_baseUrl;
    public static String deepseek_apikey;
    public static String deepseek_model;
    public static int deepseek_max_tokens;
    public static int deepseek_max_history;
    public static String deepseek_system;
    public static String deepseek_command;
    public static String deepseek_all_command;
    public static String deepseek_chatformat;
    /** Base URL of the online PulseGrasp report service; empty disables uploading. */
    public static String pulsegrasp_uploadBaseUrl;
    public static boolean custom_no_villager;
    public static boolean custom_entity_tp_end;
    public static boolean custom_entity_tp_nether;
    public static boolean custom_raid_no_emerald;
    /** Feed entity type ids packetevents cannot resolve out of its vanilla table, so modded spawns stop dropping connections. */
    public static boolean compat_packetevents_entity_types;
    /** Log one line per entity type seen in a spawn packet, with the registry id third-party packet libraries read. */
    public static boolean compat_log_entity_type_ids;
    public static int custom_lava_speed_normal;
    public static int custom_lava_speed_nether;
    public static boolean custom_fix_flat;
    public static boolean custom_fix_cmi_tempban;
    public static boolean custom_fix_trial_spawner_cooldown;
    public static boolean custom_disabled_spawner;
    public static boolean custom_disabled_sign_commands;
    public static boolean custom_disable_drop_equipment_persistence;
    public static boolean custom_disable_portal_collision_check;
    public static boolean custom_boss_sound_global;
    public static boolean player_modlist_blacklist_enable;
    public static boolean player_modlist_blacklist_use_real_feedback;
    public static String player_modlist_blacklist_failurereasons;
    public static List<String> player_modlist_blacklist;
    public static boolean fakeplayer_callbukkitevent = false;
    public static String message_require_neoforge;
    public static boolean no_damage_particle;
    public static boolean nonblocking_structure_spawn_lookup;
    public static boolean freeze_ai_without_player;
    public static boolean freeze_animals_without_player;
    public static boolean freeze_projectiles_without_player;
    public static boolean freeze_monsters_without_player;
    public static boolean freeze_others_without_player;
    public static boolean NoRaining;
    public static boolean SkyLight15;
    public static boolean disable_skullblock_skin;
    public static boolean backup_world_enable;
    public static int backup_world_interval;
    public static int backup_world_max_backups;
    public static boolean backup_world_use_zstd;
    public static List<String> backup_world_bypass;
    // Mod Compatibility
    public static ModCompatibilityConfig terrablender_compat;
    public static ModCompatibilityConfig lithostitched_compat;
    public static boolean keepSpawnLoaded;
    public static boolean no_recipeBook;
    public static boolean command_log;

    public static class ModCompatibilityConfig {
        public boolean enable;
        public List<String> skip_worlds;
        
        public ModCompatibilityConfig(boolean enable, List<String> skip_worlds) {
            this.enable = enable;
            this.skip_worlds = skip_worlds;
        }
    }

    static int version;
    static Map<String, Command> commands;
    private static File CONFIG_FILE;

    public static void init(File configFile) {
        CONFIG_FILE = configFile;
        config = new YamlConfiguration();
        try {
            config.load(CONFIG_FILE);
        } catch (IOException | InvalidConfigurationException ex) {
            Bukkit.getLogger().log(Level.SEVERE, "Could not load youer.yml, please correct your syntax errors", ex);
            Throwables.throwIfUnchecked(ex);
        }

        config.options().setHeader(HEADER);
        config.options().copyDefaults(true);

        commands = new HashMap<>();
        commands.put("youer", new YouerCommand("youer"));
        commands.put("dump", new DumpCommand("dump"));
        commands.put("items", new ItemsCommand("items"));
        commands.put("permission", new PermissionCommand("permission"));
        commands.put("bans", new BansCommand("bans"));
        if (ServerAPI.hasMod("create")) {
            commands.put("create_item_drain", new CreateItemDrainCommand("create_item_drain"));
            PotionBanConfig.init();
        }
        commands.put("shows", new ShowsCommand("shows"));
        commands.put("infos", new InfoCommand("infos"));
        commands.put("pulsegrasp", new PulseGraspCommand("pulsegrasp"));
        commands.put("plugin", new PluginManagerCommand("plugin"));
        commands.put("logfilter", new LogFilterCommand("logfilter"));
        commands.put("enchantlimit", new EnchantLimitCommand("enchantlimit"));
        commands.put("entitydamage", new EntityDamageCommand("entitydamage"));

        LogFilterConfig.init();
        LogFilter.register();
        EnchantLimitConfig.init();
        EntityDamageConfig.init();
        EntityLimitsConfig.init();
        BlockEntityLimitsConfig.init();
        I18nOverrides.init();
        YouerPlugin.registerCommands(commands);

        version = getInt("config-version", 1);
        set("config-version", 1);
        readConfig();

        try {
            Class.forName("org.sqlite.JDBC");
            Class.forName("com.mysql.cj.jdbc.Driver");
            Class.forName("org.mariadb.jdbc.Driver");
        } catch (Throwable t) {
            throw new RuntimeException("Error initializing Youer", t);
        }
    }

    public static void save() {
        YamlUtils.save(youeryml, yml);
    }

    public static void registerCommands() {
        for (Map.Entry<String, Command> entry : commands.entrySet()) {
            MinecraftServer.getServer().server.getCommandMap().register(entry.getKey(), "Youer", entry.getValue());
        }
    }

    static void readConfig() {
        for (Method method : YouerConfig.class.getDeclaredMethods()) {
            if (Modifier.isPrivate(method.getModifiers())) {
                if (method.getParameterTypes().length == 0 && method.getReturnType() == Void.TYPE) {
                    try {
                        method.setAccessible(true);
                        method.invoke(null);
                    } catch (InvocationTargetException ex) {
                        Throwables.throwIfUnchecked(ex.getCause());
                    } catch (Exception ex) {
                        Bukkit.getLogger().log(Level.SEVERE, "Error invoking " + method, ex);
                    }
                }
            }
        }

        try {
            config.save(CONFIG_FILE);
        } catch (IOException ex) {
            Bukkit.getLogger().log(Level.SEVERE, "Could not save " + CONFIG_FILE, ex);
        }
    }

    private static void set(String path, Object val) {
        config.set(path, val);
    }

    private static boolean getBoolean(String path, boolean def) {
        config.addDefault(path, def);
        return config.getBoolean(path, def);
    }

    private static int getInt(String path, int def) {
        config.addDefault(path, def);
        return config.getInt(path, def);
    }

    private static <T> List<String> getStringList(String path, T def) {
        config.addDefault(path, def);
        return config.getStringList(path);
    }

    private static String getString(String path, String def) {
        config.addDefault(path, def);
        return config.getString(path, def);
    }

    private static double getDouble(String path, double def) {
        config.addDefault(path, def);
        return config.getDouble(path, def);
    }

    public static String youer_lang() {
        String raw = yml.getString("youer.lang");
        return raw == null ? i18n.normalizeLang(Locale.getDefault()) : i18n.normalizeLang(raw);
    }

    private static void youer() {
        show_logo = getBoolean("youer.show_logo", true);
        youer_lang = i18n.normalizeLang(getString("youer.lang", Locale.getDefault().toString()));
        check_update = getBoolean("youer.check_update", true);
        maximumRepairCost = getInt("anvilfix.maximumrepaircost", 40);
        enchantment_fix = getBoolean("anvilfix.enchantment_fix", false);
        max_enchantment_level = getInt("anvilfix.max_enchantment_level", 32767);
        maxBees = getInt("max-bees-in-hive", 3);
        bookAnimationTick = getBoolean("enchantment-table-book-animation-tick", false);
        networkmanager_debug = getBoolean("networkmanager.debug", false);
        networkmanager_intercept = getStringList("networkmanager.intercept", new ArrayList<>());
        keepinventory_global = getBoolean("keepinventory.global.enable", false);
        keepinventory_permission_enable = getBoolean("keepinventory.permission.enable", false);
        keepinventory_inventory = getBoolean("keepinventory.global.inventory", true);
        keepinventory_inventory_permission = getString("keepinventory.permission.inventory", "youer.keepinventory.inventory");
        keepinventory_exp = getBoolean("keepinventory.global.exp", true);
        keepinventory_exp_permission = getString("keepinventory.permission.exp", "youer.keepinventory.exp");
        async_advancement_loading = getBoolean("youer.async_advancement_loading", true);
        async_advancement_saving = getBoolean("youer.async_advancement_saving", true);
        cache_worldgen_settings = getBoolean("youer.cache_worldgen_settings", true);

        clear_item = getBoolean("entity.clear.item.enable", false);
        clear_item_whitelist = getStringList("entity.clear.item.whitelist", new ArrayList<>());
        clear_item_world_whitelist = getStringList("entity.clear.item.world_whitelist", new ArrayList<>());
        clear_item_time = getInt("entity.clear.item.time", 1800);
        clear_item_mode = getString("entity.clear.item.mode", "whitelist");

        trash_enable = getBoolean("entity.clear.item.trash.enable", true);
        trash_days = getInt("entity.clear.item.trash.days", 1);

        clear_monster = getBoolean("entity.clear.monster.enable", false);
        clear_monster_whitelist = getStringList("entity.clear.monster.whitelist", new ArrayList<>());
        clear_monster_time = getInt("entity.clear.monster.time", 1800);
        clear_monster_mode = getString("entity.clear.monster.mode", "whitelist");

        ban_item_enable = getBoolean("bans.item", false);
        ban_block_enable = getBoolean("bans.block", false);
        ban_entity_enable = getBoolean("bans.entity.enable", false);
        no_vanilla_entity_enable = getBoolean("bans.entity.vanilla_entity.enable", false);
        no_vanilla_entity_whitelist = new HashSet<>(getStringList("bans.entity.vanilla_entity.whitelist", new ArrayList<>()));
        ban_enchantment_enable = getBoolean("bans.enchantment", false);
        ban_recipe_enable = getBoolean("bans.recipe", false);
        ban_world_enable = getBoolean("bans.world", false);
        ban_structure_enable = getBoolean("bans.structure", false);
        ban_effect_enable = getBoolean("bans.effect", false);
        ban_command_enable = getBoolean("bans.command", false);
        ban_eat_enable = getBoolean("bans.eat", false);

        pingCommandOutput = getString("settings.messages.ping-command-output", "§2%s's ping is %sms");

        doFireTick = getBoolean("events.fire_tick", false);
        explosion = getBoolean("events.explosion", false);
        farmlandTrample = getBoolean("events.farmlandTrample", false);
        join_message = getBoolean("events.join_message", true);
        quit_message = getBoolean("events.quit_message", true);

        bukkitpermissionshandler = getBoolean("neoforge.bukkitpermissionshandler", true);

        recipe_warn = getBoolean("recipe.warn", false);

        pluginchannel_debug = getBoolean("pluginchannel.debug", false);

        deepseek_enable = getBoolean("deepseek.enable", false);
        deepseek_baseUrl = getString("deepseek.baseUrl", "https://api.deepseek.com/chat/completions");
        deepseek_apikey = getString("deepseek.apikey", "youer");
        deepseek_model = getString("deepseek.model", "deepseek-v4-pro");
        deepseek_max_tokens = getInt("deepseek.max_tokens", 2048);
        deepseek_max_history = getInt("deepseek.max_history", 20);
        deepseek_system = getString("deepseek.system", "你的名字叫小小墨，年龄18岁，是个可爱的女孩子!");
        deepseek_command = getString("deepseek.command", "ai");
        deepseek_all_command = getString("deepseek.all_command", "ai-all");
        deepseek_chatformat = getString("deepseek.chatformat", "<小小墨> %s");

        pulsegrasp_uploadBaseUrl = getString("pulsegrasp.upload.url", "");

        custom_no_villager = getBoolean("custom.no_villager", false);
        custom_entity_tp_end = getBoolean("custom.entity_tp_end", true);
        custom_entity_tp_nether = getBoolean("custom.entity_tp_nether", true);
        custom_raid_no_emerald = getBoolean("custom.raid_no_emerald", false);
        compat_packetevents_entity_types = getBoolean("compat.packetevents_entity_types", true);
        compat_log_entity_type_ids = getBoolean("compat.log_entity_type_ids", false);
        custom_lava_speed_normal = getInt("custom.lava_speed.normal", 30);
        custom_lava_speed_nether = getInt("custom.lava_speed.nether", 10);
        custom_fix_flat = getBoolean("custom.fix_flat", false);
        custom_fix_cmi_tempban = getBoolean("custom.fix_cmi_tempban", false);
        custom_fix_trial_spawner_cooldown = getBoolean("custom.fix_trial_spawner_cooldown", false);
        custom_disabled_spawner = getBoolean("custom.disabled_spawner", false);
        custom_disabled_sign_commands = getBoolean("custom.disabled_signblock_commands", true);
        custom_disable_drop_equipment_persistence = getBoolean("custom.disable_drop_equipment_persistence", false);
        custom_disable_portal_collision_check = getBoolean("custom.disable_portal_collision_check", false);
        custom_boss_sound_global = getBoolean("custom.boss_sound_global", true);
        no_damage_particle = getBoolean("custom.no_damage_particle", false);
        keepSpawnLoaded = getBoolean("custom.keepSpawnLoaded", true);
        no_recipeBook = getBoolean("custom.no_recipeBook", false);
        command_log = getBoolean("custom.command_log", false);

        backup_world_enable = getBoolean("backup_world.enable", false);
        backup_world_interval = getInt("backup_world.interval", 3600);
        backup_world_max_backups = getInt("backup_world.max_backups", 5);
        backup_world_use_zstd = getBoolean("backup_world.use_zstd", false);
        backup_world_bypass = getStringList("backup_world.bypass", new ArrayList<>());

        player_modlist_blacklist_enable = getBoolean("player_modlist_blacklist.enable", false);
        player_modlist_blacklist_use_real_feedback = getBoolean("player_modlist_blacklist.use_real_feedback", false);
        player_modlist_blacklist_failurereasons = getString("player_modlist_blacklist.failurereasons", "<gradient:#00FF00:#0000FF>Do not install mods privately</gradient>");
        player_modlist_blacklist = getStringList("player_modlist_blacklist.list", new ArrayList<>());

        fakeplayer_callbukkitevent = getBoolean("fakeplayer.callbukkitevent", fakeplayer_callbukkitevent);
        message_require_neoforge = getString("message.require_neoforge", I18n.as("neoforge.network.negotiation.failure.vanilla.client.not_supported"));

        nonblocking_structure_spawn_lookup = getBoolean("entity.nonblocking_structure_spawn_lookup", true);
        freeze_ai_without_player = getBoolean("entity.freeze_ai_without_player", false);
        freeze_animals_without_player = getBoolean("entity.freeze_animals_without_player", true);
        freeze_projectiles_without_player = getBoolean("entity.freeze_projectiles_without_player", false);
        freeze_monsters_without_player = getBoolean("entity.freeze_monsters_without_player", true);
        freeze_others_without_player = getBoolean("entity.freeze_others_without_player", true);
        NoRaining = getBoolean("event.NoRaining", false);
        SkyLight15 = getBoolean("SkyLight15", false);
        disable_skullblock_skin = getBoolean("disable_skullblock_skin", false);

        getBoolean("keepinventory.world.inventory", false);
        getBoolean("keepinventory.world.exp", false);

        terrablender_compat = new ModCompatibilityConfig(
            getBoolean("modcompatibility.terrablender.enable", true),
            getStringList("modcompatibility.terrablender.skip_worlds", new ArrayList<>())
        );
        lithostitched_compat = new ModCompatibilityConfig(
            getBoolean("modcompatibility.lithostitched.enable", true),
            getStringList("modcompatibility.lithostitched.skip_worlds", new ArrayList<>())
        );
    }

    public static boolean isCN() {
        return youer_lang().contains("CN");
    }

    /**
     * True when the configured server language is any Chinese variant
     * ({@code zh}, {@code zh_CN}, {@code zh_TW}, {@code zh_HK}, ...).
     * <p>
     * Deliberately separate from {@link #isCN()}, which matches {@code CN} only and is used to
     * pick the mainland maven mirror — that behaviour must not change.
     */
    public static boolean isChinese() {
        String lang = youer_lang().toLowerCase(Locale.ROOT).replace('-', '_');
        return lang.equals("zh") || lang.startsWith("zh_");
    }

    public static String getMessage_require_neoforge() {
        return ColorAPI.string(message_require_neoforge.formatted(NeoForgeVersion.getVersion()));
    }
}