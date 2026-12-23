package ca.spottedleaf.dataconverter.minecraft.versions;

import ca.spottedleaf.dataconverter.minecraft.MCVersions;
import ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry;
import ca.spottedleaf.dataconverter.minecraft.walkers.itemstack.DataWalkerItems;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class V5121 {

    private static final int VERSION = MCVersions.V26_4_SNAPSHOT2 + 1;

    public static void register() {
        // frostbite is a simple entity
        MCTypeRegistry.ENTITY.addWalker(VERSION, "minecraft:ice_ball", new DataWalkerItems("Item"));
    }

    private V5121() {}
}
