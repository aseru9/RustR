package net.rustr.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.rustr.CommonConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
public abstract class ExplosionFastRayMixin {
    @Unique
    private Long2ObjectOpenHashMap<BlockState> rr$rayStateCache;

    @Inject(method = "explode", at = @At("HEAD"), require = 0)
    private void rr$initRayCache(CallbackInfo ci) {
        if (CommonConfig.explosionFastRay) {
            this.rr$rayStateCache = new Long2ObjectOpenHashMap<>(256);
        }
    }

    @WrapOperation(
        method = "explode",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),
        require = 0
    )
    private BlockState rr$cacheRayBlockState(Level level, BlockPos pos, Operation<BlockState> original) {
        Long2ObjectOpenHashMap<BlockState> cache = this.rr$rayStateCache;
        if (cache == null || pos == null) {
            return original.call(level, pos);
        }
        long key = pos.asLong();
        BlockState cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        BlockState loaded = original.call(level, pos);
        if (loaded != null) {
            cache.put(key, loaded);
        }
        return loaded;
    }

    @Inject(method = "explode", at = @At("RETURN"), require = 0)
    private void rr$clearRayCache(CallbackInfo ci) {
        this.rr$rayStateCache = null;
    }
}
