package net.rustr.engine;

import java.util.concurrent.ConcurrentHashMap;
import net.rustr.CommonConfig;

public final class StringInternPool {
    private static final String MINECRAFT = "minecraft";
    private static final int MAX_ENTRIES = 131072;
    private static final int MAX_LENGTH = 96;
    private static final ConcurrentHashMap<String, String> POOL = new ConcurrentHashMap<>(4096);

    private StringInternPool() {
    }

    public static String intern(String value) {
        if (value == null || !CommonConfig.stringInternPool) {
            return value;
        }
        int len = value.length();
        if (len == 0) {
            return "";
        }
        if (len == 9 && MINECRAFT.equals(value)) {
            return MINECRAFT;
        }
        if (len > MAX_LENGTH) {
            return value;
        }
        String existing = POOL.get(value);
        if (existing != null) {
            return existing;
        }
        if (POOL.size() >= MAX_ENTRIES) {
            return value;
        }
        String raced = POOL.putIfAbsent(value, value);
        return raced != null ? raced : value;
    }
}
