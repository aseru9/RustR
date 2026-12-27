package net.rustr.engine;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.rustr.CommonConfig;
import net.rustr.nativecore.RustBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MemoryGuardian {
    private static final Logger LOGGER = LoggerFactory.getLogger("RustR");
    private static final long WORLD_JOIN_GRACE_MS = 6000L;
    private static final long NORMAL_COOLDOWN_MS = 45000L;
    private static final long HIGH_COOLDOWN_MS = 15000L;
    private static final boolean IS_WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    private static final boolean EXPLICIT_GC_DISABLED = detectDisableExplicitGc();

    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final AtomicBoolean SERVER_STOPPING = new AtomicBoolean(false);
    private static final AtomicLong LAST_WORLD_ENTER_MS = new AtomicLong(0L);
    private static final AtomicLong LAST_TRIM_MS = new AtomicLong(0L);
    private static final AtomicLong TOTAL_TRIMS = new AtomicLong(0L);
    private static volatile String gcSummary = "Unknown";

    private MemoryGuardian() {
    }

    public static void start() {
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        gcSummary = resolveGcNames();
        Thread watchdog = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    long sleepMs = currentHeapRatio() < 0.50 ? 8000L : 4000L;
                    Thread.sleep(sleepMs);
                    if (SERVER_STOPPING.get()) {
                        continue;
                    }
                    if (!CommonConfig.adaptiveMemoryTrim) {
                        continue;
                    }
                    if (isInWorldJoinGraceWindow()) {
                        continue;
                    }
                    Runtime rt = Runtime.getRuntime();
                    long usedBytes = rt.totalMemory() - rt.freeMemory();
                    G1HeapUncommitter.checkAndRelaxIfTight(usedBytes);
                    double ratio = currentHeapRatio();
                    if (ratio >= HardwareProfile.watchdogTrimRatio()) {
                        trimMemory("High Heap Pressure", false);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Throwable ignored) {
                }
            }
        }, "RustR-MemoryGuardian");
        watchdog.setDaemon(true);
        watchdog.setPriority(Thread.MIN_PRIORITY);
        watchdog.start();
    }

    public static void onCommonConfigLoaded() {
        if (CommonConfig.adaptiveMemoryTrim) {
            G1HeapUncommitter.enableIfEligible(gcSummary);
        } else {
            G1HeapUncommitter.resetSoftMax();
        }
    }

    public static void trimOsMemoryIfSafe(boolean idleOrExiting) {
        if (!CommonConfig.nativeOsTrim) {
            return;
        }
        if (!IS_WINDOWS) {
            RustBridge.trimProcessMemory();
            return;
        }
        if (idleOrExiting) {
            RustBridge.trimProcessMemory();
        } else if (HardwareProfile.getTier() != HardwareProfile.Tier.LOW_END && currentHeapRatio() >= 0.85) {
            RustBridge.trimProcessMemory();
        }
    }

    public static void markWorldEntered() {
        LAST_WORLD_ENTER_MS.set(System.currentTimeMillis());
    }

    public static boolean isInWorldJoinGraceWindow() {
        long entered = LAST_WORLD_ENTER_MS.get();
        return entered > 0L && (System.currentTimeMillis() - entered) < WORLD_JOIN_GRACE_MS;
    }

    public static void markServerStopping(boolean stopping) {
        SERVER_STOPPING.set(stopping);
    }

    public static double currentHeapRatio() {
        Runtime rt = Runtime.getRuntime();
        long max = rt.maxMemory();
        if (max <= 0L) {
            return 0.0;
        }
        long used = rt.totalMemory() - rt.freeMemory();
        return (double)used / (double)max;
    }

    public static long trimMemory(String reason, boolean force) {
        if (!CommonConfig.adaptiveMemoryTrim && !force) {
            return 0L;
        }
        long now = System.currentTimeMillis();
        double ratio = currentHeapRatio();
        long cooldown = ratio >= 0.85 ? HIGH_COOLDOWN_MS : NORMAL_COOLDOWN_MS;
        if (!force && now - LAST_TRIM_MS.get() < cooldown) {
            return 0L;
        }
        LAST_TRIM_MS.set(now);
        TOTAL_TRIMS.incrementAndGet();

        Runtime rt = Runtime.getRuntime();
        long before = rt.totalMemory() - rt.freeMemory();

        WorldOptState.clearTransientCaches();
        ColdSectionPool.requestPressureSweep();
        if (force || ratio >= 0.52) {
            IngredientCacheTrimmer.trimActiveRecipes(force);
        }

        boolean allowGc = !EXPLICIT_GC_DISABLED && (force || ratio >= 0.86);
        if (allowGc) {
            System.gc();
        }

        if (CommonConfig.nativeOsTrim && (force || ratio >= 0.74)) {
            trimOsMemoryIfSafe(force);
        }

        long after = rt.totalMemory() - rt.freeMemory();
        long reclaimed = Math.max(0L, before - after);
        if (force || reclaimed >= 16L * 1048576L) {
            LOGGER.info("[RustR] Memory trim ({}): reclaimed={} MB | used={} MB / max={} MB",
                reason, reclaimed / 1048576L, after / 1048576L, rt.maxMemory() / 1048576L);
        }
        return reclaimed;
    }

    public static long getTotalTrims() {
        return TOTAL_TRIMS.get();
    }

    public static String getGcSummary() {
        return gcSummary;
    }

    private static boolean detectDisableExplicitGc() {
        try {
            List<String> args = ManagementFactory.getRuntimeMXBean().getInputArguments();
            boolean disabled = false;
            if (args != null) {
                for (String a : args) {
                    if ("-XX:+DisableExplicitGC".equals(a)) {
                        disabled = true;
                    } else if ("-XX:-DisableExplicitGC".equals(a)) {
                        disabled = false;
                    }
                }
            }
            return disabled;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String resolveGcNames() {
        try {
            List<GarbageCollectorMXBean> beans = ManagementFactory.getGarbageCollectorMXBeans();
            StringBuilder sb = new StringBuilder();
            for (GarbageCollectorMXBean bean : beans) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(bean.getName());
            }
            return sb.length() > 0 ? sb.toString() : "Unknown";
        } catch (Throwable ignored) {
            return "Unknown";
        }
    }
}
