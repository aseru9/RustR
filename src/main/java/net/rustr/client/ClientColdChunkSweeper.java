package net.rustr.client;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.rustr.CommonConfig;
import net.rustr.compat.CompatRegistry;
import net.rustr.duck.DataLayerCompactAccess;
import net.rustr.engine.ColdSectionPool;
import net.rustr.engine.HardwareProfile;
import net.rustr.engine.MemoryGuardian;
import net.rustr.nativecore.RustBridge;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;

public final class ClientColdChunkSweeper {
    private static final Field STORAGE_FIELD;
    private static final Field CHUNKS_FIELD;
    private static final Field CENTER_X_FIELD;
    private static final Field CENTER_Z_FIELD;
    private static final boolean REFLECTION_OK;
    private static final boolean COMPAT_DISABLED = CompatRegistry.conflictReasonForConfigKey("coldChunkCompaction") != null;
    private static final int MIN_DIST_SQ = 49;

    private static long clientTick = 0L;
    private static int sweepCursor = 0;

    static {
        Field sf = null;
        Field cf = null;
        Field cx = null;
        Field cz = null;
        boolean ok = false;
        try {
            sf = ClientChunkCache.class.getDeclaredField("storage");
            sf.setAccessible(true);
            Class<?> storageClass = sf.getType();
            cf = storageClass.getDeclaredField("chunks");
            cf.setAccessible(true);
            cx = storageClass.getDeclaredField("viewCenterX");
            cx.setAccessible(true);
            cz = storageClass.getDeclaredField("viewCenterZ");
            cz.setAccessible(true);
            ok = true;
        } catch (Throwable ignored) {
        }
        STORAGE_FIELD = sf;
        CHUNKS_FIELD = cf;
        CENTER_X_FIELD = cx;
        CENTER_Z_FIELD = cz;
        REFLECTION_OK = ok;
    }

    private ClientColdChunkSweeper() {
    }

    public static void reset() {
        clientTick = 0L;
        sweepCursor = 0;
    }

    @SuppressWarnings("unchecked")
    public static void onClientTick(ClientLevel level) {
        if (COMPAT_DISABLED) {
            return;
        }
        long now = ++clientTick;
        if (!REFLECTION_OK || level == null || !CommonConfig.coldChunkCompaction) {
            return;
        }
        if ((now & 31L) != 0L) {
            return;
        }
        if (MemoryGuardian.isInWorldJoinGraceWindow()) {
            return;
        }
        double heapRatio = MemoryGuardian.currentHeapRatio();
        if (heapRatio < HardwareProfile.clientCompactStartRatio()) {
            return;
        }

        try {
            ClientChunkCache cache = level.getChunkSource();
            Object storage = STORAGE_FIELD.get(cache);
            if (storage == null) {
                return;
            }
            AtomicReferenceArray<LevelChunk> chunks = (AtomicReferenceArray<LevelChunk>)CHUNKS_FIELD.get(storage);
            if (chunks == null) {
                return;
            }
            int len = chunks.length();
            if (len <= 0) {
                return;
            }
            int centerX = CENTER_X_FIELD.getInt(storage);
            int centerZ = CENTER_Z_FIELD.getInt(storage);
            int scanBudget = Math.min(len, heapRatio >= 0.72 ? 96 : 48);
            int compactBudget = heapRatio >= 0.72 ? 12 : 6;
            long idleThreshold = heapRatio >= 0.72 ? 160L : 240L;

            int idx = Math.floorMod(sweepCursor, len);
            for (int i = 0; i < scanBudget && compactBudget > 0; i++) {
                LevelChunk chunk = chunks.get(idx);
                idx = (idx + 1) % len;
                if (chunk == null || chunk instanceof EmptyLevelChunk) {
                    continue;
                }
                ChunkPos cp = chunk.getPos();
                int dx = cp.x - centerX;
                int dz = cp.z - centerZ;
                if (dx * dx + dz * dz <= MIN_DIST_SQ) {
                    continue;
                }
                if (compactClientChunk(level, chunk, now, idleThreshold) > 0) {
                    compactBudget--;
                }
            }
            sweepCursor = idx;
        } catch (Throwable ignored) {
        }
    }

    private static int compactClientChunk(ClientLevel level, LevelChunk chunk, long now, long idleThreshold) {
        LevelChunkSection[] sections = chunk.getSections();
        if (sections == null) {
            return 0;
        }
        int compacted = 0;
        for (LevelChunkSection section : sections) {
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            if (section instanceof ColdSectionPool.CompactableSection c && !c.rr$isCompacted()) {
                long last = c.rr$getLastAccessTick();
                if (last == 0L) {
                    c.rr$touchAccessTick(now);
                } else if (now - last >= idleThreshold && c.rr$compact(ColdSectionPool.nextKey())) {
                    compacted++;
                }
            }
        }
        if (compacted > 0 && RustBridge.isNativeReady() && MemoryGuardian.currentHeapRatio() >= 0.65) {
            compacted += compactClientLightLayers(level, chunk);
        }
        return compacted;
    }

    private static int compactClientLightLayers(ClientLevel level, LevelChunk chunk) {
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
            if (sky instanceof DataLayerCompactAccess access && !access.rr$isLightCompacted() && access.rr$compactLightLayer(ColdSectionPool.nextKey())) {
                compacted++;
            }
            DataLayer block = engine.getLayerListener(LightLayer.BLOCK).getDataLayerData(sp);
            if (block instanceof DataLayerCompactAccess access && !access.rr$isLightCompacted() && access.rr$compactLightLayer(ColdSectionPool.nextKey())) {
                compacted++;
            }
        }
        return compacted;
    }
}
