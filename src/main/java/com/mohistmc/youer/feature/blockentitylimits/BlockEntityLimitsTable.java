package com.mohistmc.youer.feature.blockentitylimits;

import java.util.List;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Immutable per-world snapshot of monitored block entity types and limits.
 */
public final class BlockEntityLimitsTable {

    public static final BlockEntityLimitsTable EMPTY =
            new BlockEntityLimitsTable(new BlockEntityType<?>[0], new String[0], new int[0], new int[0]);

    private final BlockEntityType<?>[] types;
    private final String[] names;
    private final int[] limits;
    private final int[] resumeAt;

    private BlockEntityLimitsTable(BlockEntityType<?>[] types, String[] names, int[] limits, int[] resumeAt) {
        this.types = types;
        this.names = names;
        this.limits = limits;
        this.resumeAt = resumeAt;
    }

    public static BlockEntityLimitsTable of(List<BlockEntityType<?>> types, List<String> names, List<Integer> limits, int hysteresis) {
        int size = types.size();
        BlockEntityType<?>[] typeArray = types.toArray(new BlockEntityType<?>[0]);
        String[] nameArray = names.toArray(new String[0]);
        int[] limitArray = new int[size];
        int[] resumeArray = new int[size];
        for (int i = 0; i < size; i++) {
            int limit = limits.get(i);
            limitArray[i] = limit;
            resumeArray[i] = Math.max(0, limit - hysteresis);
        }
        return new BlockEntityLimitsTable(typeArray, nameArray, limitArray, resumeArray);
    }

    public boolean isEmpty() {
        return this.types.length == 0;
    }

    public int size() {
        return this.types.length;
    }

    public BlockEntityType<?> typeAt(int index) {
        return this.types[index];
    }

    public String nameAt(int index) {
        return this.names[index];
    }

    public int limitAt(int index) {
        return this.limits[index];
    }

    public int resumeAt(int index) {
        return this.resumeAt[index];
    }

    /**
     * Returns the index of type, or -1 if not monitored.
     */
    public int indexOf(BlockEntityType<?> type) {
        BlockEntityType<?>[] local = this.types;
        for (int i = 0; i < local.length; i++) {
            if (local[i] == type) {
                return i;
            }
        }
        return -1;
    }
}
