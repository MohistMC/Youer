package com.mohistmc.youer.neoforge;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.CrashReportCategory;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.level.storage.WorldData;
import net.minecraft.world.level.timers.TimerQueue;

public class YouerDerivedWorldInfo extends PrimaryLevelData {

    public static final String DIMENSION_DATA_VERSION_TAG = "YouerDimensionDataVersion";
    public static final int DIMENSION_DATA_VERSION = 1;
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Youer");

    private final ServerLevelData derivedWorldInfo;

    public YouerDerivedWorldInfo(ServerLevelData derivedWorldInfo, LevelSettings p_78470_, WorldOptions p_78471_, SpecialWorldProperty p_252268_, Lifecycle p_78472_) {
        super(p_78470_, p_78471_, p_252268_, p_78472_);
        this.derivedWorldInfo = derivedWorldInfo;
    }

    public static YouerDerivedWorldInfo create(ServerLevelData worldInfo) {
        return new YouerDerivedWorldInfo(worldInfo, worldSettings(worldInfo), generatorSettings(worldInfo), specialWorldProperty(worldInfo), lifecycle(worldInfo));
    }

    // Youer - each derived dimension owns an independent PrimaryLevelData persisted in its own level.dat
    public static PrimaryLevelData loadDimensionData(MinecraftServer server, LevelStorageSource.LevelStorageAccess storage, ResourceKey<Level> dimension) {
        WorldData mainWorldData = server.getWorldData();
        Path dimensionFolder = DimensionType.getStorageFolder(dimension, storage.levelDirectory.path());
        String dimensionName = dimensionFolder.getFileName().toString();
        Path dimensionLevelFile = dimensionFolder.resolve("level.dat");
        CompoundTag fileData = null;
        boolean modern = false;
        if (Files.isRegularFile(dimensionLevelFile)) {
            try {
                CompoundTag rootTag = NbtIo.readCompressed(dimensionLevelFile, NbtAccounter.create(104857600L));
                CompoundTag rawTag = rootTag.getCompound("Data");
                int dataVersion = NbtUtils.getDataVersion(rawTag, -1);
                Dynamic<Tag> fixedTag = DataFixTypes.LEVEL.updateToCurrentVersion(
                        server.getFixerUpper(),
                        new Dynamic<Tag>(NbtOps.INSTANCE, rawTag),
                        dataVersion
                );
                if (fixedTag.getValue() instanceof CompoundTag compoundTag) {
                    fileData = compoundTag;
                    modern = compoundTag.getInt(DIMENSION_DATA_VERSION_TAG) >= DIMENSION_DATA_VERSION;
                }
            } catch (Exception exception) {
                LOGGER.error("Failed to read dimension data from {}", dimensionLevelFile, exception);
            }
        }
        try {
            if (modern && fileData != null) {
                return parseDimensionData(server, fileData, dimensionName);
            }
            CompoundTag baseTag = mainWorldData.createTag(server.registryAccess(), null);
            baseTag.putString("LevelName", dimensionName);
            baseTag.remove("BukkitValues");
            if (fileData != null) {
                // Legacy dimension level.dat only owned game rules/difficulty; its other fields were stale copies
                // of the shared main-world state, so migrate those from the current main-world data instead.
                if (fileData.contains("GameRules")) {
                    baseTag.put("GameRules", fileData.get("GameRules").copy());
                }
                if (fileData.contains("Difficulty")) {
                    baseTag.putInt("Difficulty", fileData.getInt("Difficulty"));
                }
                if (fileData.contains("DifficultyLocked") && fileData.getBoolean("DifficultyLocked")) {
                    baseTag.putBoolean("DifficultyLocked", true);
                }
                if (fileData.contains("BukkitValues")) {
                    baseTag.put("BukkitValues", fileData.get("BukkitValues").copy());
                }
            }
            return parseDimensionData(server, baseTag, dimensionName);
        } catch (Exception exception) {
            LOGGER.error("Failed to load dimension data for {}, falling back to the main world's state", dimension, exception);
            CompoundTag baseTag = mainWorldData.createTag(server.registryAccess(), null);
            baseTag.putString("LevelName", dimensionName);
            baseTag.remove("BukkitValues");
            return parseDimensionData(server, baseTag, dimensionName);
        }
    }

