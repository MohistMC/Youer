package com.mohistmc.youer.feature.pulsegrasp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.bukkit.Bukkit;

/**
 * Server-side entity / block-entity / block / fluid tick attribution with call-stack sampling,
 * ported from observable (tasgon/observable, MPL-2.0) into plain Java for Youer.
 *
 * <p>Unlike the vanilla profiler (which only sees named phases), this records the cost of each
 * individual entity and each block position, plus a sampled stack tree showing who called the
 * tick. Data is merged into the PulseGrasp report as {@code observableEntities} /
 * {@code observableBlocks} / {@code observableStacks}.</p>
 *
 * <p>Off by default: the patched tick sites check {@link #isRunning()} first and only pay for a
 * nanoTime + map lookup while a run is active.</p>
 *
 * @author Mgazul (port), tasgon (original)
 */
public final class ObservableProfiler {

    private static final ObservableProfiler INSTANCE = new ObservableProfiler();

    /** Monotonic flag read by patched tick sites. */
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    /** Stack sampler's current attribution target. */
    private static final AtomicReference<Timing> CURRENT = new AtomicReference<>();

    /** Per-entity timing, keyed by entity identity. */
    private final Map<Entity, Timing> entities = new ConcurrentHashMap<>();
    /** Per-(dimension,pos) timing for block entities, blocks and fluids. */
    private final Map<ResourceLocation, Map<BlockPos, Timing>> blocks = new ConcurrentHashMap<>();

    private Thread samplerThread;
    private Thread serverThread;
    private long startNanos;
    private int startTick;
    private volatile int traceIntervalMs = 3;

    public static ObservableProfiler instance() {
        return INSTANCE;
    }

    public static boolean isRunning() {
        return RUNNING.get();
    }

    /** Timing record for one entity or one block position. */
    public static final class Timing {
        public long timeNanos;
        public int ticks;
        public String name = "";
        public final TraceNode traces = new TraceNode("root", "root");

        public Timing(String name) {
            this.name = name;
        }

        public double avgNanos() {
            return ticks == 0 ? 0 : (double) timeNanos / ticks;
        }
    }

    /** Mutable stack tree node, mirroring observable's TraceMap. */
    public static final class TraceNode {
        public String className;
        public String methodName;
        public int count;
        public final Map<String, TraceNode> children = new ConcurrentHashMap<>();

        public TraceNode(String className, String methodName) {
            this.className = className;
            this.methodName = methodName;
        }

        /** Adds a stack (already ordered leaf-to-root) under this node. */
        public void add(List<StackTraceElement> stack) {
            TraceNode node = this;
            node.count++;
            // observable stores leaf-first then walks; we iterate root-to-leaf for a natural tree
            for (int i = stack.size() - 1; i >= 0; i--) {
                StackTraceElement el = stack.get(i);
                String key = el.getClassName() + '#' + el.getMethodName();
                node = node.children.computeIfAbsent(key, k -> new TraceNode(el.getClassName(), el.getMethodName()));
                node.count++;
            }
        }

        /**
         * observable_web-compatible shape: {@code className} / {@code methodName} / {@code count} /
         * {@code children}, so the report can be fed straight into the web UI's ranking pages.
         */
        public JsonObject toJson(int limit) {
            JsonObject out = new JsonObject();
            out.addProperty("className", this.className);
            out.addProperty("methodName", this.methodName);
            out.addProperty("count", this.count);
            List<TraceNode> kids = new ArrayList<>(this.children.values());
            kids.sort(Comparator.comparingInt((TraceNode n) -> n.count).reversed());
            if (!kids.isEmpty()) {
                JsonArray arr = new JsonArray();
                for (int i = 0; i < Math.min(limit, kids.size()); i++) {
                    arr.add(kids.get(i).toJson(limit));
                }
                out.add("children", arr);
            }
            return out;
        }
    }

