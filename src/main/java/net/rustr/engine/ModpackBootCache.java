package net.rustr.engine;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.rustr.nativecore.RustBridge;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModpackBootCache {
    private static final Logger LOGGER = LoggerFactory.getLogger("RustR");
    private static final int MAX_ENTRIES = 16384;
    private static final Set<String> PACK_MISSES = ConcurrentHashMap.newKeySet(512);
    private static final AtomicBoolean DIRTY = new AtomicBoolean(false);
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static volatile Path cacheFile;

    private ModpackBootCache() {
    }

    public static void initialize() {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        try {
            String fp = computeModsFingerprint();
            Path dir = resolveCacheDir();
            Files.createDirectories(dir);
            Path target = dir.resolve("pack-" + fp + ".lz4");
            cacheFile = target;
            pruneOldCaches(dir, target.getFileName().toString());
            if (Files.isRegularFile(target) && RustBridge.isNativeReady()) {
                byte[] raw = RustBridge.loadDiskCache(target.toAbsolutePath().toString());
                if (raw != null && raw.length > 4) {
                    int loaded = decodeEntries(raw);
                    if (loaded > 0) {
                        LOGGER.info("[RustR] Loaded {} cached pack miss entries from Rust LZ4 cache", loaded);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isKnownPackMiss(String key) {
        return key != null && PACK_MISSES.contains(key);
    }

    public static void recordPackMiss(String key) {
        if (key != null && PACK_MISSES.size() < MAX_ENTRIES && PACK_MISSES.add(key)) {
            DIRTY.set(true);
        }
    }

    public static void flushAsync() {
        Path target = cacheFile;
        if (target == null || !RustBridge.isNativeReady() || !DIRTY.compareAndSet(true, false)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                byte[] encoded = encodeEntries();
                if (encoded != null && encoded.length > 0) {
                    RustBridge.saveDiskCache(target.toAbsolutePath().toString(), encoded);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    private static byte[] encodeEntries() {
        List<String> snapshot = new ArrayList<>(PACK_MISSES);
        if (snapshot.isEmpty()) {
            return null;
        }
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(snapshot.size() * 48);
            DataOutputStream dos = new DataOutputStream(baos);
            dos.writeInt(snapshot.size());
            for (String s : snapshot) {
                dos.writeUTF(s);
            }
            dos.flush();
            return baos.toByteArray();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int decodeEntries(byte[] raw) {
        try {
            DataInputStream dis = new DataInputStream(new ByteArrayInputStream(raw));
            int rawCount = dis.readInt();
            if (rawCount <= 0) {
                return 0;
            }
            int count = Math.min(MAX_ENTRIES, rawCount);
            int loaded = 0;
            for (int i = 0; i < count; i++) {
                String s = dis.readUTF();
                if (!s.isEmpty()) {
                    PACK_MISSES.add(s);
                    loaded++;
                }
            }
            return loaded;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Path resolveCacheDir() {
        try {
            Path gameDir = FMLPaths.GAMEDIR.get();
            if (gameDir != null) {
                return gameDir.resolve(".rustr-cache");
            }
        } catch (Throwable ignored) {
        }
        return Paths.get(".rustr-cache");
    }

    private static String computeModsFingerprint() {
        try {
            Path modsDir = FMLPaths.MODSDIR.get();
            List<String> items = new ArrayList<>();
            if (modsDir != null && Files.isDirectory(modsDir)) {
                try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, "*.jar")) {
                    for (Path p : stream) {
                        items.add(p.getFileName().toString() + ":" + Files.size(p) + ":" + Files.getLastModifiedTime(p).toMillis());
                    }
                }
            }
            Collections.sort(items);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String item : items) {
                md.update(item.getBytes(StandardCharsets.UTF_8));
                md.update((byte)'\n');
            }
            byte[] d = md.digest();
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(Character.forDigit((d[i] >> 4) & 0xF, 16));
                sb.append(Character.forDigit(d[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return "default";
        }
    }

    private static void pruneOldCaches(Path dir, String keepName) {
        try {
            List<Path> files = new ArrayList<>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "pack-*.lz4")) {
                for (Path p : stream) {
                    if (!p.getFileName().toString().equals(keepName)) {
                        files.add(p);
                    }
                }
            }
            if (files.size() <= 7) {
                return;
            }
            files.sort(Comparator.comparingLong((Path p) -> {
                try {
                    return Files.getLastModifiedTime(p).toMillis();
                } catch (Throwable ignored) {
                    return 0L;
                }
            }).reversed());
            for (int i = 7; i < files.size(); i++) {
                Files.deleteIfExists(files.get(i));
            }
        } catch (Throwable ignored) {
        }
    }
}