    private static PrimaryLevelData parseDimensionData(MinecraftServer server, CompoundTag data, String dimensionName) {
        Dynamic<Tag> dynamic = new Dynamic<Tag>(NbtOps.INSTANCE, data);
        WorldData mainWorldData = server.getWorldData();
        LevelSettings settings = LevelSettings.parse(dynamic, mainWorldData.getDataConfiguration());
        PrimaryLevelData result = PrimaryLevelData.parse(
                dynamic,
                settings,
                specialWorldProperty(mainWorldData),
                mainWorldData.worldGenOptions(),
                mainWorldData.worldGenSettingsLifecycle()
        );
        result.setPdcTag(dynamic.getElement("BukkitValues", null));
        result.checkName(dimensionName);
        return result;
    }

    private static LevelSettings worldSettings(ServerLevelData data) {
        if (data instanceof DerivedLevelData derived) {
            LevelSettings base = worldSettings(derived.wrapped);
            return new LevelSettings(base.levelName(), base.gameType(), base.hardcore(), derived.getDifficulty(),
                    base.allowCommands(), derived.getGameRules(), base.getDataConfiguration(), base.getLifecycle());
        }
        data = resolveDelegate(data);

        if (data instanceof PrimaryLevelData bridged) {
            return bridged.getLevelSettings();
        }

        if (data instanceof WorldData p) {
            return p.getLevelSettings();
        }

        return new LevelSettings(data.getLevelName(), data.getGameType(), data.isHardcore(), data.getDifficulty(),
                data.isAllowCommands(), data.getGameRules(), WorldDataConfiguration.DEFAULT);
    }

    private static WorldOptions generatorSettings(ServerLevelData data) {
        data = resolveDelegate(data);

        if (data instanceof WorldData p) {
            return p.worldGenOptions();
        }

        return WorldOptions.defaultWithRandomSeed();
    }

    private static SpecialWorldProperty specialWorldProperty(ServerLevelData data) {
        data = resolveDelegate(data);

        if (data instanceof WorldData d) {
            return specialWorldProperty(d);
        }

        return SpecialWorldProperty.NONE;
    }

    private static SpecialWorldProperty specialWorldProperty(WorldData data) {
        return data.isFlatWorld() ?
                SpecialWorldProperty.FLAT :
                (data.isDebugWorld() ?
                        SpecialWorldProperty.DEBUG :
                        SpecialWorldProperty.NONE);
    }

    private static Lifecycle lifecycle(ServerLevelData data) {
        data = resolveDelegate(data);
        if (data instanceof PrimaryLevelData bridged) {
            return bridged.worldGenSettingsLifecycle();
        }

        if (data instanceof WorldData p) {
            return p.worldGenSettingsLifecycle();
        }

        return Lifecycle.stable();
    }

    private static ServerLevelData resolveDelegate(ServerLevelData data) {
        if (data instanceof DerivedLevelData bridged) {
            return resolveDelegate(bridged.wrapped);
        }

        return data;
    }

    @Override
    public float getSpawnAngle() {
        return derivedWorldInfo.getSpawnAngle();
    }

    @Override
    public long getGameTime() {
        return derivedWorldInfo.getGameTime();
    }

    @Override
    public void setGameTime(long time) {
        derivedWorldInfo.setGameTime(time);
    }

    @Override
    public long getDayTime() {
        return derivedWorldInfo.getDayTime();
    }

    @Override
    public void setDayTime(long time) {
        derivedWorldInfo.setDayTime(time);
    }

    @Override
    public int getClearWeatherTime() {
        return derivedWorldInfo.getClearWeatherTime();
    }

    @Override
    public void setClearWeatherTime(int time) {
        derivedWorldInfo.setClearWeatherTime(time);
    }

    @Override
    public boolean isThundering() {
        return derivedWorldInfo.isThundering();
    }