    /** Start collecting. Called from PulseGrasp.startGrasp(). */
    public void start(net.minecraft.server.MinecraftServer server) {
        this.entities.clear();
        this.blocks.clear();
        this.serverThread = server != null ? server.getRunningThread() : Thread.currentThread();
        this.startNanos = System.nanoTime();
        this.startTick = server != null ? server.getTickCount() : 0;
        RUNNING.set(true);
        this.samplerThread = new Thread(this::sampleLoop, "PulseGrasp-ObservableSampler");
        this.samplerThread.setDaemon(true);
        this.samplerThread.start();
    }

    /** Stop collecting and return the sampler thread. */
    public Thread stop() {
        RUNNING.set(false);
        CURRENT.set(null);
        Thread t = this.samplerThread;
        this.samplerThread = null;
        return t;
    }

    public void setTraceIntervalMs(int ms) {
        this.traceIntervalMs = Math.max(1, ms);
    }

    private void sampleLoop() {
        Thread target = this.serverThread;
        if (target == null) {
            return;
        }
        while (RUNNING.get()) {
            try {
                Timing current = CURRENT.get();
                if (current != null) {
                    current.traces.add(List.of(target.getStackTrace()));
                }
                Thread.sleep(traceIntervalMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Throwable ignored) {
                // stack sampling must never disrupt the server
            }
        }
    }

    // ---- patched tick-site entry points -----------------------------------------------------
    // The patched sites keep the original tick() call as a direct instruction so mod mixins
    // targeting those INVOKE points still apply; timing is bracketed with begin/end instead
    // of a Runnable lambda.

    public static Timing beginEntityTick(Entity entity) {
        if (!RUNNING.get()) {
            return null;
        }
        Timing t = INSTANCE.entities.computeIfAbsent(entity, e -> new Timing(
                BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()));
        CURRENT.set(t);
        return t;
    }

    public static Timing beginBlockEntityTick(TickingBlockEntity be, Level level) {
        if (!RUNNING.get()) {
            return null;
        }
        Timing t = INSTANCE.blockTiming(level.dimension().location(), be.getPos(), be.getType());
        CURRENT.set(t);
        return t;
    }

    public static Timing beginBlockTick(ServerLevel level, BlockPos pos, BlockState state) {
        if (!RUNNING.get()) {
            return null;
        }
        Timing t = INSTANCE.blockTiming(level.dimension().location(), pos, state.getBlock());
        CURRENT.set(t);
        return t;
    }

    public static Timing beginFluidTick(ServerLevel level, BlockPos pos, FluidState state) {
        if (!RUNNING.get()) {
            return null;
        }
        Timing t = INSTANCE.blockTiming(level.dimension().location(), pos, state.getType());
        CURRENT.set(t);
        return t;
    }

    public static void endTick(Timing timing, long startNanos) {
        if (timing == null) {
            return;
        }
        timing.timeNanos += System.nanoTime() - startNanos;
        timing.ticks++;
        CURRENT.set(null);
    }

    private Timing blockTiming(ResourceLocation dim, BlockPos pos, Object keySource) {
        Map<BlockPos, Timing> map = this.blocks.computeIfAbsent(dim, d -> new ConcurrentHashMap<>());
        return map.computeIfAbsent(pos.immutable(), p -> new Timing(String.valueOf(keySource)));
    }

    // ---- report export ----------------------------------------------------------------------

    /**
     * Full profile in the exact shape observable_web's {@code Profile} expects:
     * {@code entities[dim] / blocks[dim]} of entries with {@code position, type, rate, ticks, traces},
     * plus global {@code ticks}. Feed this straight into the web UI.
     */
    public JsonObject profileJson() {
        JsonObject out = new JsonObject();
        out.add("entities", entitiesJson());
        out.add("blocks", blocksJson());
        out.addProperty("ticks", globalTicks());
        return out;
    }

    /** Global tick count of the last run. */
    public int globalTicks() {
        net.minecraft.server.MinecraftServer server = net.minecraft.server.MinecraftServer.getServer();
        int now = server != null ? server.getTickCount() : this.startTick;
        return Math.max(1, now - this.startTick);
    }

    /** Entities grouped by dimension, observable_web Entry shape. */
    public JsonObject entitiesJson() {
        JsonObject byDim = new JsonObject();
        Map<ResourceLocation, List<JsonObject>> grouped = new HashMap<>();
        for (Map.Entry<Entity, Timing> e : this.entities.entrySet()) {
            Entity entity = e.getKey();
            if (entity == null || entity.isRemoved()) {
                continue;
            }
            Timing t = e.getValue();
            ResourceLocation dim = entity.level().dimension().location();
            JsonObject o = entry(t, entity.blockPosition());
            grouped.computeIfAbsent(dim, d -> new ArrayList<>()).add(o);
        }
        return toArrayByDim(grouped);
    }

    /** Blocks / block entities / fluids grouped by dimension, observable_web Entry shape. */
    public JsonObject blocksJson() {
        Map<ResourceLocation, List<JsonObject>> grouped = new HashMap<>();
        for (Map.Entry<ResourceLocation, Map<BlockPos, Timing>> d : this.blocks.entrySet()) {
            List<JsonObject> list = new ArrayList<>();
            for (Map.Entry<BlockPos, Timing> e : d.getValue().entrySet()) {
                list.add(entry(e.getValue(), e.getKey()));
            }
            grouped.put(d.getKey(), list);
        }
        return toArrayByDim(grouped);
    }

    /** Aggregate sampled stacks from all targets. */
    public JsonObject stacksJson() {
        TraceNode root = new TraceNode("root", "root");
        for (Timing t : this.entities.values()) {
            merge(root, t.traces);
        }
        for (Map<BlockPos, Timing> map : this.blocks.values()) {
            for (Timing t : map.values()) {
                merge(root, t.traces);
            }
        }
        return root.toJson(8);
    }

    private static JsonObject toArrayByDim(Map<ResourceLocation, List<JsonObject>> grouped) {
        JsonObject byDim = new JsonObject();
        int ticks = Math.max(1, INSTANCE.globalTicks());
        for (Map.Entry<ResourceLocation, List<JsonObject>> g : grouped.entrySet()) {
            // observable_web sorts entries by normalized rate (rate * ticks / globalTicks)
            g.getValue().sort(Comparator.comparingDouble(o ->
                    -o.get("rate").getAsDouble() * o.get("ticks").getAsLong() / ticks));
            JsonArray arr = new JsonArray();
            for (JsonObject o : g.getValue()) {
                arr.add(o);
            }
            byDim.add(g.getKey().toString(), arr);
        }
        return byDim;
    }

    private static void merge(TraceNode target, TraceNode source) {
        target.count += source.count;
        for (Map.Entry<String, TraceNode> e : source.children.entrySet()) {
            TraceNode child = target.children.computeIfAbsent(e.getKey(),
                    k -> new TraceNode(e.getValue().className, e.getValue().methodName));
            merge(child, e.getValue());
        }
    }

    /** @return an observable_web Entry: type, position{x,y,z}, rate(ns/tick), ticks, traces */
    private static JsonObject entry(Timing t, BlockPos pos) {
        JsonObject o = new JsonObject();
        o.addProperty("type", t.name);
        JsonObject position = new JsonObject();
        position.addProperty("x", pos.getX());
        position.addProperty("y", pos.getY());
        position.addProperty("z", pos.getZ());
        o.add("position", position);
        o.addProperty("rate", t.avgNanos()); // nanoseconds per tick, exactly observable's TimingData.rate
        o.addProperty("ticks", t.ticks);
        o.add("traces", t.traces.toJson(6));
        return o;
    }

    public int entityCount() {
        return this.entities.size();
    }

    public int blockCount() {
        int n = 0;
        for (Map<BlockPos, Timing> m : this.blocks.values()) {
            n += m.size();
        }
        return n;
    }
}
