package ca.spottedleaf.dataconverter.minecraft.versions;

import ca.spottedleaf.converter.DataConverter;
import ca.spottedleaf.converter.datatypes.DataWalker;
import ca.spottedleaf.converter.types.ListType;
import ca.spottedleaf.converter.types.MapType;
import ca.spottedleaf.converter.types.ObjectType;
import ca.spottedleaf.converter.util.RenameHelper;
import ca.spottedleaf.dataconverter.minecraft.MCVersions;
import ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry;
import ca.spottedleaf.dataconverter.minecraft.walkers.generic.WalkerUtils;
import ca.spottedleaf.dataconverter.util.NamespaceUtil;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public final class V5116 {

    private static final int VERSION = MCVersions.V26_3 + 93;

    private static final Set<String> STATUSES_WITHOUT_BIOMES = Set.of(
        "minecraft:empty",
        "minecraft:structure_starts",
        "minecraft:structure_references",
        "minecraft:noise_biomes"
    );

    private static final List<String> ALL_STATUSES = List.of(
        "minecraft:empty",
        "minecraft:structure_starts",
        "minecraft:structure_references",
        "minecraft:noise_biomes",
        "minecraft:biomes",
        "minecraft:terrain",
        "minecraft:features",
        "minecraft:initialize_light",
        "minecraft:light",
        "minecraft:spawn",
        "minecraft:full"
    );

    private static ListType collectStatusesToRerun(final MapType data, final String status, final String targetStatus, final boolean alwaysIncludeBiomes) {
        final ListType ret = data.createEmptyList();
        boolean collect = false;
        for (final String rerunStatus : ALL_STATUSES) {
            if (collect || (alwaysIncludeBiomes && "minecraft:biomes".equals(rerunStatus))) {
                ret.addString(rerunStatus);
            }
            if (rerunStatus.equals(targetStatus)) {
                break;
            }
            if (rerunStatus.equals(status)) {
                collect = true;
            }
        }
        return ret;
    }

    static void walkChunk(final MapType data, final long fromVersion, final long toVersion) {
        WalkerUtils.convertList(MCTypeRegistry.ENTITY, data, "entities", fromVersion, toVersion);
        WalkerUtils.convertList(MCTypeRegistry.TILE_ENTITY, data, "block_entities", fromVersion, toVersion);

        WalkerUtils.convertListPath(MCTypeRegistry.BLOCK_NAME, data, "block_ticks", "i", fromVersion, toVersion);
        WalkerUtils.convertListPath(MCTypeRegistry.BLOCK_NAME, data.getMap("UpgradeData"), "neighbor_block_ticks", "i", fromVersion, toVersion);

        final ListType sections = data.getListUnchecked("sections");
        if (sections != null) {
            for (int i = 0, len = sections.size(); i < len; ++i) {
                final MapType section = sections.getMap(i, null);
                if (section == null) {
                    continue;
                }

                WalkerUtils.convertList(MCTypeRegistry.BIOME, section.getMap("biomes"), "palette", fromVersion, toVersion);
                WalkerUtils.convertList(MCTypeRegistry.BIOME, section.getMap("noise_biomes"), "palette", fromVersion, toVersion);
                WalkerUtils.convertList(MCTypeRegistry.BLOCK_STATE, section.getMap("block_states"), "palette", fromVersion, toVersion);
            }
        }

        WalkerUtils.convertValues(MCTypeRegistry.STRUCTURE_FEATURE, data.getMap("structures"), "starts", fromVersion, toVersion);
    }

    public static void register() {
        MCTypeRegistry.CHUNK.addStructureConverter(new DataConverter<>(VERSION) {
            @Override
            public @Nullable MapType convert(final MapType data, final long sourceVersion, final long toVersion) {
                final ListType sections = data.getList("sections", ObjectType.MAP);
                if (sections != null) {
                    for (int i = 0, len = sections.size(); i < len; ++i) {
                        final MapType section = sections.getMap(i);
                        final MapType biomes = section.getMap("biomes");
                        section.remove("biomes");
                        if (biomes != null) {
                            section.setMap("noise_biomes", biomes);
                        }
                    }
                }

                RenameHelper.renameSingle(data, "Status", "status");
                RenameHelper.renameSingle(data, "below_zero_retrogen", "retrogen");

                String status = NamespaceUtil.correctNamespace(data.getString("status", "minecraft:empty"));
                if ("minecraft:biomes".equals(status)) {
                    status = "minecraft:noise_biomes";
                    data.setString("status", status);
                }

                // Chunks past the old biomes status need to have the new biomes status rerun
                final boolean needsBiomesFixing = !STATUSES_WITHOUT_BIOMES.contains(status);
                final MapType retrogen = data.getMap("retrogen");
                if (retrogen != null) {
                    final String targetStatus = NamespaceUtil.correctNamespace(retrogen.getString("target_status", "minecraft:empty"));
                    retrogen.setList("statuses_to_rerun", collectStatusesToRerun(data, status, targetStatus, needsBiomesFixing));
                    retrogen.setBoolean("has_below_zero_retrogen", true);
                } else if (needsBiomesFixing) {
                    final ListType statusesToRerun = data.createEmptyList();
                    statusesToRerun.addString("minecraft:biomes");

                    final MapType newRetrogen = data.createEmptyMap();
                    newRetrogen.setList("statuses_to_rerun", statusesToRerun);
                    newRetrogen.setString("target_status", status);
                    data.setMap("retrogen", newRetrogen);
                }
                if (needsBiomesFixing) {
                    data.setString("status", "minecraft:noise_biomes");
                }

                return null;
            }
        });

        // previous version: 2843
        MCTypeRegistry.CHUNK.addStructureWalker(VERSION, new DataWalker<>() {
            @Override
            public @Nullable MapType walk(final MapType data, final long fromVersion, final long toVersion) {
                walkChunk(data, fromVersion, toVersion);
                return null;
            }
        });
    }

    private V5116() {}
}
