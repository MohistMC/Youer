package ca.spottedleaf.dataconverter.minecraft.versions;

import ca.spottedleaf.converter.DataConverter;
import ca.spottedleaf.converter.types.MapType;
import ca.spottedleaf.dataconverter.minecraft.MCVersions;
import ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public final class V5138 {

    private static final int VERSION = MCVersions.V26_4_1_RC2;

    public static void register() {
        MCTypeRegistry.CHUNK.addStructureConverter(new DataConverter<>(VERSION) {
            @Override
            public @Nullable MapType convert(final MapType data, final long sourceVersion, final long toVersion) {
                final MapType heightmaps = data.getMap("Heightmaps");
                if (heightmaps != null) {
                    heightmaps.remove("WORLD_SURFACE");
                    heightmaps.remove("OCEAN_FLOOR");
                    heightmaps.remove("MOTION_BLOCKING");
                    heightmaps.remove("MOTION_BLOCKING_NO_LEAVES");
                }
                return null;
            }
        });
    }

    private V5138() {}
}
