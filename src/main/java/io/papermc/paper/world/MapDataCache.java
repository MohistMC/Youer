package io.papermc.paper.world;

import ca.spottedleaf.concurrentutil.lock.Notifier;
import ca.spottedleaf.concurrentutil.map.concurrent.ints.ConcurrentChainedInt2ReferenceHashTable;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.bukkit.event.server.MapInitializeEvent;
import org.jspecify.annotations.Nullable;

public final class MapDataCache {

    private final MinecraftServer server;
    private final ConcurrentChainedInt2ReferenceHashTable<LoadedMap> loaded = new ConcurrentChainedInt2ReferenceHashTable<>();
    private final ConcurrentChainedInt2ReferenceHashTable<UnloadedMap> unloaded = new ConcurrentChainedInt2ReferenceHashTable<>();
    private final ReferenceQueue<MapItemSavedData> collectedMaps = new ReferenceQueue<>();

    public MapDataCache(final MinecraftServer server) {
        this.server = server;
    }

    public @Nullable MapItemSavedData get(final MapId id) {
        while (true) {
            final LoadedMap map = this.getOrLoad(id);
            map.awaitInitialized();
            if (map.markUsed()) {
                return map.data;
            }
            Thread.onSpinWait();
        }
    }

    public void set(final MapId id, final MapItemSavedData data) {
        data.id = id;
        final LoadedMap map = new LoadedMap(data);
        map.initialization = new Initialization(Thread.currentThread(), new Notifier(true));
        this.loaded.compute(id.id(), (key, previous) -> {
            this.unloaded.remove(key);
            this.storage().set(MapItemSavedData.type(id), data);
            return map;
        });

        try {
            new MapInitializeEvent(data.mapView).callEvent();
        } finally {
            map.finishInitializing();
        }
    }

    public void markDirty(final MapItemSavedData data) {
        data.setDirty();
        this.markUsed(data);
    }

    public void markUsed(final MapItemSavedData data) {
        if (data.id != null) {
            this.get(data.id);
        }
    }

    private LoadedMap getOrLoad(final MapId id) {
        final LoadedMap existing = this.loaded.get(id.id());
        if (existing != null) {
            return existing;
        }

        final boolean[] readFromDisk = {false};
        final LoadedMap map = this.loaded.computeIfAbsent(id.id(), key -> {
            final MapItemSavedData stillReferenced = this.takeUnloaded(key);
            if (stillReferenced != null) {
                this.storage().cache.put(MapItemSavedData.type(id), Optional.of(stillReferenced));
                return new LoadedMap(stillReferenced);
            }
            readFromDisk[0] = true;
            final LoadedMap read = new LoadedMap(this.storage().get(MapItemSavedData.type(id)));
            if (read.data != null) {
                read.initialization = new Initialization(Thread.currentThread(), new Notifier(true));
            }
            return read;
        });

        if (readFromDisk[0] && map.data != null) {
            try {
                map.data.id = id;
                new MapInitializeEvent(map.data.mapView).callEvent();
            } finally {
                map.finishInitializing();
            }
        }
        return map;
    }

    private @Nullable MapItemSavedData takeUnloaded(final int id) {
        final UnloadedMap unloadedMap = this.unloaded.remove(id);
        return unloadedMap == null ? null : unloadedMap.get();
    }

    public void unloadUnused() {
        this.forgetCollectedMaps();
        if (this.storage().hasPendingWrites()) {
            return;
        }

        for (final ConcurrentChainedInt2ReferenceHashTable.TableEntry<LoadedMap> entry : this.loaded) {
            final LoadedMap map = entry.getValue();
            if (map.checkAndResetUsed()) {
                continue;
            }
            if (map.data != null && !canUnload(map.data)) {
                continue;
            }
            if (map.tryMarkUnloading()) {
                this.unload(entry.getKey(), map);
            }
        }
    }

    private static boolean canUnload(final MapItemSavedData data) {
        synchronized (data) {
            return !data.isDirty()
                && !data.isExplorerMap
                && data.carriedBy.isEmpty()
                && data.mapView.hasOnlyDefaultRenderer();
        }
    }

    private void unload(final int id, final LoadedMap map) {
        if (map.data != null) {
            this.unloaded.put(id, new UnloadedMap(id, map.data, this.collectedMaps));
        }
        this.storage().cache.remove(MapItemSavedData.type(new MapId(id)), Optional.ofNullable(map.data));
        this.loaded.remove(id, map);
    }

    private void forgetCollectedMaps() {
        Reference<? extends MapItemSavedData> collected;
        while ((collected = this.collectedMaps.poll()) != null) {
            final UnloadedMap unloadedMap = (UnloadedMap) collected;
            this.unloaded.remove(unloadedMap.id, unloadedMap);
        }
    }

    private SavedDataStorage storage() {
        return this.server.getDataStorage();
    }

    private static final class LoadedMap {
        private final @Nullable MapItemSavedData data;
        private volatile boolean used = true;
        private volatile boolean unloading;
        private volatile @Nullable Initialization initialization;

        private LoadedMap(final @Nullable MapItemSavedData data) {
            this.data = data;
        }

        private void awaitInitialized() {
            final Initialization initialization = this.initialization;
            if (initialization != null && initialization.thread() != Thread.currentThread()) {
                initialization.done().waitUntilReady();
            }
        }

        private void finishInitializing() {
            final Initialization initialization = this.initialization;
            this.initialization = null;
            initialization.done().notifyThreads();
        }

        private boolean markUsed() {
            this.used = true;
            return !this.unloading;
        }

        private boolean checkAndResetUsed() {
            if (this.used) {
                this.used = false;
                return true;
            }
            return false;
        }

        private boolean tryMarkUnloading() {
            this.unloading = true;
            if (this.used) {
                this.unloading = false;
                return false;
            }
            return true;
        }
    }

    private record Initialization(Thread thread, Notifier done) {
    }

    private static final class UnloadedMap extends WeakReference<MapItemSavedData> {
        private final int id;

        private UnloadedMap(final int id, final MapItemSavedData data, final ReferenceQueue<MapItemSavedData> queue) {
            super(data, queue);
            this.id = id;
        }
    }
}
