package net.rustr.engine;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class G1HeapUncommitter {
    private static final Logger LOGGER = LoggerFactory.getLogger("RustR");
    private static final String DIAGNOSTIC_MBEAN = "com.sun.management:type=HotSpotDiagnostic";
    private static final String[] SET_SIG = new String[]{"java.lang.String", "java.lang.String"};
    private static final boolean IS_WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    private static final boolean USER_MIN_FREE = hasUserFlag("-XX:MinHeapFreeRatio=");
    private static final boolean USER_MAX_FREE = hasUserFlag("-XX:MaxHeapFreeRatio=");
    private static final boolean USER_PERIODIC_GC = hasUserFlag("-XX:G1PeriodicGCInterval=");
    private static final boolean USER_SOFT_MAX = hasUserFlag("-XX:SoftMaxHeapSize=");
    private static volatile boolean active = false;
    private static volatile boolean isG1 = false;
    private static volatile long currentSoftMaxMb = 0L;
    private static volatile int highPressureStreak = 0;
    private static volatile int lowPressureStreak = 0;

    private G1HeapUncommitter() {
    }

    public static boolean isActive() {
        return active;
    }

    public static long getCurrentSoftMaxMb() {
        return currentSoftMaxMb;
    }

    public static void enableIfEligible(String gcSummary) {
        if (active || gcSummary == null || !gcSummary.contains("G1")) {
            return;
        }
        isG1 = true;
        try {
            MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
            ObjectName on = new ObjectName(DIAGNOSTIC_MBEAN);
            boolean minOk = !USER_MIN_FREE && setOption(mbs, on, "MinHeapFreeRatio", "20");
            boolean maxOk = !USER_MAX_FREE && setOption(mbs, on, "MaxHeapFreeRatio", "35");
            boolean periodicOk = !USER_PERIODIC_GC && setOption(mbs, on, "G1PeriodicGCInterval", "30000");
            if (minOk || maxOk || periodicOk) {
                active = true;
                LOGGER.info("[RustR] Enabled concurrent G1 heap uncommit (respecting user JVM flags)");
            } else if (USER_MIN_FREE || USER_MAX_FREE || USER_PERIODIC_GC) {
                LOGGER.info("[RustR] Preserved user-configured G1GC JVM flags");
            }
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            LOGGER.warn("[RustR] G1 heap uncommit tuning skipped: {}", cause.getMessage());
        }
    }

    public static void applyAdaptiveSoftMax(long liveBytes) {
        if (!isG1 || USER_SOFT_MAX || liveBytes <= 0L) {
            return;
        }
        long maxBytes = Runtime.getRuntime().maxMemory();
        if (maxBytes <= 2048L * 1048576L) {
            return;
        }
        long minHeadroom = Math.min(1280L * 1048576L, maxBytes * 22L / 100L);
        long desired = Math.max(liveBytes + minHeadroom, liveBytes * 135L / 100L);
        long floorBytes = Math.max(1792L * 1048576L, maxBytes * 40L / 100L);
        long ceilBytes = maxBytes * 85L / 100L;
        long target = Math.max(floorBytes, Math.min(ceilBytes, desired));
        if (target >= maxBytes - 256L * 1048576L) {
            resetSoftMax();
            return;
        }
        try {
            MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
            ObjectName on = new ObjectName(DIAGNOSTIC_MBEAN);
            if (setOption(mbs, on, "SoftMaxHeapSize", String.valueOf(target))) {
                currentSoftMaxMb = target / 1048576L;
                highPressureStreak = 0;
                LOGGER.info("[RustR] Adaptive G1 SoftMaxHeapSize={} MB (live={} MB / max={} MB)",
                    currentSoftMaxMb, liveBytes / 1048576L, maxBytes / 1048576L);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void checkAndRelaxIfTight(long usedBytes) {
        long softMb = currentSoftMaxMb;
        if (!isG1 || USER_SOFT_MAX || softMb <= 0L) {
            return;
        }
        long usedMb = usedBytes / 1048576L;
        if (usedMb >= (softMb * 88L) / 100L) {
            lowPressureStreak = 0;
            if (++highPressureStreak >= 2) {
                highPressureStreak = 0;
                long maxBytes = Runtime.getRuntime().maxMemory();
                long nextBytes = Math.min(maxBytes, (softMb + 768L) * 1048576L);
                if (nextBytes >= maxBytes - 256L * 1048576L) {
                    resetSoftMax();
                    return;
                }
                try {
                    MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
                    ObjectName on = new ObjectName(DIAGNOSTIC_MBEAN);
                    if (setOption(mbs, on, "SoftMaxHeapSize", String.valueOf(nextBytes))) {
                        currentSoftMaxMb = nextBytes / 1048576L;
                        LOGGER.info("[RustR] Relaxed G1 SoftMaxHeapSize={} MB (used={} MB / max={} MB)",
                            currentSoftMaxMb, usedMb, maxBytes / 1048576L);
                    }
                } catch (Throwable ignored) {
                }
            }
        } else if (usedMb <= (softMb * 62L) / 100L) {
            highPressureStreak = 0;
            if (++lowPressureStreak >= 6) {
                lowPressureStreak = 0;
                long maxBytes = Runtime.getRuntime().maxMemory();
                long floorMb = Math.max(1792L, (maxBytes / 1048576L) * 38L / 100L);
                long safeMinMb = Math.max(usedMb + 1024L, (usedMb * 135L) / 100L);
                long desiredMb = Math.max(floorMb, safeMinMb);
                if (desiredMb + 256L < softMb) {
                    long nextMb = Math.max(desiredMb, softMb - 512L);
                    try {
                        MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
                        ObjectName on = new ObjectName(DIAGNOSTIC_MBEAN);
                        if (setOption(mbs, on, "SoftMaxHeapSize", String.valueOf(nextMb * 1048576L))) {
                            currentSoftMaxMb = nextMb;
                            if (!IS_WINDOWS) {
                                net.rustr.nativecore.RustBridge.trimProcessMemory();
                            }
                            LOGGER.info("[RustR] Tightened G1 SoftMaxHeapSize={} MB (used={} MB / max={} MB)",
                                currentSoftMaxMb, usedMb, maxBytes / 1048576L);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } else {
            highPressureStreak = 0;
            lowPressureStreak = 0;
        }
    }

    public static void resetSoftMax() {
        if (!isG1 || currentSoftMaxMb <= 0L) {
            return;
        }
        try {
            long maxBytes = Runtime.getRuntime().maxMemory();
            MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
            ObjectName on = new ObjectName(DIAGNOSTIC_MBEAN);
            if (setOption(mbs, on, "SoftMaxHeapSize", String.valueOf(maxBytes))) {
                currentSoftMaxMb = 0L;
                highPressureStreak = 0;
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean setOption(MBeanServer mbs, ObjectName on, String name, String value) {
        try {
            mbs.invoke(on, "setVMOption", new Object[]{name, value}, SET_SIG);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasUserFlag(String prefix) {
        try {
            List<String> args = ManagementFactory.getRuntimeMXBean().getInputArguments();
            if (args != null) {
                for (String arg : args) {
                    if (arg != null && arg.startsWith(prefix)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