    @Override
    public void setThundering(boolean thunderingIn) {
        derivedWorldInfo.setThundering(thunderingIn);
    }

    @Override
    public int getThunderTime() {
        return derivedWorldInfo.getThunderTime();
    }

    @Override
    public void setThunderTime(int time) {
        derivedWorldInfo.setThunderTime(time);
    }

    @Override
    public boolean isRaining() {
        return derivedWorldInfo.isRaining();
    }

    @Override
    public void setRaining(boolean isRaining) {
        derivedWorldInfo.setRaining(isRaining);
    }

    @Override
    public int getRainTime() {
        return derivedWorldInfo.getRainTime();
    }

    @Override
    public void setRainTime(int time) {
        derivedWorldInfo.setRainTime(time);
    }

    @Override
    public GameType getGameType() {
        return derivedWorldInfo.getGameType();
    }

    @Override
    public void setGameType(GameType type) {
        derivedWorldInfo.setGameType(type);
    }

    @Override
    public void setSpawn(BlockPos spawnPoint, float angle) {
        derivedWorldInfo.setSpawn(spawnPoint, angle);
    }

    @Override
    public boolean isHardcore() {
        return derivedWorldInfo.isHardcore();
    }

    @Override
    public boolean isInitialized() {
        return derivedWorldInfo.isInitialized();
    }

    @Override
    public void setInitialized(boolean initializedIn) {
        derivedWorldInfo.setInitialized(initializedIn);
    }

    @Override
    public GameRules getGameRules() {
        return derivedWorldInfo.getGameRules();
    }

    // Youer - dragon fight state must be shared with the main world, else it resets every boot
    @Override
    public EndDragonFight.Data endDragonFightData() {
        PrimaryLevelData owner = dragonFightOwner();
        return owner == this ? super.endDragonFightData() : owner.endDragonFightData();
    }

    @Override
    public void setEndDragonFightData(EndDragonFight.Data data) {
        // also sync this object: createTag() serialises its own field
        super.setEndDragonFightData(data);
        PrimaryLevelData owner = dragonFightOwner();
        if (owner != this) {
            owner.setEndDragonFightData(data);
        }
    }

    // Youer - dragon fight state is owned by the main world's PrimaryLevelData
    private PrimaryLevelData dragonFightOwner() {
        ServerLevelData owner = resolveDelegate(this.derivedWorldInfo);
        return owner instanceof PrimaryLevelData primary ? primary : this;
    }

    @Override
    public WorldBorder.Settings getWorldBorder() {
        return derivedWorldInfo.getWorldBorder();
    }

    @Override
    public void setWorldBorder(WorldBorder.Settings serializer) {
        derivedWorldInfo.setWorldBorder(serializer);
    }

    @Override
    public Difficulty getDifficulty() {
        return derivedWorldInfo.getDifficulty();
    }

    @Override
    public boolean isDifficultyLocked() {
        return derivedWorldInfo.isDifficultyLocked();
    }

    @Override
    public TimerQueue<MinecraftServer> getScheduledEvents() {
        return derivedWorldInfo.getScheduledEvents();
    }

    @Override
    public int getWanderingTraderSpawnDelay() {
        return derivedWorldInfo.getWanderingTraderSpawnDelay();
    }

    @Override
    public void setWanderingTraderSpawnDelay(int delay) {
        derivedWorldInfo.setWanderingTraderSpawnDelay(delay);
    }

    @Override
    public int getWanderingTraderSpawnChance() {
        return derivedWorldInfo.getWanderingTraderSpawnChance();
    }

    @Override
    public void setWanderingTraderSpawnChance(int chance) {
        derivedWorldInfo.setWanderingTraderSpawnChance(chance);
    }

    @Override
    public void setWanderingTraderId(UUID id) {
        derivedWorldInfo.setWanderingTraderId(id);
    }

    @Override
    public void fillCrashReportCategory(CrashReportCategory p_164972_, LevelHeightAccessor p_164973_) {
        derivedWorldInfo.fillCrashReportCategory(p_164972_, p_164973_);
    }
}
