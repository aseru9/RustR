package net.rustr.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.rustr.ClientConfig;
import net.rustr.CommonConfig;
import net.rustr.compat.CompatRegistry;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class ConfigCommandHelper {
    private static final Map<String, ModConfigSpec.ConfigValue<?>> COMMON_KEYS = buildCommonMap();
    private static final Map<String, ModConfigSpec.ConfigValue<?>> CLIENT_KEYS = buildClientMap();
    private static final Map<String, List<String>> COMMON_GROUPS = buildCommonGroups();
    private static final Map<String, List<String>> CLIENT_GROUPS = buildClientGroups();

    private ConfigCommandHelper() {
    }

    public static Set<String> commonKeys() {
        return COMMON_KEYS.keySet();
    }

    public static Set<String> clientKeys() {
        return CLIENT_KEYS.keySet();
    }

    public static List<String> suggestValues(boolean client, String key) {
        Map<String, ModConfigSpec.ConfigValue<?>> map = client ? CLIENT_KEYS : COMMON_KEYS;
        String resolved = resolveKey(map, key);
        if (client && "backgroundFpsLimit".equals(resolved)) {
            return List.of("5", "10", "15", "30", "60", "default");
        }
        if (!client && "structureTemplateCacheLimit".equals(resolved)) {
            return List.of("32", "64", "96", "128", "256", "default");
        }
        return List.of("true", "false", "default");
    }

    public static List<String> listSettingLines(boolean client) {
        Map<String, ModConfigSpec.ConfigValue<?>> map = client ? CLIENT_KEYS : COMMON_KEYS;
        Map<String, List<String>> groups = client ? CLIENT_GROUPS : COMMON_GROUPS;
        boolean loaded = client ? ClientConfig.isLoaded() : CommonConfig.isLoaded();
        if (!loaded) {
            return List.of("[RustR] Config not loaded yet.");
        }
        List<String> lines = new ArrayList<>(groups.size() + 1);
        lines.add(client ? "[RustR Client Settings] (use /rustrc settings <key> <value|default>)" : "[RustR Common Settings] (use /rustr settings <key> <value|default>)");
        for (Map.Entry<String, List<String>> group : groups.entrySet()) {
            StringBuilder sb = new StringBuilder("  [").append(group.getKey()).append("] ");
            int i = 0;
            for (String key : group.getValue()) {
                ModConfigSpec.ConfigValue<?> val = map.get(key);
                if (val == null) {
                    continue;
                }
                if (i++ > 0) {
                    sb.append(", ");
                }
                sb.append(key).append('=').append(val.get());
                String conflict = CompatRegistry.conflictReasonForConfigKey(key);
                if (conflict != null) {
                    sb.append('[').append(conflict).append(']');
                }
            }
            lines.add(sb.toString());
        }
        return lines;
    }

    public static String getSetting(boolean client, String rawKey) {
        Map<String, ModConfigSpec.ConfigValue<?>> map = client ? CLIENT_KEYS : COMMON_KEYS;
        String key = resolveKey(map, rawKey);
        ModConfigSpec.ConfigValue<?> val = key != null ? map.get(key) : null;
        if (val == null) {
            return "[RustR] Unknown setting: " + rawKey;
        }
        boolean loaded = client ? ClientConfig.isLoaded() : CommonConfig.isLoaded();
        if (!loaded) {
            return "[RustR] Config not loaded yet.";
        }
        String conflict = CompatRegistry.conflictReasonForConfigKey(key);
        String suffix = conflict != null ? (" (managed by " + conflict + ")") : "";
        return "[RustR] " + key + " = " + val.get() + " (default: " + val.getDefault() + ")" + suffix;
    }

    public static String setSetting(boolean client, String rawKey, String rawValue, Runnable onLeafChanged) {
        Map<String, ModConfigSpec.ConfigValue<?>> map = client ? CLIENT_KEYS : COMMON_KEYS;
        String key = resolveKey(map, rawKey);
        ModConfigSpec.ConfigValue<?> val = key != null ? map.get(key) : null;
        if (val == null) {
            return "[RustR] Unknown setting: " + rawKey;
        }
        boolean loaded = client ? ClientConfig.isLoaded() : CommonConfig.isLoaded();
        if (!loaded) {
            return "[RustR] Config not loaded yet.";
        }
        String conflict = CompatRegistry.conflictReasonForConfigKey(key);
        String conflictNote = conflict != null ? (" [note: auto-disabled while " + conflict + " is installed]") : "";
        boolean resetDefault = "default".equalsIgnoreCase(rawValue) || "reset".equalsIgnoreCase(rawValue);
        try {
            if (val instanceof ModConfigSpec.BooleanValue bv) {
                boolean parsed;
                if (resetDefault) {
                    parsed = Boolean.TRUE.equals(bv.getDefault());
                } else if ("true".equalsIgnoreCase(rawValue) || "false".equalsIgnoreCase(rawValue)) {
                    parsed = Boolean.parseBoolean(rawValue);
                } else {
                    return "[RustR] Expected true, false, or default for " + key;
                }
                boolean prevLeaf = client && ClientConfig.hiddenLeafCulling;
                bv.set(parsed);
                if (client) {
                    ClientConfig.SPEC.save();
                    ClientConfig.bake();
                    if (onLeafChanged != null && prevLeaf != ClientConfig.hiddenLeafCulling) {
                        onLeafChanged.run();
                    } else {
                        WorldOptState.clearTransientCaches();
                    }
                } else {
                    CommonConfig.SPEC.save();
                    CommonConfig.bake();
                    if ("adaptiveMemoryTrim".equals(key)) {
                        MemoryGuardian.onCommonConfigLoaded();
                    }
                }
                return "[RustR] Set " + key + " = " + parsed
                    + (resetDefault ? " (default applied & saved)" : " (applied & saved)")
                    + conflictNote;
            }
            if (val instanceof ModConfigSpec.IntValue iv) {
                int parsed = resetDefault ? iv.getDefault() : Integer.parseInt(rawValue.trim());
                if (client && "backgroundFpsLimit".equals(key) && (parsed < 5 || parsed > 60)) {
                    return "[RustR] Value out of range (5..60) for " + key;
                }
                if (!client && "structureTemplateCacheLimit".equals(key) && (parsed < 32 || parsed > 4096)) {
                    return "[RustR] Value out of range (32..4096) for " + key;
                }
                iv.set(parsed);
                if (client) {
                    ClientConfig.SPEC.save();
                    ClientConfig.bake();
                } else {
                    CommonConfig.SPEC.save();
                    CommonConfig.bake();
                }
                return "[RustR] Set " + key + " = " + parsed
                    + (resetDefault ? " (default applied & saved)" : " (applied & saved)")
                    + conflictNote;
            }
            return "[RustR] Unsupported setting type for " + key;
        } catch (NumberFormatException e) {
            return "[RustR] Invalid number for " + key + ": " + rawValue;
        } catch (Throwable t) {
            return "[RustR] Failed to update " + key + ": " + t.getMessage();
        }
    }

    public static String resetAll(boolean client, Runnable onLeafChanged) {
        Map<String, ModConfigSpec.ConfigValue<?>> map = client ? CLIENT_KEYS : COMMON_KEYS;
        boolean loaded = client ? ClientConfig.isLoaded() : CommonConfig.isLoaded();
        if (!loaded) {
            return "[RustR] Config not loaded yet.";
        }
        try {
            boolean prevLeaf = client && ClientConfig.hiddenLeafCulling;
            int changed = 0;
            for (ModConfigSpec.ConfigValue<?> val : map.values()) {
                if (val instanceof ModConfigSpec.BooleanValue bv) {
                    boolean def = Boolean.TRUE.equals(bv.getDefault());
                    if (Boolean.TRUE.equals(bv.get()) != def) {
                        bv.set(def);
                        changed++;
                    }
                } else if (val instanceof ModConfigSpec.IntValue iv) {
                    int def = iv.getDefault();
                    if (iv.get() != def) {
                        iv.set(def);
                        changed++;
                    }
                }
            }
            if (client) {
                ClientConfig.SPEC.save();
                ClientConfig.bake();
                if (onLeafChanged != null && prevLeaf != ClientConfig.hiddenLeafCulling) {
                    onLeafChanged.run();
                } else {
                    WorldOptState.clearTransientCaches();
                }
                return "[RustR] Reset Client settings to defaults (" + changed + " changed, applied & saved)";
            }
            CommonConfig.SPEC.save();
            CommonConfig.bake();
            MemoryGuardian.onCommonConfigLoaded();
            return "[RustR] Reset Common settings to defaults (" + changed + " changed, applied & saved)";
        } catch (Throwable t) {
            return "[RustR] Failed to reset settings: " + t.getMessage();
        }
    }

    private static String resolveKey(Map<String, ModConfigSpec.ConfigValue<?>> map, String rawKey) {
        if (rawKey == null || rawKey.isEmpty()) {
            return null;
        }
        if (map.containsKey(rawKey)) {
            return rawKey;
        }
        for (String candidate : map.keySet()) {
            if (candidate.equalsIgnoreCase(rawKey)) {
                return candidate;
            }
        }
        return null;
    }

    private static Map<String, List<String>> buildCommonGroups() {
        Map<String, List<String>> g = new LinkedHashMap<>();
        g.put("Startup", List.of("parallelBootPreload", "lazyDataFixer", "zipPackIndexCache"));
        g.put("Memory", List.of("coldChunkCompaction", "adaptiveMemoryTrim", "nativeOsTrim", "structureTemplateCacheLimit", "stringInternPool", "uniformLightCollapse", "compactStateNeighbours"));
        g.put("Server", List.of("clampSpawnChunkRadius", "fastRecipeCache", "hopperFastSkip", "entityPushSkip", "entityFluidSkip", "voxelShapeFastPath", "zeroVelocityMoveSkip", "itemFullStackSkip", "biomeManagerCache", "fastNoiseAndMath", "mobSensingCache", "xpOrbClumping", "pathfindingCache", "explosionFastRay", "poiFastEmpty", "smoothThreadPriority", "compressionBufferReuse", "rustRegionDecompress", "singleplayerChunkStreamBoost"));
        return g;
    }

    private static Map<String, List<String>> buildClientGroups() {
        Map<String, List<String>> g = new LinkedHashMap<>();
        g.put("Rendering", List.of("hiddenLeafCulling", "skyFogLightCaching", "entityShadowCulling", "signTextDistanceCull", "itemFrameBackfaceCull", "particleDistanceCull", "idleClientBlockEntityCull", "nativeMipmapGeneration", "shaderShadowOptimization", "entityLightCache", "adaptiveFpsBudget", "backgroundFpsSaver", "backgroundFpsLimit"));
        g.put("Client", List.of("lazyCreativeSearch", "lazyRecipeBook", "deferredJeiInit", "ambientParticleThrottle", "nameTagWidthCache", "inaudibleSoundSkip", "instantLanguageReload", "fastIpPing"));
        return g;
    }

    private static Map<String, ModConfigSpec.ConfigValue<?>> buildCommonMap() {
        Map<String, ModConfigSpec.ConfigValue<?>> m = new LinkedHashMap<>();
        m.put("parallelBootPreload", CommonConfig.PARALLEL_BOOT_PRELOAD);
        m.put("lazyDataFixer", CommonConfig.LAZY_DATA_FIXER);
        m.put("zipPackIndexCache", CommonConfig.ZIP_PACK_INDEX_CACHE);
        m.put("coldChunkCompaction", CommonConfig.COLD_CHUNK_COMPACTION);
        m.put("adaptiveMemoryTrim", CommonConfig.ADAPTIVE_MEMORY_TRIM);
        m.put("nativeOsTrim", CommonConfig.NATIVE_OS_TRIM);
        m.put("structureTemplateCacheLimit", CommonConfig.STRUCTURE_TEMPLATE_CACHE_LIMIT);
        m.put("stringInternPool", CommonConfig.STRING_INTERN_POOL);
        m.put("uniformLightCollapse", CommonConfig.UNIFORM_LIGHT_COLLAPSE);
        m.put("compactStateNeighbours", CommonConfig.COMPACT_STATE_NEIGHBOURS);
        m.put("clampSpawnChunkRadius", CommonConfig.CLAMP_SPAWN_CHUNK_RADIUS);
        m.put("fastRecipeCache", CommonConfig.FAST_RECIPE_CACHE);
        m.put("hopperFastSkip", CommonConfig.HOPPER_FAST_SKIP);
        m.put("entityPushSkip", CommonConfig.ENTITY_PUSH_SKIP);
        m.put("entityFluidSkip", CommonConfig.ENTITY_FLUID_SKIP);
        m.put("voxelShapeFastPath", CommonConfig.VOXEL_SHAPE_FAST_PATH);
        m.put("zeroVelocityMoveSkip", CommonConfig.ZERO_VELOCITY_MOVE_SKIP);
        m.put("itemFullStackSkip", CommonConfig.ITEM_FULL_STACK_SKIP);
        m.put("biomeManagerCache", CommonConfig.BIOME_MANAGER_CACHE);
        m.put("fastNoiseAndMath", CommonConfig.FAST_NOISE_AND_MATH);
        m.put("mobSensingCache", CommonConfig.MOB_SENSING_CACHE);
        m.put("xpOrbClumping", CommonConfig.XP_ORB_CLUMPING);
        m.put("pathfindingCache", CommonConfig.PATHFINDING_CACHE);
        m.put("explosionFastRay", CommonConfig.EXPLOSION_FAST_RAY);
        m.put("poiFastEmpty", CommonConfig.POI_FAST_EMPTY);
        m.put("smoothThreadPriority", CommonConfig.SMOOTH_THREAD_PRIORITY);
        m.put("compressionBufferReuse", CommonConfig.COMPRESSION_BUFFER_REUSE);
        m.put("rustRegionDecompress", CommonConfig.RUST_REGION_DECOMPRESS);
        m.put("singleplayerChunkStreamBoost", CommonConfig.SINGLEPLAYER_CHUNK_STREAM_BOOST);
        return m;
    }

    private static Map<String, ModConfigSpec.ConfigValue<?>> buildClientMap() {
        Map<String, ModConfigSpec.ConfigValue<?>> m = new LinkedHashMap<>();
        m.put("hiddenLeafCulling", ClientConfig.HIDDEN_LEAF_CULLING);
        m.put("skyFogLightCaching", ClientConfig.SKY_FOG_LIGHT_CACHING);
        m.put("entityShadowCulling", ClientConfig.ENTITY_SHADOW_CULLING);
        m.put("signTextDistanceCull", ClientConfig.SIGN_TEXT_DISTANCE_CULL);
        m.put("itemFrameBackfaceCull", ClientConfig.ITEM_FRAME_BACKFACE_CULL);
        m.put("particleDistanceCull", ClientConfig.PARTICLE_DISTANCE_CULL);
        m.put("idleClientBlockEntityCull", ClientConfig.IDLE_CLIENT_BLOCK_ENTITY_CULL);
        m.put("nativeMipmapGeneration", ClientConfig.NATIVE_MIPMAP_GENERATION);
        m.put("shaderShadowOptimization", ClientConfig.SHADER_SHADOW_OPTIMIZATION);
        m.put("entityLightCache", ClientConfig.ENTITY_LIGHT_CACHE);
        m.put("adaptiveFpsBudget", ClientConfig.ADAPTIVE_FPS_BUDGET);
        m.put("backgroundFpsSaver", ClientConfig.BACKGROUND_FPS_SAVER);
        m.put("backgroundFpsLimit", ClientConfig.BACKGROUND_FPS_LIMIT);
        m.put("lazyCreativeSearch", ClientConfig.LAZY_CREATIVE_SEARCH);
        m.put("lazyRecipeBook", ClientConfig.LAZY_RECIPE_BOOK);
        m.put("deferredJeiInit", ClientConfig.DEFERRED_JEI_INIT);
        m.put("ambientParticleThrottle", ClientConfig.AMBIENT_PARTICLE_THROTTLE);
        m.put("nameTagWidthCache", ClientConfig.NAME_TAG_WIDTH_CACHE);
        m.put("inaudibleSoundSkip", ClientConfig.INAUDIBLE_SOUND_SKIP);
        m.put("instantLanguageReload", ClientConfig.INSTANT_LANGUAGE_RELOAD);
        m.put("fastIpPing", ClientConfig.FAST_IP_PING);
        return m;
    }
}
