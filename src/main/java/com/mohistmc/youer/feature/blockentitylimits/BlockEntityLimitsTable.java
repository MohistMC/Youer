package com.mohistmc.youer.feature.blockentitylimits;

import java.util.List;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Immutable {@code BlockEntityType -> per chunk limit} snapshot for a single world.
 *
 * <p>Built once per world (and once more after every config reload), read on the block entity add/remove path
 * and never from the tick path, so plain arrays plus a linear {@link #indexOf(BlockEntityType)} scan (a handful
 * of reference compares) beat any hash map here.</p>
 *
 * @author Mgazul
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

    /**
     * @param types      monitored types
     * @param names      registry names of {@code types}, kept for messages and the GUI
     * @param limits     freeze threshold per type
     * @param hysteresis resume once the count drops to {@code limit - hysteresis}
     */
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
     * @return the index of {@code type}, or {@code -1} when the type is not monitored in this world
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
