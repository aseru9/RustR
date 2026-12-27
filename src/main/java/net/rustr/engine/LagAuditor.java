package net.rustr.engine;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.rustr.compat.CompatRegistry;
import net.rustr.nativecore.RustBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;

public final class LagAuditor {
    private LagAuditor() {
    }

    public static List<String> runAudit(ServerLevel level) {
        List<String> lines = new ArrayList<>(5);
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
        long committedMb = rt.totalMemory() / 1048576L;
        long maxMb = rt.maxMemory() / 1048576L;
        long softMb = G1HeapUncommitter.getCurrentSoftMaxMb();
        String softStr = softMb > 0L ? (" | SoftMax " + softMb + " MB") : "";
        lines.add(String.format(
            Locale.ROOT,
            "[RustR Audit] RAM: %d/%d/%d MB%s | GC: %s",
            usedMb, committedMb, maxMb, softStr, MemoryGuardian.getGcSummary()
        ));

        lines.add("[RustR Audit] " + analyzeJvmFlags(usedMb, committedMb, maxMb));

        if (level != null) {
            lines.add("[RustR Audit] " + analyzeChunkHotspots(level));
        }

        long[] stats = RustBridge.getStats();
        int skipped = CompatRegistry.getSkippedMixins().size();
        String compatHint = skipped > 0 ? " (use /rustr compat)" : "";
        lines.add(String.format(
            Locale.ROOT,
            "[RustR Audit] Engine: %s | Profile: %s | LZ4: %d sec (%.1f MB) | Auto-disabled: %d%s",
            RustBridge.getBackendStatus(),
            HardwareProfile.getTier(),
            stats[0],
            stats[2] / 1048576.0,
            skipped,
            compatHint
        ));
        return lines;
    }

    private static String analyzeJvmFlags(long usedMb, long committedMb, long maxMb) {
        List<String> tips = new ArrayList<>(3);
        try {
            List<String> args = ManagementFactory.getRuntimeMXBean().getInputArguments();
            long xmsMb = 0L;
            boolean disableExplicitGc = false;
            if (args != null) {
                for (String arg : args) {
                    if ("-XX:+DisableExplicitGC".equals(arg)) {
                        disableExplicitGc = true;
                    } else if (arg.startsWith("-Xms")) {
                        xmsMb = parseMemArgMb(arg.substring(4));
                    }
                }
            }
            if (xmsMb >= 1536L && committedMb > usedMb + 512L) {
                tips.add("Lower -Xms (e.g. -Xms512M) so JVM can return free RAM to OS");
            }
            if (disableExplicitGc) {
                tips.add("-XX:+DisableExplicitGC is set (blocks manual /rustr trim GC)");
            }
        } catch (Throwable ignored) {
        }
        if (maxMb > 0L && (usedMb * 100L / maxMb) >= 85L) {
            tips.add("Heap >85% full; consider allocating +1-2 GB");
        } else if (maxMb > 0L && maxMb <= 2048L) {
            tips.add("Low max heap (<=2 GB); modded packs may hit frequent GC");
        }
        if (tips.isEmpty()) {
            return "JVM Flags: Healthy.";
        }
        return "Tips: " + String.join(" | ", tips);
    }

    private static String analyzeChunkHotspots(ServerLevel level) {
        Long2IntOpenHashMap totalByChunk = new Long2IntOpenHashMap(128);
        Long2IntOpenHashMap itemsByChunk = new Long2IntOpenHashMap(64);
        Long2IntOpenHashMap mobsByChunk = new Long2IntOpenHashMap(64);
        int totalEntities = 0;
        int totalItems = 0;
        try {
            for (Entity e : level.getAllEntities()) {
                if (e == null || e.isRemoved()) {
                    continue;
                }
                totalEntities++;
                long key = ChunkPos.asLong(e.blockPosition());
                totalByChunk.addTo(key, 1);
                if (e instanceof ItemEntity) {
                    totalItems++;
                    itemsByChunk.addTo(key, 1);
                } else if (e instanceof LivingEntity) {
                    mobsByChunk.addTo(key, 1);
                }
            }
        } catch (Throwable t) {
            return "Hotspots: unavailable (" + t.getClass().getSimpleName() + ")";
        }

        List<long[]> ranked = new ArrayList<>(totalByChunk.size());
        totalByChunk.long2IntEntrySet().fastForEach(entry -> {
            if (entry.getIntValue() >= 8) {
                ranked.add(new long[]{entry.getLongKey(), entry.getIntValue()});
            }
        });
        ranked.sort(Comparator.comparingLong((long[] a) -> a[1]).reversed());

        StringBuilder sb = new StringBuilder();
        sb.append("World: ").append(totalEntities).append(" entities (").append(totalItems).append(" items)");
        if (totalItems >= 200) {
            sb.append(" [HIGH ITEMS!]");
        }
        if (ranked.isEmpty()) {
            sb.append(" | Hotspots: None");
            return sb.toString();
        }
        sb.append(" | Top chunks: ");
        int limit = Math.min(3, ranked.size());
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            long key = ranked.get(i)[0];
            int count = (int)ranked.get(i)[1];
            int bx = (ChunkPos.getX(key) << 4) + 8;
            int bz = (ChunkPos.getZ(key) << 4) + 8;
            int items = itemsByChunk.get(key);
            int mobs = mobsByChunk.get(key);
            sb.append('[').append(bx).append(',').append(bz).append(": ").append(count)
                .append(" (").append(mobs).append("m/").append(items).append("i)]");
        }
        return sb.toString();
    }

    private static long parseMemArgMb(String raw) {
        if (raw == null || raw.isEmpty()) {
            return 0L;
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        try {
            if (s.endsWith("g")) {
                return Long.parseLong(s.substring(0, s.length() - 1)) * 1024L;
            }
            if (s.endsWith("m")) {
                return Long.parseLong(s.substring(0, s.length() - 1));
            }
            if (s.endsWith("k")) {
                return Long.parseLong(s.substring(0, s.length() - 1)) / 1024L;
            }
            return Long.parseLong(s) / 1048576L;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }
}
