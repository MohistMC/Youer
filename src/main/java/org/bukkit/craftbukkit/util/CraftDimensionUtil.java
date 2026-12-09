package org.bukkit.craftbukkit.util;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;

public final class CraftDimensionUtil {

    private CraftDimensionUtil() {
    }

    public static ResourceKey<Level> getMainDimensionKey(Level world) {
        if (world.dimension() == Level.OVERWORLD) {
            return Level.OVERWORLD;
        } else if (world.dimension() == Level.NETHER) {
            return Level.NETHER;
        } else if (world.dimension() == Level.END) {
            return Level.END;
        }

        return world.dimension();
    }
}
