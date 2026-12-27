package net.rustr;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class ClientConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue HIDDEN_LEAF_CULLING;
    public static final ModConfigSpec.BooleanValue SKY_FOG_LIGHT_CACHING;
    public static final ModConfigSpec.BooleanValue ENTITY_SHADOW_CULLING;
    public static final ModConfigSpec.BooleanValue SIGN_TEXT_DISTANCE_CULL;
    public static final ModConfigSpec.BooleanValue ITEM_FRAME_BACKFACE_CULL;
    public static final ModConfigSpec.BooleanValue PARTICLE_DISTANCE_CULL;
    public static final ModConfigSpec.BooleanValue IDLE_CLIENT_BLOCK_ENTITY_CULL;
    public static final ModConfigSpec.BooleanValue NATIVE_MIPMAP_GENERATION;
    public static final ModConfigSpec.BooleanValue SHADER_SHADOW_OPTIMIZATION;
    public static final ModConfigSpec.BooleanValue ENTITY_LIGHT_CACHE;
    public static final ModConfigSpec.BooleanValue ADAPTIVE_FPS_BUDGET;
    public static final ModConfigSpec.BooleanValue BACKGROUND_FPS_SAVER;
    public static final ModConfigSpec.IntValue BACKGROUND_FPS_LIMIT;

    public static final ModConfigSpec.BooleanValue LAZY_CREATIVE_SEARCH;
    public static final ModConfigSpec.BooleanValue LAZY_RECIPE_BOOK;
    public static final ModConfigSpec.BooleanValue DEFERRED_JEI_INIT;
    public static final ModConfigSpec.BooleanValue AMBIENT_PARTICLE_THROTTLE;
    public static final ModConfigSpec.BooleanValue NAME_TAG_WIDTH_CACHE;
    public static final ModConfigSpec.BooleanValue INAUDIBLE_SOUND_SKIP;
    public static final ModConfigSpec.BooleanValue INSTANT_LANGUAGE_RELOAD;
    public static final ModConfigSpec.BooleanValue FAST_IP_PING;

    public static volatile boolean hiddenLeafCulling = false;
    public static volatile boolean skyFogLightCaching = true;
    public static volatile boolean entityShadowCulling = true;
    public static volatile boolean signTextDistanceCull = true;
    public static volatile boolean itemFrameBackfaceCull = true;
    public static volatile boolean particleDistanceCull = true;
    public static volatile boolean idleClientBlockEntityCull = true;
    public static volatile boolean nativeMipmapGeneration = true;
    public static volatile boolean shaderShadowOptimization = true;
    public static volatile boolean entityLightCache = true;
    public static volatile boolean adaptiveFpsBudget = true;
    public static volatile boolean backgroundFpsSaver = true;
    public static volatile int backgroundFpsLimit = 15;
    public static volatile boolean lazyCreativeSearch = true;
    public static volatile boolean lazyRecipeBook = true;
    public static volatile boolean deferredJeiInit = true;
    public static volatile boolean ambientParticleThrottle = true;
    public static volatile boolean nameTagWidthCache = true;
    public static volatile boolean inaudibleSoundSkip = true;
    public static volatile boolean instantLanguageReload = true;
    public static volatile boolean fastIpPing = true;

    private ClientConfig() {
    }

    public static boolean isLoaded() {
        return SPEC.isLoaded();
    }

    public static void bake() {
        if (!SPEC.isLoaded()) {
            return;
        }
        hiddenLeafCulling = HIDDEN_LEAF_CULLING.get();
        skyFogLightCaching = SKY_FOG_LIGHT_CACHING.get();
        entityShadowCulling = ENTITY_SHADOW_CULLING.get();
        signTextDistanceCull = SIGN_TEXT_DISTANCE_CULL.get();
        itemFrameBackfaceCull = ITEM_FRAME_BACKFACE_CULL.get();
        particleDistanceCull = PARTICLE_DISTANCE_CULL.get();
        idleClientBlockEntityCull = IDLE_CLIENT_BLOCK_ENTITY_CULL.get();
        nativeMipmapGeneration = NATIVE_MIPMAP_GENERATION.get();
        shaderShadowOptimization = SHADER_SHADOW_OPTIMIZATION.get();
        entityLightCache = ENTITY_LIGHT_CACHE.get();
        adaptiveFpsBudget = ADAPTIVE_FPS_BUDGET.get();
        backgroundFpsSaver = BACKGROUND_FPS_SAVER.get();
        backgroundFpsLimit = BACKGROUND_FPS_LIMIT.get();
        lazyCreativeSearch = LAZY_CREATIVE_SEARCH.get();
        lazyRecipeBook = LAZY_RECIPE_BOOK.get();
        deferredJeiInit = DEFERRED_JEI_INIT.get();
        ambientParticleThrottle = AMBIENT_PARTICLE_THROTTLE.get();
        nameTagWidthCache = NAME_TAG_WIDTH_CACHE.get();
        inaudibleSoundSkip = INAUDIBLE_SOUND_SKIP.get();
        instantLanguageReload = INSTANT_LANGUAGE_RELOAD.get();
        fastIpPing = FAST_IP_PING.get();
    }

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.push("rendering");
        HIDDEN_LEAF_CULLING = b.define("hiddenLeafCulling", false);
        SKY_FOG_LIGHT_CACHING = b.define("skyFogLightCaching", true);
        ENTITY_SHADOW_CULLING = b.define("entityShadowCulling", true);
        SIGN_TEXT_DISTANCE_CULL = b.define("signTextDistanceCull", true);
        ITEM_FRAME_BACKFACE_CULL = b.define("itemFrameBackfaceCull", true);
        PARTICLE_DISTANCE_CULL = b.define("particleDistanceCull", true);
        IDLE_CLIENT_BLOCK_ENTITY_CULL = b.define("idleClientBlockEntityCull", true);
        NATIVE_MIPMAP_GENERATION = b.define("nativeMipmapGeneration", true);
        SHADER_SHADOW_OPTIMIZATION = b.define("shaderShadowOptimization", true);
        ENTITY_LIGHT_CACHE = b.define("entityLightCache", true);
        ADAPTIVE_FPS_BUDGET = b.define("adaptiveFpsBudget", true);
        BACKGROUND_FPS_SAVER = b.define("backgroundFpsSaver", true);
        BACKGROUND_FPS_LIMIT = b.defineInRange("backgroundFpsLimit", 15, 5, 60);
        b.pop();

        b.push("client");
        LAZY_CREATIVE_SEARCH = b.define("lazyCreativeSearch", true);
        LAZY_RECIPE_BOOK = b.define("lazyRecipeBook", true);
        DEFERRED_JEI_INIT = b.define("deferredJeiInit", true);
        AMBIENT_PARTICLE_THROTTLE = b.define("ambientParticleThrottle", true);
        NAME_TAG_WIDTH_CACHE = b.define("nameTagWidthCache", true);
        INAUDIBLE_SOUND_SKIP = b.define("inaudibleSoundSkip", true);
        INSTANT_LANGUAGE_RELOAD = b.define("instantLanguageReload", true);
        FAST_IP_PING = b.define("fastIpPing", true);
        b.pop();

        SPEC = b.build();
    }
}
