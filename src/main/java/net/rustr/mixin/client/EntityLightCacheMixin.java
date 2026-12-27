package net.rustr.mixin.client;

import net.rustr.ClientConfig;
import net.rustr.client.EntityLightCacheTable;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelRenderer.class)
public abstract class EntityLightCacheMixin {
    @Unique
    private static final ThreadLocal<EntityLightCacheTable> RR$CACHE = ThreadLocal.withInitial(EntityLightCacheTable::new);

    @Inject(
        method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private static void rr$lookupCachedLight(
        BlockAndTintGetter level, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir
    ) {
        if (!ClientConfig.entityLightCache || pos == null || !(level instanceof ClientLevel clientLevel)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level != clientLevel) {
            return;
        }
        long epoch = WorldOptState.getRenderFrameCounter() ^ (WorldOptState.getLightCacheGeneration() << 40);
        long posKey = pos.asLong();
        int slot = (int)((posKey ^ (posKey >>> 32)) * 0x9E3779B97F4A7C15L) & EntityLightCacheTable.MASK;
        EntityLightCacheTable tbl = RR$CACHE.get();
        if (tbl.epoch != epoch) {
            tbl.reset(epoch);
            return;
        }
        if (tbl.valid[slot] && tbl.keys[slot] == posKey && tbl.states[slot] == state) {
            cir.setReturnValue(tbl.values[slot]);
        }
    }

    @Inject(
        method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
        at = @At("RETURN"),
        require = 0
    )
    private static void rr$storeCachedLight(
        BlockAndTintGetter level, BlockState state, BlockPos pos, CallbackInfoReturnable<Integer> cir
    ) {
        if (!ClientConfig.entityLightCache || pos == null || !(level instanceof ClientLevel clientLevel)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level != clientLevel) {
            return;
        }
        long epoch = WorldOptState.getRenderFrameCounter() ^ (WorldOptState.getLightCacheGeneration() << 40);
        EntityLightCacheTable tbl = RR$CACHE.get();
        if (tbl.epoch != epoch) {
            tbl.reset(epoch);
        }
        long posKey = pos.asLong();
        int slot = (int)((posKey ^ (posKey >>> 32)) * 0x9E3779B97F4A7C15L) & EntityLightCacheTable.MASK;
        tbl.keys[slot] = posKey;
        tbl.states[slot] = state;
        tbl.values[slot] = cir.getReturnValueI();
        tbl.valid[slot] = true;
    }
}
