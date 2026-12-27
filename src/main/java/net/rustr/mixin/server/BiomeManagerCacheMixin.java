package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.rustr.engine.BiomeRingCache;
import net.rustr.engine.WorldOptState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BiomeManager.class)
public abstract class BiomeManagerCacheMixin {
    @Unique
    private static final ThreadLocal<BiomeRingCache> RR$CACHE = ThreadLocal.withInitial(BiomeRingCache::new);

    @Inject(method = "getBiome", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$checkBiomeCache(BlockPos pos, CallbackInfoReturnable<Holder<Biome>> cir) {
        if (!CommonConfig.biomeManagerCache || pos == null) {
            return;
        }
        long gen = WorldOptState.getBiomeCacheGeneration();
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        int slot = ((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) & BiomeRingCache.MASK;
        BiomeRingCache c = RR$CACHE.get();
        if (c.generation == gen && c.managerRef.get() == this && c.holders[slot] != null && c.xs[slot] == x && c.ys[slot] == y && c.zs[slot] == z) {
            cir.setReturnValue(c.holders[slot]);
        }
    }

    @Inject(method = "getBiome", at = @At("RETURN"), require = 0)
    private void rr$storeBiomeCache(BlockPos pos, CallbackInfoReturnable<Holder<Biome>> cir) {
        if (!CommonConfig.biomeManagerCache || pos == null) {
            return;
        }
        Holder<Biome> result = cir.getReturnValue();
        if (result == null) {
            return;
        }
        long gen = WorldOptState.getBiomeCacheGeneration();
        BiomeRingCache c = RR$CACHE.get();
        if (c.generation != gen || c.managerRef.get() != this) {
            c.reset(this, gen);
        }
        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();
        int slot = ((x * 73856093) ^ (y * 19349663) ^ (z * 83492791)) & BiomeRingCache.MASK;
        c.xs[slot] = x;
        c.ys[slot] = y;
        c.zs[slot] = z;
        c.holders[slot] = result;
    }
}
