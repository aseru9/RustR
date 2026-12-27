package net.rustr.engine;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.lang.ref.Cleaner;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.rustr.CommonConfig;
import net.rustr.compat.CompatRegistry;
import net.rustr.nativecore.RustBridge;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.rustr.duck.DataLayerCompactAccess;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class ColdSectionPool {
    public interface CompactableSection {
        boolean rr$isCompacted();

        long rr$getLastAccessTick();

        void rr$touchAccessTick(long tick);

        boolean rr$compact(long key);

        boolean rr$release();
    }

    private static final Cleaner CLEANER = Cleaner.create();
    private static final AtomicLong KEY_GEN = new AtomicLong(1L);
    private static final AtomicLong REGION_ID_GEN = new AtomicLong(1L);
    private static final Field VISIBLE_CHUNK_MAP = resolveVisibleChunkMap();
    private static final boolean COMPAT_DISABLED = CompatRegistry.conflictReasonForConfigKey("coldChunkCompaction") != null;
    private static final Map<Object, Integer> DIMENSION_CURSORS = new HashMap<>(8);
    private static volatile long serverTick = 0L;
    private static volatile boolean pressureRequested = false;
    private static long nextSweepTick = 60L;

    private ColdSectionPool() {
    }

    public static long currentTick() {
        return serverTick;
    }

    public static long nextKey() {
        long k = KEY_GEN.getAndIncrement();
        return k != 0L ? k : KEY_GEN.getAndIncrement();
    }

    public static long nextRegionId() {
        long id = REGION_ID_GEN.getAndIncrement();
        return id != 0L ? id : REGION_ID_GEN.getAndIncrement();
    }

    public static AtomicBoolean trackOffHeapKey(Object owner, long key) {
        AtomicBoolean active = new AtomicBoolean(true);
        CLEANER.register(owner, new ReleaseAction(key, active));
        return active;
    }

    private static final class ReleaseAction implements Runnable {
        private final long key;
        private final AtomicBoolean active;

        private ReleaseAction(long key, AtomicBoolean active) {
            this.key = key;
            this.active = active;
        }

        @Override
        public void run() {
            if (this.active.compareAndSet(true, false)) {
                RustBridge.releaseSection(this.key);
            }
        }
    }

    public static void requestPressureSweep() {
        pressureRequested = true;
    }

    public static void clearAll() {
        RustBridge.clearSections();
        RustBridge.clearRegionCache();
        DIMENSION_CURSORS.clear();
        pressureRequested = false;
        serverTick = 0L;
        nextSweepTick = 60L;
    }

    public static void releaseChunk(ChunkAccess chunk) {
        if (chunk == null) {
            return;
        }
        LevelChunkSection[] sections = chunk.getSections();
        if (sections == null) {
            return;
        }
        for (LevelChunkSection section : sections) {
            if (section instanceof CompactableSection c) {
                c.rr$release();
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static void onServerTick(ServerTickEvent.Post event) {
        if (COMPAT_DISABLED) {
            pressureRequested = false;
            return;
        }
        long now = ++serverTick;
        if (!CommonConfig.coldChunkCompaction) {
            pressureRequested = false;
            return;
        }
        if (!pressureRequested && now < nextSweepTick) {
            return;
        }
        if (VISIBLE_CHUNK_MAP == null || event.getServer() == null) {
            nextSweepTick = now + 80L;
            return;
        }

        double heapRatio = MemoryGuardian.currentHeapRatio();
        boolean dedicated = event.getServer().isDedicatedServer();
        if (!dedicated && heapRatio < 0.82 && MemoryGuardian.isInWorldJoinGraceWindow()) {
            nextSweepTick = now + 40L;
            return;
        }
        if (!dedicated && !pressureRequested && heapRatio < HardwareProfile.coldCompactStartRatio()) {
            nextSweepTick = now + 60L;
            return;
        }
        if (!event.hasTime() && heapRatio < 0.78) {
            return;
        }

        boolean highPressure = pressureRequested || heapRatio >= 0.72;
        boolean lowPressure = !highPressure && heapRatio < 0.35;
        pressureRequested = false;
        int chunkBudget = lowPressure ? 6 : HardwareProfile.coldChunkBudget(highPressure);
        int holderBudget = highPressure ? 512 : (lowPressure ? 128 : 256);
        long idleThreshold = heapRatio >= 0.80 ? 80L : (highPressure ? 140L : 240L);

        for (ServerLevel level : event.getServer().getAllLevels()) {
            if (chunkBudget <= 0 || holderBudget <= 0) {
                break;
            }
            try {
                ChunkMap map = level.getChunkSource().chunkMap;
                Long2ObjectLinkedOpenHashMap<ChunkHolder> visible =
                    (Long2ObjectLinkedOpenHashMap<ChunkHolder>)VISIBLE_CHUNK_MAP.get(map);
                if (visible == null || visible.isEmpty()) {
                    continue;
                }
                Object dimKey = level.dimension();
                int mapSize = visible.size();
                int skip = Math.floorMod(DIMENSION_CURSORS.getOrDefault(dimKey, 0), mapSize);
                int index = 0;
                int nextCursor = 0;
                for (ChunkHolder holder : visible.values()) {
                    if (index++ < skip) {
                        continue;
                    }
                    if (chunkBudget <= 0 || holderBudget <= 0) {
                        break;
                    }
                    holderBudget--;
                    nextCursor = index < mapSize ? index : 0;
                    if (holder == null || !holder.isReadyForSaving()) {
                        continue;
                    }
                    FullChunkStatus status = holder.getFullStatus();
                    if (status != FullChunkStatus.FULL && status != FullChunkStatus.BLOCK_TICKING) {
                        continue;
                    }
                    CompletableFuture<?> sendSync = holder.getSendSyncFuture();
                    if (sendSync != null && !sendSync.isDone()) {
                        continue;
                    }
                    CompletableFuture<ChunkResult<LevelChunk>> fullFuture = holder.getFullChunkFuture();
                    if (fullFuture == null || !fullFuture.isDone()) {
                        continue;
                    }
                    ChunkResult<LevelChunk> res = fullFuture.getNow(null);
                    LevelChunk chunk = res != null ? res.orElse(null) : null;
                    if (chunk == null) {
                        continue;
                    }
                    if (compactChunk(chunk, status == FullChunkStatus.FULL, now, idleThreshold) > 0) {
                        chunkBudget--;
                    }
                }
                DIMENSION_CURSORS.put(dimKey, index >= mapSize ? 0 : nextCursor);
            } catch (Throwable ignored) {
            }
        }
        nextSweepTick = now + (highPressure ? 30L : (lowPressure ? 160L : 60L));
    }

    private static int compactChunk(LevelChunk chunk, boolean borderChunk, long now, long idleThreshold) {
        LevelChunkSection[] sections = chunk.getSections();
        if (sections == null) {
            return 0;
        }
        int compacted = 0;
        for (LevelChunkSection section : sections) {
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            if (!borderChunk && section.isRandomlyTicking()) {
                continue;
            }
            if (section instanceof CompactableSection c && !c.rr$isCompacted()) {
                long last = c.rr$getLastAccessTick();
                if (last == 0L) {
                    c.rr$touchAccessTick(now);
                } else if (now - last >= idleThreshold && c.rr$compact(nextKey())) {
                    compacted++;
                }
            }
        }
        if (compacted > 0 && chunk.getLevel() instanceof ServerLevel sl) {
            compacted += compactChunkLightLayers(sl, chunk);
        }
        return compacted;
    }

    private static int compactChunkLightLayers(ServerLevel level, LevelChunk chunk) {
        if (!RustBridge.isNativeReady()) {
            return 0;
        }
        LevelLightEngine engine = level.getLightEngine();
        if (engine == null) {
            return 0;
        }
        int compacted = 0;
        int minSec = chunk.getMinSection();
        int maxSec = chunk.getMaxSection();
        int cx = chunk.getPos().x;
        int cz = chunk.getPos().z;
        for (int sy = minSec; sy < maxSec; sy++) {
            SectionPos sp = SectionPos.of(cx, sy, cz);
            DataLayer sky = engine.getLayerListener(LightLayer.SKY).getDataLayerData(sp);
            if (sky instanceof DataLayerCompactAccess access && !access.rr$isLightCompacted() && access.rr$compactLightLayer(nextKey())) {
                compacted++;
            }
            DataLayer block = engine.getLayerListener(LightLayer.BLOCK).getDataLayerData(sp);
            if (block instanceof DataLayerCompactAccess access && !access.rr$isLightCompacted() && access.rr$compactLightLayer(nextKey())) {
                compacted++;
            }
        }
        return compacted;
    }

    private static Field resolveVisibleChunkMap() {
        try {
            Field f = ChunkMap.class.getDeclaredField("visibleChunkMap");
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
