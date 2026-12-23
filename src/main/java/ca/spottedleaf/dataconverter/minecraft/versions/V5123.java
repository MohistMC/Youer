package ca.spottedleaf.dataconverter.minecraft.versions;

import ca.spottedleaf.converter.datatypes.DataWalker;
import ca.spottedleaf.converter.types.MapType;
import ca.spottedleaf.dataconverter.minecraft.MCVersions;
import ca.spottedleaf.dataconverter.minecraft.converters.helpers.ConverterAbstractStringValueTypeRename;
import ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry;
import ca.spottedleaf.dataconverter.minecraft.hooks.DataHookValueTypeEnforceNamespaced;
import ca.spottedleaf.dataconverter.minecraft.walkers.generic.WalkerUtils;
import java.util.Map;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public final class V5123 {

    private static final int VERSION = MCVersions.V26_4_SNAPSHOT3 + 1;

    private static final Map<String, String> FLUID_RENAMES = Map.of(
        "minecraft:flowing_water", "minecraft:water",
        "minecraft:flowing_lava", "minecraft:lava"
    );

    public static void register() {
        MCTypeRegistry.FLUID_NAME.addStructureHook(VERSION, new DataHookValueTypeEnforceNamespaced());
        ConverterAbstractStringValueTypeRename.register(VERSION, MCTypeRegistry.FLUID_NAME, FLUID_RENAMES::get);

        // previous version: 5116
        MCTypeRegistry.CHUNK.addStructureWalker(VERSION, new DataWalker<>() {
            @Override
            public @Nullable MapType walk(final MapType data, final long fromVersion, final long toVersion) {
                V5116.walkChunk(data, fromVersion, toVersion);

                WalkerUtils.convertListPath(MCTypeRegistry.FLUID_NAME, data, "fluid_ticks", "i", fromVersion, toVersion);
                WalkerUtils.convertListPath(MCTypeRegistry.FLUID_NAME, data.getMap("UpgradeData"), "neighbor_fluid_ticks", "i", fromVersion, toVersion);

                return null;
            }
        });
    }

    private V5123() {}
}
