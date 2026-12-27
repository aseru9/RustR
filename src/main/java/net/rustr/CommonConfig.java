package net.rustr;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class CommonConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue PARALLEL_BOOT_PRELOAD;
    public static final ModConfigSpec.BooleanValue LAZY_DATA_FIXER;
    public static final ModConfigSpec.BooleanValue ZIP_PACK_INDEX_CACHE;

    public static final ModConfigSpec.BooleanValue COLD_CHUNK_COMPACTION;
    public static final ModConfigSpec.BooleanValue ADAPTIVE_MEMORY_TRIM;
    public static final ModConfigSpec.BooleanValue NATIVE_OS_TRIM;
    public static final ModConfigSpec.IntValue STRUCTURE_TEMPLATE_CACHE_LIMIT;
    public static final ModConfigSpec.BooleanValue STRING_INTERN_POOL;
    public static final ModConfigSpec.BooleanValue UNIFORM_LIGHT_COLLAPSE;
    public static final ModConfigSpec.BooleanValue COMPACT_STATE_NEIGHBOURS;

    public static final ModConfigSpec.BooleanValue CLAMP_SPAWN_CHUNK_RADIUS;
    public static final ModConfigSpec.BooleanValue FAST_RECIPE_CACHE;
    public static final ModConfigSpec.BooleanValue HOPPER_FAST_SKIP;
    public static final ModConfigSpec.BooleanValue ENTITY_PUSH_SKIP;
    public static final ModConfigSpec.BooleanValue ENTITY_FLUID_SKIP;
    public static final ModConfigSpec.BooleanValue VOXEL_SHAPE_FAST_PATH;
    public static final ModConfigSpec.BooleanValue ZERO_VELOCITY_MOVE_SKIP;
    public static final ModConfigSpec.BooleanValue ITEM_FULL_STACK_SKIP;
    public static final ModConfigSpec.BooleanValue BIOME_MANAGER_CACHE;
    public static final ModConfigSpec.BooleanValue FAST_NOISE_AND_MATH;
    public static final ModConfigSpec.BooleanValue MOB_SENSING_CACHE;
    public static final ModConfigSpec.BooleanValue XP_ORB_CLUMPING;
    public static final ModConfigSpec.BooleanValue PATHFINDING_CACHE;
    public static final ModConfigSpec.BooleanValue EXPLOSION_FAST_RAY;
    public static final ModConfigSpec.BooleanValue POI_FAST_EMPTY;
    public static final ModConfigSpec.BooleanValue SMOOTH_THREAD_PRIORITY;
    public static final ModConfigSpec.BooleanValue COMPRESSION_BUFFER_REUSE;
    public static final ModConfigSpec.BooleanValue RUST_REGION_DECOMPRESS;
    public static final ModConfigSpec.BooleanValue SINGLEPLAYER_CHUNK_STREAM_BOOST;

    public static volatile boolean parallelBootPreload = true;
    public static volatile boolean lazyDataFixer = true;
    public static volatile boolean zipPackIndexCache = true;
    public static volatile boolean coldChunkCompaction = true;
    public static volatile boolean adaptiveMemoryTrim = true;
    public static volatile boolean nativeOsTrim = true;
    public static volatile int structureTemplateCacheLimit = 96;
    public static volatile boolean stringInternPool = true;
    public static volatile boolean uniformLightCollapse = true;
    public static volatile boolean compactStateNeighbours = true;
    public static volatile boolean clampSpawnChunkRadius = false;
    public static volatile boolean fastRecipeCache = true;
    public static volatile boolean hopperFastSkip = true;
    public static volatile boolean entityPushSkip = true;
    public static volatile boolean entityFluidSkip = true;
    public static volatile boolean voxelShapeFastPath = true;
    public static volatile boolean zeroVelocityMoveSkip = true;
    public static volatile boolean itemFullStackSkip = true;
    public static volatile boolean biomeManagerCache = true;
    public static volatile boolean fastNoiseAndMath = true;
    public static volatile boolean mobSensingCache = true;
    public static volatile boolean xpOrbClumping = true;
    public static volatile boolean pathfindingCache = true;
    public static volatile boolean explosionFastRay = true;
    public static volatile boolean poiFastEmpty = true;
    public static volatile boolean smoothThreadPriority = true;
    public static volatile boolean compressionBufferReuse = true;
    public static volatile boolean rustRegionDecompress = true;
    public static volatile boolean singleplayerChunkStreamBoost = true;

    private CommonConfig() {
    }

    public static boolean isLoaded() {
        return SPEC.isLoaded();
    }

    public static void bake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        parallelBootPreload = PARALLEL_BOOT_PRELOAD.get();
        lazyDataFixer = LAZY_DATA_FIXER.get();
        zipPackIndexCache = ZIP_PACK_INDEX_CACHE.get();
        coldChunkCompaction = COLD_CHUNK_COMPACTION.get();
        adaptiveMemoryTrim = ADAPTIVE_MEMORY_TRIM.get();
        nativeOsTrim = NATIVE_OS_TRIM.get();
        structureTemplateCacheLimit = STRUCTURE_TEMPLATE_CACHE_LIMIT.get();
        stringInternPool = STRING_INTERN_POOL.get();
        uniformLightCollapse = UNIFORM_LIGHT_COLLAPSE.get();
        compactStateNeighbours = COMPACT_STATE_NEIGHBOURS.get();
        clampSpawnChunkRadius = CLAMP_SPAWN_CHUNK_RADIUS.get();
        fastRecipeCache = FAST_RECIPE_CACHE.get();
        hopperFastSkip = HOPPER_FAST_SKIP.get();
        entityPushSkip = ENTITY_PUSH_SKIP.get();
        entityFluidSkip = ENTITY_FLUID_SKIP.get();
        voxelShapeFastPath = VOXEL_SHAPE_FAST_PATH.get();
        zeroVelocityMoveSkip = ZERO_VELOCITY_MOVE_SKIP.get();
        itemFullStackSkip = ITEM_FULL_STACK_SKIP.get();
        biomeManagerCache = BIOME_MANAGER_CACHE.get();
        fastNoiseAndMath = FAST_NOISE_AND_MATH.get();
        mobSensingCache = MOB_SENSING_CACHE.get();
        xpOrbClumping = XP_ORB_CLUMPING.get();
        pathfindingCache = PATHFINDING_CACHE.get();
        explosionFastRay = EXPLOSION_FAST_RAY.get();
        poiFastEmpty = POI_FAST_EMPTY.get();
        smoothThreadPriority = SMOOTH_THREAD_PRIORITY.get();
        compressionBufferReuse = COMPRESSION_BUFFER_REUSE.get();
        rustRegionDecompress = RUST_REGION_DECOMPRESS.get();
        singleplayerChunkStreamBoost = SINGLEPLAYER_CHUNK_STREAM_BOOST.get();
    }

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push("startup");
        PARALLEL_BOOT_PRELOAD = b.define("parallelBootPreload", true);
        LAZY_DATA_FIXER = b.define("lazyDataFixer", true);
        ZIP_PACK_INDEX_CACHE = b.define("zipPackIndexCache", true);
        b.pop();

        b.push("memory");
        COLD_CHUNK_COMPACTION = b.define("coldChunkCompaction", true);
        ADAPTIVE_MEMORY_TRIM = b.define("adaptiveMemoryTrim", true);
        NATIVE_OS_TRIM = b.define("nativeOsTrim", true);
        STRUCTURE_TEMPLATE_CACHE_LIMIT = b.defineInRange("structureTemplateCacheLimit", 96, 32, 4096);
        STRING_INTERN_POOL = b.define("stringInternPool", true);
        UNIFORM_LIGHT_COLLAPSE = b.define("uniformLightCollapse", true);
        COMPACT_STATE_NEIGHBOURS = b.define("compactStateNeighbours", true);
        b.pop();

        b.push("server");
        CLAMP_SPAWN_CHUNK_RADIUS = b.define("clampSpawnChunkRadius", false);
        FAST_RECIPE_CACHE = b.define("fastRecipeCache", true);
        HOPPER_FAST_SKIP = b.define("hopperFastSkip", true);
        ENTITY_PUSH_SKIP = b.define("entityPushSkip", true);
        ENTITY_FLUID_SKIP = b.define("entityFluidSkip", true);
        VOXEL_SHAPE_FAST_PATH = b.define("voxelShapeFastPath", true);
        ZERO_VELOCITY_MOVE_SKIP = b.define("zeroVelocityMoveSkip", true);
        ITEM_FULL_STACK_SKIP = b.define("itemFullStackSkip", true);
        BIOME_MANAGER_CACHE = b.define("biomeManagerCache", true);
        FAST_NOISE_AND_MATH = b.define("fastNoiseAndMath", true);
        MOB_SENSING_CACHE = b.define("mobSensingCache", true);
        XP_ORB_CLUMPING = b.define("xpOrbClumping", true);
        PATHFINDING_CACHE = b.define("pathfindingCache", true);
        EXPLOSION_FAST_RAY = b.define("explosionFastRay", true);
        POI_FAST_EMPTY = b.define("poiFastEmpty", true);
        SMOOTH_THREAD_PRIORITY = b.define("smoothThreadPriority", true);
        COMPRESSION_BUFFER_REUSE = b.define("compressionBufferReuse", true);
        RUST_REGION_DECOMPRESS = b.define("rustRegionDecompress", true);
        SINGLEPLAYER_CHUNK_STREAM_BOOST = b.define("singleplayerChunkStreamBoost", true);
        b.pop();

        SPEC = b.build();
    }
}
