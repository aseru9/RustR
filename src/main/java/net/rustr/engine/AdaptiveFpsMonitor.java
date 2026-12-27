package net.rustr.engine;

import net.rustr.ClientConfig;

public final class AdaptiveFpsMonitor {
    private static final int WINDOW = 120;
    private static final long MAX_SAMPLE_NS = 250_000_000L;
    private static final double ENTER_AVG_FPS = 42.0;
    private static final double ENTER_LOW_FPS = 28.0;
    private static final double EXIT_AVG_FPS = 50.0;
    private static final double EXIT_LOW_FPS = 36.0;

    private static final long[] RING = new long[WINDOW];
    private static int cursor = 0;
    private static int filled = 0;
    private static long lastFrameNs = 0L;
    private static volatile double avgFps = 60.0;
    private static volatile double onePercentLowFps = 60.0;
    private static volatile boolean lowFps = false;
    private static volatile long triggerCount = 0L;
    private static int evalCounter = 0;

    private AdaptiveFpsMonitor() {
    }

    public static void sampleFrame() {
        long now = System.nanoTime();
        long prev = lastFrameNs;
        lastFrameNs = now;
        if (prev == 0L) {
            return;
        }
        long dt = now - prev;
        if (dt <= 0L || dt > MAX_SAMPLE_NS) {
            return;
        }
        RING[cursor] = dt;
        cursor = (cursor + 1) % WINDOW;
        if (filled < WINDOW) {
            filled++;
        }
        if ((++evalCounter & 7) == 0 && filled >= 16) {
            evaluateWindow();
        }
    }

    private static void evaluateWindow() {
        int n = filled;
        long sum = 0L;
        long max1 = 0L;
        long max2 = 0L;
        for (int i = 0; i < n; i++) {
            long d = RING[i];
            sum += d;
            if (d >= max1) {
                max2 = max1;
                max1 = d;
            } else if (d > max2) {
                max2 = d;
            }
        }
        double meanNs = (double)sum / (double)n;
        long p99Ns = max2 > 0L ? max2 : max1;
        double currentAvg = meanNs > 0.0 ? 1_000_000_000.0 / meanNs : 60.0;
        double currentLow = p99Ns > 0L ? 1_000_000_000.0 / (double)p99Ns : 60.0;
        avgFps = currentAvg;
        onePercentLowFps = currentLow;

        if (!ClientConfig.adaptiveFpsBudget) {
            lowFps = false;
            return;
        }
        if (!lowFps && (currentAvg < ENTER_AVG_FPS || currentLow < ENTER_LOW_FPS)) {
            lowFps = true;
            triggerCount++;
        } else if (lowFps && currentAvg > EXIT_AVG_FPS && currentLow > EXIT_LOW_FPS) {
            lowFps = false;
        }
    }

    public static boolean isLowFps() {
        return lowFps;
    }

    public static double getAverageFps() {
        return avgFps;
    }

    public static double getOnePercentLowFps() {
        return onePercentLowFps;
    }

    public static long getTriggerCount() {
        return triggerCount;
    }

    public static void reset() {
        cursor = 0;
        filled = 0;
        lastFrameNs = 0L;
        avgFps = 60.0;
        onePercentLowFps = 60.0;
        lowFps = false;
        evalCounter = 0;
    }
}
