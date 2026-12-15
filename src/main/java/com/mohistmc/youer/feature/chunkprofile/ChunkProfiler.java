package com.mohistmc.youer.feature.chunkprofile;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

/**
 * Per-level, per-chunk tick cost accumulator behind {@code /shows chunk}.
 *
 * <p>Cost model: one sampled tick every {@link #SAMPLE_INTERVAL_TICKS} ticks measures the three
 * things that make a chunk expensive — its block entities, its entities, and the chunk tick itself
 * (thunder, ice/snow, random ticks). Everything is attributed to a {@link net.minecraft.world.level.ChunkPos}
 * packed as a {@code long}, so the hot path does one map update per measured unit and nothing else.</p>
 *
 * <p>Why duty cycling: timing every unit on every tick would cost several hundred microseconds per
 * tick on a busy server. Sampling 1 tick in 20 keeps that at roughly 0.01% while the 120-sample
 * window (2 minutes) still produces a stable ranking.</p>
 *
 * @author Mgazul
 */
public final class ChunkProfiler {

    /** One sampled tick every N ticks — 20 ticks is about one second at 20 tps. */
    public static final int SAMPLE_INTERVAL_TICKS = 20;
    /** Samples collected before the window is frozen into a snapshot. */
    private static final int WINDOW_SAMPLES = 120;
    /** A still filling window is only shown once it holds this many samples. */
    private static final int MIN_PARTIAL_SAMPLES = 20;

    /** Nanos accumulated during the sampled tick that is running right now. */
    private final Long2LongOpenHashMap current = new Long2LongOpenHashMap();
    /** Nanos accumulated over the window being filled. */
    private final Long2LongOpenHashMap window = new Long2LongOpenHashMap();
    /** Last completed window; kept so the view never goes empty while a new window fills. */
    private Long2LongOpenHashMap snapshot;

    private int windowSamples;
    private int snapshotSamples;
    private boolean sampling;
    /** Off-stack stamp keeps the vanilla local variable table intact for mixin captures. */
    private long chunkTickStart;

    /** Called once per level tick; decides whether this tick is a sampled one. */
    public void beginSample(long gameTime) {
        this.sampling = gameTime % SAMPLE_INTERVAL_TICKS == 0L;
        if (this.sampling && !this.current.isEmpty()) {
            this.current.clear();
        }
    }

    /** Called at the end of a level tick; folds the sampled tick into the window. */
    public void endSample() {
        if (!this.sampling) {
            return;
        }
        this.sampling = false;
        for (Long2LongMap.Entry entry : this.current.long2LongEntrySet()) {
            long key = entry.getLongKey();
            this.window.put(key, this.window.get(key) + entry.getLongValue());
        }
        this.windowSamples++;
        if (this.windowSamples >= WINDOW_SAMPLES) {
            this.snapshot = new Long2LongOpenHashMap(this.window);
            this.snapshotSamples = this.windowSamples;
            this.window.clear();
            this.windowSamples = 0;
        }
    }

    /**
     * @return a {@link System#nanoTime()} stamp to hand back to one of the {@code record*} methods,
     *         or {@code 0} when this tick is not sampled — the call sites then skip the timing
     */
    public long startUnit() {
        return this.sampling ? System.nanoTime() : 0L;
    }

    public void recordBlockEntity(long chunkKey, long startNanos) {
        this.record(chunkKey, startNanos);
    }

    public void recordEntity(long chunkKey, long startNanos) {
        this.record(chunkKey, startNanos);
    }

    public void startChunkTick() {
        this.chunkTickStart = this.startUnit();
    }

    public void recordChunkTick(long chunkKey, long startNanos) {
        this.record(chunkKey, startNanos);
    }

    public void recordChunkTick(long chunkKey) {
        this.record(chunkKey, this.chunkTickStart);
    }

    private void record(long chunkKey, long startNanos) {
        if (startNanos == 0L) {
            return;
        }
        long delta = System.nanoTime() - startNanos;
        if (delta <= 0L) {
            return;
        }
        this.current.put(chunkKey, this.current.get(chunkKey) + delta);
    }

    /**
     * @return the data to display: the window once it has enough samples, otherwise the last
     *         complete window, otherwise the freshly started one
     */
    public Long2LongMap view() {
        if (this.windowSamples >= MIN_PARTIAL_SAMPLES) {
            return this.window;
        }
        if (this.snapshot != null) {
            return this.snapshot;
        }
        return this.window;
    }

    /** @return how many sampled ticks the data in {@link #view()} covers */
    public int samples() {
        if (this.windowSamples >= MIN_PARTIAL_SAMPLES) {
            return this.windowSamples;
        }
        if (this.snapshot != null) {
            return this.snapshotSamples;
        }
        return this.windowSamples;
    }
}
