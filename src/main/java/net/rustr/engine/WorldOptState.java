package net.rustr.engine;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import java.util.concurrent.ConcurrentHashMap;

public final class WorldOptState {
    private static final ThreadLocal<SensingTickCache> SENSING_CACHE = ThreadLocal.withInitial(SensingTickCache::new);
    private static final ConcurrentHashMap<String, Integer> NAME_TAG_WIDTHS = new ConcurrentHashMap<>(128);
    private static final int MAX_NAME_TAG_WIDTHS = 1024;
    private static volatile long currentServerTick = 0L;
    private static volatile long lightCacheGen = 1L;
    private static volatile long biomeCacheGen = 1L;
    private static volatile long renderFrameCounter = 1L;

    public static double camX;
    public static double camY;
    public static double camZ;
    public static volatile boolean camValid;

    private WorldOptState() {
    }

    public static void updateCamera(double x, double y, double z) {
        camX = x;
        camY = y;
        camZ = z;
        camValid = true;
        renderFrameCounter++;
    }

    public static long getRenderFrameCounter() {
        return renderFrameCounter;
    }

    public static void clearCamera() {
        camValid = false;
    }

    public static void onServerTick(long tick) {
        currentServerTick = tick;
        if ((tick & 63L) == 0L) {
            biomeCacheGen++;
        }
    }

    public static long getBiomeCacheGeneration() {
        return biomeCacheGen;
    }

    public static byte getSymmetricSight(int idA, int idB) {
        SensingTickCache cache = SENSING_CACHE.get();
        long tick = currentServerTick;
        if (cache.tick != tick) {
            cache.reset(tick);
            return -1;
        }
        return cache.map.get(pairKey(idA, idB));
    }

    public static void putSymmetricSight(int idA, int idB, boolean canSee) {
        SensingTickCache cache = SENSING_CACHE.get();
        long tick = currentServerTick;
        if (cache.tick != tick) {
            cache.reset(tick);
        }
        if (cache.map.size() < 4096) {
            cache.map.put(pairKey(idA, idB), canSee ? (byte)1 : (byte)0);
        }
    }

    public static void resetServerTickCaches() {
        currentServerTick = 0L;
        biomeCacheGen++;
        SENSING_CACHE.get().reset(-1L);
    }

    public static Integer getCachedNameWidth(String key) {
        return NAME_TAG_WIDTHS.get(key);
    }

    public static void cacheNameWidth(String key, int width) {
        if (NAME_TAG_WIDTHS.size() >= MAX_NAME_TAG_WIDTHS) {
            NAME_TAG_WIDTHS.clear();
        }
        NAME_TAG_WIDTHS.put(key, width);
    }

    public static long getLightCacheGeneration() {
        return lightCacheGen;
    }

    public static void clearTransientCaches() {
        NAME_TAG_WIDTHS.clear();
        lightCacheGen++;
        biomeCacheGen++;
    }

    private static long pairKey(int a, int b) {
        int lo = Math.min(a, b);
        int hi = Math.max(a, b);
        return ((long)hi << 32) | (lo & 0xFFFFFFFFL);
    }

    private static final class SensingTickCache {
        long tick = -1L;
        final Long2ByteOpenHashMap map = new Long2ByteOpenHashMap(256);

        SensingTickCache() {
            this.map.defaultReturnValue((byte)-1);
        }

        void reset(long newTick) {
            this.tick = newTick;
            this.map.clear();
        }
    }
}
