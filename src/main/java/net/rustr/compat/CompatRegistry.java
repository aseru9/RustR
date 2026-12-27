package net.rustr.compat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.LoadingModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CompatRegistry {
    private static final Logger LOGGER = LoggerFactory.getLogger("RustR");
    public static final String OVERRIDE_FILE = "rustr-mixins.properties";
    private static final ConcurrentHashMap<String, String> SKIPPED = new ConcurrentHashMap<>();
    private static volatile Set<String> userDisabled;

    private CompatRegistry() {
    }

    public static boolean isModLoaded(String modId) {
        try {
            LoadingModList mods = FMLLoader.getLoadingModList();
            if (mods == null) {
                mods = LoadingModList.get();
            }
            return mods != null && mods.getModFileById(modId) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String firstLoaded(String... modIds) {
        for (String id : modIds) {
            if (isModLoaded(id)) {
                return id;
            }
        }
        return null;
    }

    public static boolean shouldApplyMixin(String mixinClassName) {
        String simple = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        Set<String> overrides = loadUserOverrides();
        if (overrides.contains(simple) || overrides.contains(mixinClassName)) {
            SKIPPED.putIfAbsent(simple, "disabled:config");
            return false;
        }

        if ("JeiParallelSearchMixin".equals(simple) && !isModLoaded("jei")) {
            return false;
        }

        String[] conflicts = conflictModsFor(simple);
        if (conflicts != null) {
            String found = firstLoaded(conflicts);
            if (found != null) {
                SKIPPED.putIfAbsent(simple, "conflict:" + found);
                return false;
            }
        }
        return true;
    }

    public static String[] conflictModsFor(String simpleMixin) {
        return switch (simpleMixin) {
            case "LazyDataFixerMixin" -> new String[]{"modernfix", "fastboot", "lazydfu", "fastload"};
            case "LazyCreativeSearchMixin", "ZipPackIndexMixin" -> new String[]{"modernfix"};
            case "PalettedContainerCompactMixin" -> new String[]{"c2me", "c2me_base", "moonrise", "noisium"};
            case "FastRecipeCacheMixin" -> new String[]{"fastbench", "fastworkbench", "fastsuite", "recipeessentials", "polymorph"};
            case "FurnaceNegativeCacheMixin" -> new String[]{"fastfurnace", "fastbench", "fastworkbench", "fastsuite", "recipeessentials"};
            case "SmoothThreadPriorityMixin" -> new String[]{"smoothboot"};
            case "HopperFastSkipMixin", "EntityPushSkipMixin", "EntitySectionCheckMixin", "MobSensingCacheMixin", "WalkNodeCacheMixin", "ExplosionFastRayMixin", "PoiSectionFastEmptyMixin", "EntityFluidSkipMixin", "VoxelShapeFastPathMixin", "BiomeManagerCacheMixin" -> new String[]{
                "lithium", "radium", "canary"
            };
            case "ZeroVelocityMoveSkipMixin" -> new String[]{"lithium", "radium", "canary", "valkyrienskies", "vs2", "physicsmod"};
            case "XpOrbClumpMixin" -> new String[]{"clumps", "xp_clumps"};
            case "CompressionBufferReuseMixin", "CompressionDecoderRustMixin" -> new String[]{"krypton", "krypton_fnp", "krypton_neoforge", "raknetify", "packetfixer", "xlpackets", "connectivity"};
            case "NettyFlushCoalesceMixin" -> new String[]{"krypton", "krypton_fnp", "krypton_neoforge", "raknetify", "connectivity"};
            case "BakedQuadDedupMixin", "SimpleBakedModelCompactMixin", "MultiPartBakedModelCompactMixin", "StateHolderCompactMixin" -> new String[]{
                "ferritecore"
            };
            case "ResourceLocationInternMixin" -> new String[]{
                "ferritecore", "modernfix"
            };
            case "DataLayerCompactMixin" -> new String[]{"scalablelux", "starlight"};
            case "FastImprovedNoiseMixin", "RegionFileRustReadMixin" -> new String[]{"c2me", "c2me_base", "noisium"};
            case "ParticleDistanceCullMixin", "ParticleAirCollisionMixin" -> new String[]{"particle_core", "asyncparticles"};
            case "SingleplayerChunkStreamMixin" -> new String[]{"chunksending"};
            case "InstantLanguageReloadMixin" -> new String[]{"languagereload", "fastlang", "instantlang", "caxton", "modernui"};
            case "FastIpPingMixin" -> new String[]{"fastipping"};
            case "InaudibleSoundSkipMixin" -> new String[]{"fastsounds", "sound_physics_remastered"};
            case "ItemEntityFullStackSkipMixin" -> new String[]{"getittogetherdrops", "itemphysic"};
            case "LivingEntityLeakFixMixin" -> new String[]{"memoryleakfix", "alltheleaks"};
            case "HiddenLeafCullMixin" -> new String[]{"moreculling", "cullleaves", "cull-fewer-leaves", "sodiumleafculling", "betterleaves"};
            case "SignTextCullMixin" -> new String[]{"moreculling", "enhancedblockentities"};
            case "ItemFrameCullMixin" -> new String[]{"moreculling", "entityculling", "fastitemframes"};
            case "LightTextureCacheMixin" -> new String[]{"badoptimizations"};
            case "SkyColorCacheMixin", "FogColorCacheMixin" -> new String[]{"badoptimizations", "distanthorizons", "voxy"};
            case "BackgroundFpsSaverMixin" -> new String[]{"dynamic_fps", "dynamicfps", "fpsreducer"};
            case "NativeMipmapMixin" -> new String[]{"quick_pack", "quickpack", "immediatelyfast", "vulkanmod"};
            case "ShaderShadowEntityCullMixin", "ShaderShadowBlockEntityCullMixin" -> new String[]{"fastershadowmapper"};
            default -> null;
        };
    }

    public static String conflictReasonForConfigKey(String key) {
        return switch (key) {
            case "lazyDataFixer" -> firstLoaded("modernfix", "fastboot", "lazydfu", "fastload");
            case "lazyCreativeSearch", "zipPackIndexCache" -> firstLoaded("modernfix");
            case "coldChunkCompaction" -> firstLoaded("c2me", "c2me_base", "moonrise", "noisium");
            case "compactStateNeighbours" -> firstLoaded("ferritecore");
            case "uniformLightCollapse" -> firstLoaded("scalablelux", "starlight");
            case "singleplayerChunkStreamBoost" -> firstLoaded("chunksending");
            case "fastRecipeCache" -> firstLoaded("fastbench", "fastworkbench", "fastsuite", "recipeessentials", "polymorph");
            case "smoothThreadPriority" -> firstLoaded("smoothboot");
            case "hopperFastSkip", "entityPushSkip", "entityFluidSkip", "voxelShapeFastPath", "biomeManagerCache", "mobSensingCache", "pathfindingCache", "explosionFastRay", "poiFastEmpty" -> firstLoaded(
                "lithium", "radium", "canary"
            );
            case "zeroVelocityMoveSkip" -> firstLoaded("lithium", "radium", "canary", "valkyrienskies", "vs2", "physicsmod");
            case "itemFullStackSkip" -> firstLoaded("getittogetherdrops", "itemphysic");
            case "fastNoiseAndMath", "rustRegionDecompress" -> firstLoaded("c2me", "c2me_base", "noisium");
            case "xpOrbClumping" -> firstLoaded("clumps", "xp_clumps");
            case "compressionBufferReuse" -> firstLoaded("krypton", "krypton_fnp", "krypton_neoforge", "raknetify", "packetfixer", "xlpackets", "connectivity");
            case "hiddenLeafCulling" -> firstLoaded("moreculling", "cullleaves", "cull-fewer-leaves", "sodiumleafculling", "betterleaves");
            case "signTextDistanceCull" -> firstLoaded("moreculling", "enhancedblockentities");
            case "itemFrameBackfaceCull" -> firstLoaded("moreculling", "entityculling", "fastitemframes");
            case "particleDistanceCull" -> firstLoaded("particle_core", "asyncparticles");
            case "nativeMipmapGeneration" -> firstLoaded("quick_pack", "quickpack", "immediatelyfast", "vulkanmod");
            case "shaderShadowOptimization" -> firstLoaded("fastershadowmapper");
            case "skyFogLightCaching" -> firstLoaded("badoptimizations", "distanthorizons", "voxy");
            case "inaudibleSoundSkip" -> firstLoaded("fastsounds", "sound_physics_remastered");
            case "instantLanguageReload" -> firstLoaded("languagereload", "fastlang", "instantlang", "caxton", "modernui");
            case "fastIpPing" -> firstLoaded("fastipping");
            case "backgroundFpsSaver", "backgroundFpsLimit" -> firstLoaded("dynamic_fps", "dynamicfps", "fpsreducer");
            default -> null;
        };
    }

    public static Map<String, String> getSkippedMixins() {
        return Collections.unmodifiableMap(new TreeMap<>(SKIPPED));
    }

    private static Set<String> loadUserOverrides() {
        Set<String> existing = userDisabled;
        if (existing != null) {
            return existing;
        }
        Set<String> keys = new HashSet<>();
        Path path = resolveOverridePath();
        if (Files.isRegularFile(path)) {
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
                String list = props.getProperty("disabledMixins");
                if (list != null && !list.isBlank()) {
                    for (String token : list.split("[,;\\s]+")) {
                        if (!token.isBlank()) {
                            keys.add(token.trim());
                        }
                    }
                }
                for (String name : props.stringPropertyNames()) {
                    if ("disabledMixins".equals(name)) {
                        continue;
                    }
                    String val = props.getProperty(name, "").trim();
                    if (name.startsWith("disable.") && Boolean.parseBoolean(val)) {
                        keys.add(name.substring("disable.".length()).trim());
                    } else if ("false".equalsIgnoreCase(val)) {
                        keys.add(name.trim());
                    }
                }
                if (!keys.isEmpty()) {
                    LOGGER.info("[RustR] Loaded {} user mixin override(s) from {}", keys.size(), path);
                }
            } catch (Throwable t) {
                LOGGER.warn("[RustR] Failed to read {}: {}", path, t.getMessage());
            }
        }
        Set<String> snapshot = Set.copyOf(keys);
        userDisabled = snapshot;
        return snapshot;
    }

    private static Path resolveOverridePath() {
        try {
            Path dir = FMLPaths.CONFIGDIR.get();
            if (dir != null) {
                return dir.resolve(OVERRIDE_FILE);
            }
        } catch (Throwable ignored) {
        }
        return Paths.get("config", OVERRIDE_FILE);
    }
}
