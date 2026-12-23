package ca.spottedleaf.dataconverter.minecraft.versions;

import ca.spottedleaf.converter.DataConverter;
import ca.spottedleaf.converter.types.MapType;
import ca.spottedleaf.dataconverter.minecraft.MCVersions;
import ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry;
import ca.spottedleaf.dataconverter.util.NamespaceUtil;
import java.util.Set;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public final class V5122 {

    private static final int VERSION = MCVersions.V26_4_SNAPSHOT3;

    private static final Set<String> STATUSES_TO_SKIP_BLENDING = Set.of(
        "minecraft:empty",
        "minecraft:structure_starts",
        "minecraft:structure_references",
        "minecraft:noise_biomes",
        "minecraft:biomes"
    );

    private static void setBlendingData(final MapType data, final int height, final int minY) {
        final MapType blendingData = data.createEmptyMap();
        blendingData.setInt("min_section", minY >> 4);
        blendingData.setInt("max_section", (minY + height) >> 4);
        data.setMap("blending_data", blendingData);
    }

    public static void register() {
        // ConverterAddBlendingData (see V3088) for the chunk format introduced in V5116
        MCTypeRegistry.CHUNK.addStructureConverter(new DataConverter<>(VERSION) {
            @Override
            public @Nullable MapType convert(final MapType data, final long sourceVersion, final long toVersion) {
                data.remove("blending_data");
                final MapType context = data.getMap("__context");
                if (!"minecraft:overworld".equals(context == null ? null : context.getString("dimension"))) {
                    return null;
                }

                final String status = NamespaceUtil.correctNamespace(data.getString("status"));
                if (status == null) {
                    return null;
                }

                if (!STATUSES_TO_SKIP_BLENDING.contains(status)) {
                    setBlendingData(data, 384, -64);
                    return null;
                }

                final MapType retrogen = data.getMap("retrogen");
                if (retrogen == null) {
                    return null;
                }

                final String targetStatus = NamespaceUtil.correctNamespace(retrogen.getString("target_status", "empty"));
                if (!STATUSES_TO_SKIP_BLENDING.contains(targetStatus)) {
                    if (retrogen.getBoolean("has_below_zero_retrogen", false)) {
                        setBlendingData(data, 256, 0);
                    } else {
                        setBlendingData(data, 384, -64);
                    }
                }

                return null;
            }
        });
    }

    private V5122() {}
}
