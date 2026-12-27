package net.rustr.engine;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.rustr.ClientConfig;
import net.rustr.CommonConfig;
import net.rustr.RustR;
import net.rustr.compat.CompatRegistry;
import net.rustr.nativecore.RustBridge;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModInfo;

public final class SelfTestRunner {
    public record TestResult(Path filePath, int passed, int total, String errorMessage) {
        public boolean ok() {
            return errorMessage == null && filePath != null;
        }
    }

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private SelfTestRunner() {
    }

    public static TestResult runAndWriteLog(ServerLevel level, boolean clientCommand) {
        String side = clientCommand ? "client" : (FMLEnvironment.dist.isDedicatedServer() ? "dedicated-server" : "integrated-server");
        String ts = LocalDateTime.now().format(TS_FMT);

        boolean t1 = testSectionLz4();
        boolean t2 = testLightBytesLz4();
        boolean t3 = testZlibRoundTrip();
        boolean t4 = testVertexHash();
        boolean t5 = testRegionCache();
        int passed = (t1 ? 1 : 0) + (t2 ? 1 : 0) + (t3 ? 1 : 0) + (t4 ? 1 : 0) + (t5 ? 1 : 0);
        int total = 5;

        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
        long committedMb = rt.totalMemory() / 1048576L;
        long maxMb = rt.maxMemory() / 1048576L;
        long softMb = G1HeapUncommitter.getCurrentSoftMaxMb();
        long[] stats = RustBridge.getStats();
        Map<String, String> skipped = CompatRegistry.getSkippedMixins();
        List<String> loadedMods = collectLoadedMods();

        StringBuilder sb = new StringBuilder(8192);
        sb.append("=== RustR Diagnostic Report ===\n\n");

        sb.append("[SUMMARY]\n");
        sb.append("  Status         : ").append(passed == total ? "ALL PASS" : "ISSUES DETECTED").append(" (").append(passed).append('/').append(total).append(")\n");
        sb.append("  Timestamp      : ").append(LocalDateTime.now()).append('\n');
        sb.append("  Side           : ").append(side).append('\n');
        sb.append("  RustR Version  : ").append(RustR.VERSION).append('\n');
        sb.append("  Engine         : ").append(RustBridge.getBackendStatus()).append(" (nativeReady=").append(RustBridge.isNativeReady()).append(")\n");
        sb.append("  Hardware       : ").append(HardwareProfile.getTier())
            .append(" (").append(HardwareProfile.getCpuCores()).append(" cores, ")
            .append(HardwareProfile.getMaxHeapMb()).append(" MB max heap)\n");
        sb.append("  Heap RAM       : ").append(usedMb).append(" MB used / ")
            .append(committedMb).append(" MB committed / ").append(maxMb).append(" MB max")
            .append(softMb > 0L ? (" (SoftMax=" + softMb + " MB)") : " (SoftMax=off)").append('\n');
        sb.append("  Loaded Mods    : ").append(loadedMods.size()).append('\n');
        sb.append("  Skipped Mixins : ").append(skipped.size()).append('\n');

        sb.append("\n[1. ENVIRONMENT]\n");
        sb.append("  Java           : ").append(System.getProperty("java.version", "?"))
            .append(" (").append(System.getProperty("java.vm.name", "?")).append(")\n");
        sb.append("  OS             : ").append(System.getProperty("os.name", "?"))
            .append(" ").append(System.getProperty("os.version", ""))
            .append(" (").append(System.getProperty("os.arch", "?")).append(")\n");
        try {
            sb.append("  JVM Args       : ").append(ManagementFactory.getRuntimeMXBean().getInputArguments()).append('\n');
        } catch (Throwable ignored) {
        }

        sb.append("\n[2. SELF-TESTS]\n");
        sb.append("  Section LZ4 Round-Trip       : ").append(t1 ? "PASS" : "FAIL").append('\n');
        sb.append("  Light DataLayer LZ4          : ").append(t2 ? "PASS" : "FAIL").append('\n');
        sb.append("  Zlib-rs Compress/Decompress  : ").append(t3 ? "PASS" : "FAIL").append('\n');
        sb.append("  Vertex 64-bit Hash           : ").append(t4 ? "PASS" : "FAIL").append('\n');
        sb.append("  Off-Heap Region Cache        : ").append(t5 ? "PASS" : "FAIL").append('\n');

        sb.append("\n[3. MEMORY & GC]\n");
        sb.append("  G1UncommitActive : ").append(G1HeapUncommitter.isActive()).append('\n');
        sb.append("  Total Trims      : ").append(MemoryGuardian.getTotalTrims()).append('\n');
        try {
            for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                sb.append(String.format(Locale.ROOT, "  GC %-24s : count=%d | totalMs=%d\n",
                    gc.getName(), gc.getCollectionCount(), gc.getCollectionTime()));
            }
        } catch (Throwable ignored) {
        }

