package net.rustr.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HardwareProfile {
    public enum Tier {
        LOW_END,
        BALANCED,
        HIGH_END
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("RustR");
    private static volatile Tier tier = Tier.BALANCED;
    private static volatile long maxHeapMb = 4096L;
    private static volatile int cpuCores = 4;

    private HardwareProfile() {
    }

    public static void detect() {
        long maxMb = Runtime.getRuntime().maxMemory() / 1048576L;
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        maxHeapMb = maxMb;
        cpuCores = cores;
        if (maxMb <= 4608L || cores <= 4) {
            tier = Tier.LOW_END;
        } else if (maxMb > 10240L && cores >= 10) {
            tier = Tier.HIGH_END;
        } else {
            tier = Tier.BALANCED;
        }
        LOGGER.info("[RustR] HardwareProfile={} ({} MB heap, {} cores)", tier, maxMb, cores);
    }

    public static Tier getTier() {
        return tier;
    }

    public static double coldCompactStartRatio() {
        return switch (tier) {
            case LOW_END -> 0.25;
            case BALANCED -> 0.28;
            case HIGH_END -> 0.38;
        };
    }

    public static double clientCompactStartRatio() {
        return switch (tier) {
            case LOW_END -> 0.60;
            case BALANCED -> 0.68;
            case HIGH_END -> 0.78;
        };
    }

    public static double watchdogTrimRatio() {
        return switch (tier) {
            case LOW_END -> 0.70;
            case BALANCED -> 0.74;
            case HIGH_END -> 0.80;
        };
    }

    public static double pauseTrimRatio() {
        return switch (tier) {
            case LOW_END -> 0.55;
            case BALANCED -> 0.60;
            case HIGH_END -> 0.68;
        };
    }

    public static int coldChunkBudget(boolean highPressure) {
        return switch (tier) {
            case LOW_END -> highPressure ? 16 : 8;
            case BALANCED -> highPressure ? 24 : 12;
            case HIGH_END -> highPressure ? 28 : 12;
        };
    }

    public static long getMaxHeapMb() {
        return maxHeapMb;
    }

    public static int getCpuCores() {
        return cpuCores;
    }
}
