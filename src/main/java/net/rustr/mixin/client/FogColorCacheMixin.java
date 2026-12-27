package net.rustr.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.rustr.ClientConfig;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FogRenderer.class)
public abstract class FogColorCacheMixin {
    @Unique
    private static int rr$fogLevelId = 0;
    @Unique
    private static long rr$fogGen = Long.MIN_VALUE;
    @Unique
    private static int rr$fogX = Integer.MIN_VALUE;
    @Unique
    private static int rr$fogY = Integer.MIN_VALUE;
    @Unique
    private static int rr$fogZ = Integer.MIN_VALUE;
    @Unique
    private static long rr$fogTimeBucket = Long.MIN_VALUE;
    @Unique
    private static Vec3 rr$cachedFogSample;

    @WrapOperation(
        method = "setupColor",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/util/CubicSampler;gaussianSampleVec3(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)Lnet/minecraft/world/phys/Vec3;"
        ),
        require = 0
    )
    private static Vec3 rr$cacheGaussianBiomeFog(
        Vec3 pos,
        CubicSampler.Vec3Fetcher fetcher,
        Operation<Vec3> original,
        @Local(argsOnly = true) ClientLevel level
    ) {
        if (pos == null || level == null || !ClientConfig.skyFogLightCaching) {
            return original.call(pos, fetcher);
        }
        int levelId = System.identityHashCode(level);
        long gen = WorldOptState.getLightCacheGeneration();
        int bx = (int)Math.floor(pos.x);
        int by = (int)Math.floor(pos.y);
        int bz = (int)Math.floor(pos.z);
        long timeBucket = level.getDayTime() >> 3;
        if (rr$cachedFogSample != null
            && gen == rr$fogGen
            && levelId == rr$fogLevelId
            && bx == rr$fogX
            && by == rr$fogY
            && bz == rr$fogZ
            && timeBucket == rr$fogTimeBucket) {
            return rr$cachedFogSample;
        }
        Vec3 sampled = original.call(pos, fetcher);
        rr$fogGen = gen;
        rr$fogLevelId = levelId;
        rr$fogX = bx;
        rr$fogY = by;
        rr$fogZ = bz;
        rr$fogTimeBucket = timeBucket;
        rr$cachedFogSample = sampled;
        return sampled;
    }
}
