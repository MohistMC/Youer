package com.mohistmc.youer.feature.world;

import com.mohistmc.youer.api.WorldAPI;
import net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.border.WorldBorder;
import org.bukkit.World;

public final class WorldBorderManager {

    private WorldBorderManager() {
    }

    /**
     * Sets the border size of a world, raising only that world's absolute max size
     * when the requested border would otherwise be clamped by max-world-size.
     *
     * @return false if a plugin cancelled the border change
     */
    public static boolean setBorderSize(World world, double size) {
        ServerLevel level = WorldAPI.getServerLevel(world);
        if (level == null) {
            return false;
        }
        WorldBorder border = level.getWorldBorder();
        border.setSize(size);
        if (Math.abs(border.getSize() - size) > 1.0E-6D) {
            return false;
        }
        applyAbsoluteMaxSize(level, border.getCenterX(), border.getCenterZ(), size);
        broadcastInitialize(level, border);
        return true;
    }

    public static boolean exceedsVanillaLimit(World world, double size) {
        ServerLevel level = WorldAPI.getServerLevel(world);
        if (level == null) {
            return false;
        }
        WorldBorder border = level.getWorldBorder();
        return requiredAbsoluteMaxSize(border.getCenterX(), border.getCenterZ(), size) > serverAbsoluteMax();
    }

    public static void resetBorderLimit(World world) {
        ServerLevel level = WorldAPI.getServerLevel(world);
        if (level == null) {
            return;
        }
        WorldBorder border = level.getWorldBorder();
        int serverMax = serverAbsoluteMax();
        if (border.getAbsoluteMaxSize() != serverMax) {
            border.setAbsoluteMaxSize(serverMax);
        }
        broadcastInitialize(level, border);
    }

    private static void applyAbsoluteMaxSize(ServerLevel level, double centerX, double centerZ, double targetSize) {
        int required = Math.max(serverAbsoluteMax(), requiredAbsoluteMaxSize(centerX, centerZ, targetSize));
        WorldBorder border = level.getWorldBorder();
        if (border.getAbsoluteMaxSize() != required) {
            border.setAbsoluteMaxSize(required);
        }
    }

    private static int serverAbsoluteMax() {
        MinecraftServer server = MinecraftServer.getServer();
        return server != null ? server.getAbsoluteMaxWorldSize() : 29999984;
    }

    public static void ensureAbsoluteMaxSize(World world, double centerX, double centerZ, double targetSize) {
        ServerLevel level = WorldAPI.getServerLevel(world);
        if (level != null) {
            ensureAbsoluteMaxSize(level, centerX, centerZ, targetSize);
        }
    }

    private static void ensureAbsoluteMaxSize(ServerLevel level, double centerX, double centerZ, double targetSize) {
        WorldBorder border = level.getWorldBorder();
        int required = requiredAbsoluteMaxSize(centerX, centerZ, targetSize);
        if (required > border.getAbsoluteMaxSize()) {
            border.setAbsoluteMaxSize(required);
        }
    }

    public static void prepareOnLoad(ServerLevel level, WorldBorder.Settings settings) {
        if (level == null || settings == null || !WorldConfig.isBorderIgnoreMax(level.getWorld().getName())) {
            return;
        }
        double targetSize = settings.getSizeLerpTime() > 0L
                ? Math.max(settings.getSize(), settings.getSizeLerpTarget())
                : settings.getSize();
        ensureAbsoluteMaxSize(level, settings.getCenterX(), settings.getCenterZ(), targetSize);
    }

    private static int requiredAbsoluteMaxSize(double centerX, double centerZ, double targetSize) {
        double needed = Math.max(Math.abs(centerX), Math.abs(centerZ)) + targetSize / 2.0D;
        long required = (long) Math.ceil(needed);
        long cap = (long) WorldBorder.MAX_CENTER_COORDINATE;
        if (required > cap) {
            required = cap;
        }
        if (required < 0L) {
            return 0;
        }
        return (int) Math.min(required, Integer.MAX_VALUE);
    }

    private static void broadcastInitialize(ServerLevel level, WorldBorder border) {
        MinecraftServer server = MinecraftServer.getServer();
        if (server != null && server.getPlayerList() != null) {
            server.getPlayerList().broadcastAll(new ClientboundInitializeBorderPacket(border), level);
        }
    }
}
