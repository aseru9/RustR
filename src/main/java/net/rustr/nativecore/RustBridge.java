package net.rustr.nativecore;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RustBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("RustR");
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static volatile Path preferredBaseDir;
    private static volatile boolean nativeReady = false;
    private static volatile String backendStatus = "JAVA_FALLBACK";

    private static final ConcurrentHashMap<Long, byte[]> JAVA_SECTIONS = new ConcurrentHashMap<>(256);
    private static final ConcurrentHashMap<Long, Integer> JAVA_RAW_BYTES = new ConcurrentHashMap<>(256);
    private static final AtomicLong JAVA_COMPRESSED_BYTES = new AtomicLong(0L);
    private static final AtomicLong JAVA_RAW_SAVED_BYTES = new AtomicLong(0L);
    private static final AtomicLong JAVA_TOTAL_COMPACTED = new AtomicLong(0L);
    private static final AtomicLong JAVA_TOTAL_RESTORED = new AtomicLong(0L);

    private RustBridge() {
    }

    private static native int nativeInit();

    private static native boolean nativeTrimProcessMemory();

    private static native int nativeCompactSection(long key, long[] words);

    private static native long[] nativeRestoreSection(long key, int expectedLongs);

    private static native int nativeCompactBytes(long key, byte[] data);

    private static native byte[] nativeRestoreBytes(long key, int expectedLen);

    private static native boolean nativeReleaseSection(long key);

    private static native long nativeClearSections();

    private static native byte[] nativeCompressBytes(byte[] src, int offset, int len, int level);

    private static native byte[] nativeDecompressBytes(byte[] src, int offset, int len, int expectedLen);

    private static native byte[] nativeDecompressStream(byte[] src);

    private static native long nativeHashIntArray(int[] data);

    private static native void nativeResetRecipeIndex();

    private static native int nativeRegisterRecipeBatch(int[] stream);

    private static native int[] nativeQueryBestRecipeCandidates(int[] itemIds, int count);

    private static native boolean nativeGenerateMipChainPtr(long[] ptrs, int baseW, int baseH);

    private static native boolean nativeSaveDiskCache(String path, byte[] data);

    private static native byte[] nativeLoadDiskCache(String path);

    private static native byte[] nativeRegionCacheGet(long key);

    private static native void nativeRegionCachePut(long key, byte[] data);

    private static native void nativeRegionCacheInvalidate(long key);

    private static native void nativeRegionCacheClear();

    private static native long[] nativeStats();

    public static void setPreferredBaseDir(Path baseDir) {
        preferredBaseDir = baseDir;
    }

    public static void bootstrap() {
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        String platform = resolvePlatformDir();
        String libName = resolveLibraryName();
        if (platform == null || libName == null) {
            backendStatus = "JAVA_FALLBACK";
            return;
        }

        String resourcePath = "/natives/" + platform + "/" + libName;
        String metaPath = "/natives/" + platform + "/rustr_native.meta";
        try (InputStream probe = RustBridge.class.getResourceAsStream(resourcePath)) {
            if (probe == null) {
                backendStatus = "JAVA_FALLBACK";
                return;
            }
        } catch (IOException ignored) {
            backendStatus = "JAVA_FALLBACK";
            return;
        }

        String expectedHash = readExpectedHash(metaPath);
        String cachedName = resolveCachedLibraryName(libName, expectedHash);
        Path[] candidateDirs = resolveNativeCandidateDirs(platform);
        Throwable lastErr = null;

        for (Path cacheDir : candidateDirs) {
            if (cacheDir == null) {
                continue;
            }
            Path target = cacheDir.resolve(cachedName);
            try {
                Files.createDirectories(cacheDir);
                boolean validCached = Files.isRegularFile(target) && verifyHash(target, expectedHash);
                if (!validCached) {
                    extractWithSelfHeal(resourcePath, cacheDir, target, expectedHash);
                }
                System.load(target.toAbsolutePath().toString());
                int abi = nativeInit();
                if (abi == 1) {
                    nativeReady = true;
                    backendStatus = "RUST_NATIVE (" + platform + ")";
                    LOGGER.info("[RustR] Native Rust engine active ({})", platform);
                    return;
                }
            } catch (Throwable t) {
                lastErr = t;
            }
        }

        nativeReady = false;
        backendStatus = "JAVA_FALLBACK";
        LOGGER.warn(
            "[RustR] Native library unavailable ({}), using pure Java engine",
            lastErr != null ? lastErr.getMessage() : "load failed"
        );
    }

    private static Path[] resolveNativeCandidateDirs(String platform) {
        Path base = preferredBaseDir;
        Path instanceDir = base != null ? base.resolve(".rustr-natives").resolve(platform) : null;
        String tmpProp = System.getProperty("java.io.tmpdir", "");
        Path tmpDir = !tmpProp.isEmpty() ? Paths.get(tmpProp, "rustr-natives", platform) : null;
        Path homeDir = Paths.get(System.getProperty("user.home", "."), ".rustr", "natives", platform);
        return new Path[]{instanceDir, tmpDir, homeDir};
    }

    private static String resolveCachedLibraryName(String libName, String expectedHash) {
        if (expectedHash == null || expectedHash.length() < 12) {
            return libName;
        }
        int dot = libName.lastIndexOf('.');
        String tag = expectedHash.substring(0, 12);
        return dot > 0 ? (libName.substring(0, dot) + "-" + tag + libName.substring(dot)) : (libName + "-" + tag);
    }

    private static void extractWithSelfHeal(String resourcePath, Path cacheDir, Path target, String expectedHash) throws IOException {
        for (int attempt = 0; attempt < 2; attempt++) {
            if (Files.isRegularFile(target) && verifyHash(target, expectedHash)) {
                return;
            }
            Path tmp = Files.createTempFile(cacheDir, "rustr-", ".tmp");
            try {
                try (InputStream in = RustBridge.class.getResourceAsStream(resourcePath)) {
                    if (in == null) {
                        throw new IOException("Missing native resource: " + resourcePath);
                    }
                    Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                if (!verifyHash(tmp, expectedHash)) {
                    continue;
                }
                try {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException moveErr) {
                    if (Files.isRegularFile(target) && verifyHash(target, expectedHash)) {
                        return;
                    }
                    throw moveErr;
                }
                if (verifyHash(target, expectedHash)) {
                    return;
                }
            } finally {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
        }
        throw new IOException("Native integrity verification failed");
    }

    private static String readExpectedHash(String metaPath) {
        try (InputStream in = RustBridge.class.getResourceAsStream(metaPath)) {
            if (in == null) {
                return null;
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
            if (text.startsWith("sha256=")) {
                text = text.substring(7).trim();
            }
            return text.length() == 64 ? text : null;
        } catch (IOException ignored) {
            return null;
        }
    }

    private static boolean verifyHash(Path file, String expectedHash) {
        if (expectedHash == null) {
            return true;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    md.update(buf, 0, n);
                }
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(64);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return expectedHash.equals(sb.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String resolvePlatformDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        boolean x64 = arch.contains("amd64") || arch.contains("x86_64");
        boolean arm64 = arch.contains("aarch64") || arch.contains("arm64");
        if (os.contains("win") && x64) {
            return "windows-x86_64";
        }
        if (os.contains("linux")) {
            if (x64) {
                return "linux-x86_64";
            }
            if (arm64) {
                return "linux-aarch64";
            }
        }
        if (os.contains("mac")) {
            if (arm64) {
                return "macos-aarch64";
            }
            if (x64) {
                return "macos-x86_64";
            }
        }
        return null;
    }

    private static String resolveLibraryName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return "rustr_native.dll";
        }
        if (os.contains("linux")) {
            return "librustr_native.so";
        }
        if (os.contains("mac")) {
            return "librustr_native.dylib";
        }
        return null;
    }

    public static boolean isNativeReady() {
        return nativeReady;
    }

    public static String getBackendStatus() {
        return backendStatus;
    }

    public static boolean trimProcessMemory() {
        if (!nativeReady) {
            return false;
        }
        try {
            return nativeTrimProcessMemory();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int compactSection(long key, long[] words) {
        if (words == null || words.length == 0) {
            return -1;
        }
        if (nativeReady) {
            try {
                return nativeCompactSection(key, words);
            } catch (Throwable ignored) {
            }
        }
        return javaCompactSection(key, words);
    }

    public static long[] restoreSection(long key, int expectedLongs) {
        if (expectedLongs <= 0) {
            return null;
        }
        if (nativeReady) {
            try {
                long[] restored = nativeRestoreSection(key, expectedLongs);
                if (restored != null && restored.length == expectedLongs) {
                    return restored;
                }
            } catch (Throwable ignored) {
            }
        }
        return javaRestoreSection(key, expectedLongs);
    }

    public static int compactBytes(long key, byte[] data) {
        if (!nativeReady || data == null || data.length == 0) {
            return -1;
        }
        try {
            return nativeCompactBytes(key, data);
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public static byte[] restoreBytes(long key, int expectedLen) {
        if (!nativeReady || expectedLen <= 0) {
            return null;
        }
        try {
            byte[] restored = nativeRestoreBytes(key, expectedLen);
            return restored != null && restored.length == expectedLen ? restored : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean releaseSection(long key) {
        boolean removed = false;
        if (nativeReady) {
            try {
                removed = nativeReleaseSection(key);
            } catch (Throwable ignored) {
            }
        }
        byte[] prev = JAVA_SECTIONS.remove(key);
        Integer prevRaw = JAVA_RAW_BYTES.remove(key);
        if (prev != null) {
            JAVA_COMPRESSED_BYTES.addAndGet(-prev.length);
            if (prevRaw != null) {
                JAVA_RAW_SAVED_BYTES.addAndGet(-prevRaw);
            }
            removed = true;
        }
        return removed;
    }

    public static long clearSections() {
        long count = 0L;
        if (nativeReady) {
            try {
                count += nativeClearSections();
            } catch (Throwable ignored) {
            }
        }
        count += JAVA_SECTIONS.size();
        JAVA_SECTIONS.clear();
        JAVA_RAW_BYTES.clear();
        JAVA_COMPRESSED_BYTES.set(0L);
        JAVA_RAW_SAVED_BYTES.set(0L);
        return count;
    }

    public static byte[] compressBytes(byte[] src, int offset, int len, int level) {
        if (!nativeReady || src == null || offset < 0 || len <= 0 || offset > src.length || len > src.length - offset) {
            return null;
        }
        try {
            return nativeCompressBytes(src, offset, len, level);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static byte[] decompressBytes(byte[] src, int offset, int len, int expectedLen) {
        if (!nativeReady
            || src == null
            || offset < 0
            || len <= 0
            || expectedLen <= 0
            || expectedLen > 8388608
            || offset > src.length
            || len > src.length - offset) {
            return null;
        }
        try {
            return nativeDecompressBytes(src, offset, len, expectedLen);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static long hashIntArray(int[] data) {
        if (data == null || data.length == 0) {
            return 0L;
        }
        if (nativeReady && data.length >= 24) {
            try {
                return nativeHashIntArray(data);
            } catch (Throwable ignored) {
            }
        }
        long h = 0xcbf29ce484222325L;
        for (int v : data) {
            h ^= (v & 0xffffffffL);
            h *= 0x100000001b3L;
        }
        h ^= data.length * 0x9e3779b97f4a7c15L;
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        return h;
    }

    public static void resetRecipeIndex() {
        if (nativeReady) {
            try {
                nativeResetRecipeIndex();
            } catch (Throwable ignored) {
            }
        }
    }

    public static int registerRecipeBatch(int[] stream) {
        if (!nativeReady || stream == null || stream.length < 2) {
            return 0;
        }
        try {
            return nativeRegisterRecipeBatch(stream);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static int[] queryBestRecipeCandidates(int[] itemIds, int count) {
        if (!nativeReady || itemIds == null || count <= 0 || count > itemIds.length) {
            return null;
        }
        try {
            return nativeQueryBestRecipeCandidates(itemIds, count);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean generateMipChainPtr(long[] ptrs, int baseW, int baseH) {
        if (!nativeReady || ptrs == null || ptrs.length < 2 || ptrs.length > 16 || baseW < 2 || baseH < 2 || baseW > 16384 || baseH > 16384) {
            return false;
        }
        try {
            return nativeGenerateMipChainPtr(ptrs, baseW, baseH);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static byte[] decompressStream(byte[] src) {
        if (!nativeReady || src == null || src.length == 0) {
            return null;
        }
        try {
            return nativeDecompressStream(src);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean saveDiskCache(String path, byte[] data) {
        if (!nativeReady || path == null || data == null || data.length == 0) {
            return false;
        }
        try {
            return nativeSaveDiskCache(path, data);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static byte[] loadDiskCache(String path) {
        if (!nativeReady || path == null) {
            return null;
        }
        try {
            return nativeLoadDiskCache(path);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static byte[] regionCacheGet(long key) {
        if (!nativeReady) {
            return null;
        }
        try {
            return nativeRegionCacheGet(key);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void regionCachePut(long key, byte[] data) {
        if (nativeReady && data != null && data.length > 0) {
            try {
                nativeRegionCachePut(key, data);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void regionCacheInvalidate(long key) {
        if (nativeReady) {
            try {
                nativeRegionCacheInvalidate(key);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void clearRegionCache() {
        if (nativeReady) {
            try {
                nativeRegionCacheClear();
            } catch (Throwable ignored) {
            }
        }
    }

    public static long[] getStats() {
        long[] stats = new long[11];
        if (nativeReady) {
            try {
                long[] n = nativeStats();
                if (n != null && n.length >= 11) {
                    System.arraycopy(n, 0, stats, 0, 11);
                }
            } catch (Throwable ignored) {
            }
        }
        stats[0] += JAVA_SECTIONS.size();
        stats[1] += JAVA_COMPRESSED_BYTES.get();
        stats[2] += JAVA_RAW_SAVED_BYTES.get();
        stats[3] += JAVA_TOTAL_COMPACTED.get();
        stats[4] += JAVA_TOTAL_RESTORED.get();
        return stats;
    }

    private static int javaCompactSection(long key, long[] words) {
        int rawLen = words.length * 8;
        byte[] raw = new byte[rawLen];
        for (int i = 0; i < words.length; i++) {
            long v = words[i];
            int base = i << 3;
            raw[base] = (byte)v;
            raw[base + 1] = (byte)(v >>> 8);
            raw[base + 2] = (byte)(v >>> 16);
            raw[base + 3] = (byte)(v >>> 24);
            raw[base + 4] = (byte)(v >>> 32);
            raw[base + 5] = (byte)(v >>> 40);
            raw[base + 6] = (byte)(v >>> 48);
            raw[base + 7] = (byte)(v >>> 56);
        }
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(rawLen / 2);
            byte[] buf = new byte[1024];
            while (!deflater.finished()) {
                int n = deflater.deflate(buf);
                if (n > 0) {
                    out.write(buf, 0, n);
                } else if (deflater.needsInput()) {
                    break;
                }
            }
            byte[] compressed = out.toByteArray();
            if (compressed.length * 100 >= rawLen * 88) {
                return -1;
            }
            byte[] prev = JAVA_SECTIONS.put(key, compressed);
            Integer prevRaw = JAVA_RAW_BYTES.put(key, rawLen);
            if (prev != null) {
                JAVA_COMPRESSED_BYTES.addAndGet(-prev.length);
            }
            if (prevRaw != null) {
                JAVA_RAW_SAVED_BYTES.addAndGet(-prevRaw);
            }
            JAVA_COMPRESSED_BYTES.addAndGet(compressed.length);
            JAVA_RAW_SAVED_BYTES.addAndGet(rawLen);
            JAVA_TOTAL_COMPACTED.incrementAndGet();
            return compressed.length;
        } finally {
            deflater.end();
        }
    }

    private static long[] javaRestoreSection(long key, int expectedLongs) {
        byte[] compressed = JAVA_SECTIONS.remove(key);
        Integer prevRaw = JAVA_RAW_BYTES.remove(key);
        if (compressed == null) {
            return null;
        }
        JAVA_COMPRESSED_BYTES.addAndGet(-compressed.length);
        if (prevRaw != null) {
            JAVA_RAW_SAVED_BYTES.addAndGet(-prevRaw);
        }
        JAVA_TOTAL_RESTORED.incrementAndGet();

        int rawLen = expectedLongs * 8;
        byte[] raw = new byte[rawLen];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            int offset = 0;
            while (!inflater.finished() && offset < rawLen) {
                int n = inflater.inflate(raw, offset, rawLen - offset);
                if (n <= 0) {
                    break;
                }
                offset += n;
            }
            if (offset != rawLen) {
                return null;
            }
            long[] out = new long[expectedLongs];
            for (int i = 0; i < expectedLongs; i++) {
                int b = i << 3;
                out[i] = (raw[b] & 0xFFL)
                    | ((raw[b + 1] & 0xFFL) << 8)
                    | ((raw[b + 2] & 0xFFL) << 16)
                    | ((raw[b + 3] & 0xFFL) << 24)
                    | ((raw[b + 4] & 0xFFL) << 32)
                    | ((raw[b + 5] & 0xFFL) << 40)
                    | ((raw[b + 6] & 0xFFL) << 48)
                    | ((raw[b + 7] & 0xFFL) << 56);
            }
            return out;
        } catch (Throwable ignored) {
            return null;
        } finally {
            inflater.end();
        }
    }
}