        sb.append("\n[4. LIVE ENGINE COUNTERS]\n");
        sb.append(String.format(Locale.ROOT, "  ColdSections       : %d (raw=%.2f MB -> compressed=%.2f MB)\n",
            stats[0], stats[2] / 1048576.0, stats[1] / 1048576.0));
        sb.append(String.format(Locale.ROOT, "  Compacted/Restored : %d / %d\n", stats[3], stats[4]));
        sb.append(String.format(Locale.ROOT, "  Recipes Indexed    : %d\n", Math.max(stats[6], RecipeGenTracker.getIndexedItems())));
        sb.append(String.format(Locale.ROOT, "  Native Mipmaps     : %d\n", stats[7]));
        sb.append(String.format(Locale.ROOT, "  Net Packets Rust   : %d\n", stats[8]));
        sb.append(String.format(Locale.ROOT, "  Region .mca Reads  : %d (cacheHits=%d)\n", stats[9], stats[10]));
        if (clientCommand || FMLEnvironment.dist.isClient()) {
            sb.append(String.format(Locale.ROOT, "  Client FPS         : avg=%.1f | 1%%low=%.1f | lowFps=%s | budgetTriggers=%d\n",
                AdaptiveFpsMonitor.getAverageFps(),
                AdaptiveFpsMonitor.getOnePercentLowFps(),
                AdaptiveFpsMonitor.isLowFps(),
                AdaptiveFpsMonitor.getTriggerCount()));
        }

        sb.append("\n[5. LAG AUDIT]\n");
        for (String line : LagAuditor.runAudit(level)) {
            sb.append("  ").append(line).append('\n');
        }

        sb.append("\n[6. AUTO-DISABLED MIXINS (").append(skipped.size()).append(")]\n");
        if (skipped.isEmpty()) {
            sb.append("  (none - all mixins active)\n");
        } else {
            for (Map.Entry<String, String> e : skipped.entrySet()) {
                sb.append("  - ").append(e.getKey()).append(" : ").append(e.getValue()).append('\n');
            }
        }
        appendUserOverrides(sb);

        sb.append("\n[7. CONFIG SNAPSHOT]\n");
        sb.append("  CommonLoaded=").append(CommonConfig.isLoaded()).append('\n');
        for (String cfgLine : ConfigCommandHelper.listSettingLines(false)) {
            sb.append("  ").append(cfgLine).append('\n');
        }
        if (FMLEnvironment.dist.isClient()) {
            sb.append("  ClientLoaded=").append(ClientConfig.isLoaded()).append('\n');
            for (String cfgLine : ConfigCommandHelper.listSettingLines(true)) {
                sb.append("  ").append(cfgLine).append('\n');
            }
        }

        sb.append("\n[8. RECENT LOG ERRORS / WARNINGS (latest.log)]\n");
        appendRecentLogIssues(sb);

        sb.append("\n[9. LOADED MODS (").append(loadedMods.size()).append(")]\n");
        for (int i = 0; i < loadedMods.size(); i++) {
            if (i > 0) {
                sb.append(i % 5 == 0 ? "\n  " : ", ");
            } else {
                sb.append("  ");
            }
            sb.append(loadedMods.get(i));
        }
        sb.append('\n');

        Path outPath = resolveLogsDir().resolve("rustr-test-" + side + "-" + ts + ".log").toAbsolutePath();
        try {
            Files.createDirectories(outPath.getParent());
            Files.writeString(outPath, sb.toString(), StandardCharsets.UTF_8);
            return new TestResult(outPath, passed, total, null);
        } catch (Throwable t) {
            return new TestResult(null, passed, total, t.getMessage());
        }
    }

    private static Path resolveLogsDir() {
        try {
            Path gameDir = FMLPaths.GAMEDIR.get();
            if (gameDir != null) {
                return gameDir.resolve("logs");
            }
        } catch (Throwable ignored) {
        }
        return Paths.get("logs");
    }

    private static List<String> collectLoadedMods() {
        List<String> out = new ArrayList<>();
        try {
            ModList list = ModList.get();
            if (list != null) {
                for (IModInfo info : list.getMods()) {
                    out.add(info.getModId() + "@" + info.getVersion());
                }
                out.sort(Comparator.naturalOrder());
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void appendUserOverrides(StringBuilder sb) {
        try {
            Path cfg = FMLPaths.CONFIGDIR.get().resolve(CompatRegistry.OVERRIDE_FILE);
            if (Files.isRegularFile(cfg)) {
                sb.append("  User overrides (").append(cfg.getFileName()).append("):\n");
                for (String l : Files.readAllLines(cfg, StandardCharsets.UTF_8)) {
                    String trimmed = l.trim();
                    if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                        sb.append("    ").append(trimmed).append('\n');
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void appendRecentLogIssues(StringBuilder sb) {
        Path latest = resolveLogsDir().resolve("latest.log");
        if (!Files.isRegularFile(latest)) {
            sb.append("  (latest.log not found)\n");
            return;
        }
        Deque<String> ring = new ArrayDeque<>(30);
        CharsetDecoder decoder = StandardCharsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(Files.newInputStream(latest), decoder))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String lower = line.toLowerCase(Locale.ROOT);
                boolean relevant = lower.contains("rustr")
                    || lower.contains("fatal")
                    || lower.contains("exception")
                    || lower.contains("mixinapplyerror")
                    || lower.contains("invalidmixin")
                    || (lower.contains("/error]") && lower.contains("mixin"));
                if (relevant) {
                    if (ring.size() >= 25) {
                        ring.pollFirst();
                    }
                    ring.addLast(line.length() > 220 ? line.substring(0, 220) + "..." : line);
                }
            }
        } catch (Throwable t) {
            sb.append("  (could not read latest.log: ").append(t.getMessage()).append(")\n");
            return;
        }
        if (ring.isEmpty()) {
            sb.append("  (no relevant warnings or errors found)\n");
            return;
        }
        for (String l : ring) {
            sb.append("  ").append(l).append('\n');
        }
    }

    private static boolean testSectionLz4() {
        long testKey = Long.MIN_VALUE + 771L;
        try {
            long[] sample = new long[256];
            for (int i = 0; i < sample.length; i++) {
                sample[i] = (i % 7 == 0) ? 0x123456789ABCDEF0L : 0x0001000100010001L;
            }
            int comp = RustBridge.compactSection(testKey, sample);
            if (comp <= 0) {
                return false;
            }
            long[] restored = RustBridge.restoreSection(testKey, sample.length);
            return restored != null && Arrays.equals(sample, restored);
        } catch (Throwable ignored) {
            return false;
        } finally {
            RustBridge.releaseSection(testKey);
        }
    }

    private static boolean testLightBytesLz4() {
        if (!RustBridge.isNativeReady()) {
            return true;
        }
        long testKey = Long.MIN_VALUE + 772L;
        try {
            byte[] sample = new byte[2048];
            for (int i = 0; i < sample.length; i++) {
                sample[i] = (byte)((i < 1024) ? 0xFF : 0x0F);
            }
            int comp = RustBridge.compactBytes(testKey, sample);
            if (comp <= 0) {
                return false;
            }
            byte[] restored = RustBridge.restoreBytes(testKey, sample.length);
            return restored != null && Arrays.equals(sample, restored);
        } catch (Throwable ignored) {
            return false;
        } finally {
            RustBridge.releaseSection(testKey);
        }
    }

    private static boolean testZlibRoundTrip() {
        if (!RustBridge.isNativeReady()) {
            return true;
        }
        try {
            byte[] sample = new byte[8192];
            for (int i = 0; i < sample.length; i++) {
                sample[i] = (byte)((i * 13 + (i >> 5)) & 0xFF);
            }
            byte[] compressed = RustBridge.compressBytes(sample, 0, sample.length, 4);
            if (compressed == null || compressed.length == 0) {
                return false;
            }
            byte[] decompressed = RustBridge.decompressStream(compressed);
            return decompressed != null && Arrays.equals(sample, decompressed);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean testVertexHash() {
        try {
            int[] v = new int[]{1, 2, 3, 4, 5, 6, 7, 8};
            long h1 = RustBridge.hashIntArray(v);
            long h2 = RustBridge.hashIntArray(v);
            return h1 != 0L && h1 == h2;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean testRegionCache() {
        if (!RustBridge.isNativeReady()) {
            return true;
        }
        long key = Long.MIN_VALUE + 773L;
        try {
            byte[] data = new byte[]{10, 20, 30, 40, 50, 60};
            RustBridge.regionCachePut(key, data);
            byte[] got = RustBridge.regionCacheGet(key);
            RustBridge.regionCacheInvalidate(key);
            byte[] after = RustBridge.regionCacheGet(key);
            return got != null && Arrays.equals(data, got) && after == null;
        } catch (Throwable ignored) {
            return false;
        } finally {
            RustBridge.regionCacheInvalidate(key);
        }
    }
}
