package net.rustr.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.rustr.ClientConfig;
import net.rustr.engine.AdaptiveFpsMonitor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class AmbientTickThrottleMixin {
    @Unique
    private int rr$tickCounter;

    @Inject(method = "animateTick(III)V", at = @At("HEAD"), require = 0)
    private void rr$countAnimateTick(int x, int y, int z, CallbackInfo ci) {
        this.rr$tickCounter++;
    }

    @WrapOperation(
        method = "animateTick(III)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;doAnimateTick(IIIILnet/minecraft/util/RandomSource;Lnet/minecraft/world/level/block/Block;Lnet/minecraft/core/BlockPos$MutableBlockPos;)V",
            ordinal = 1
        ),
        require = 0
    )
    private void rr$throttleFarAmbient(
        ClientLevel instance,
        int x,
        int y,
        int z,
        int range,
        RandomSource random,
        Block block,
        BlockPos.MutableBlockPos pos,
        Operation<Void> original
    ) {
        if (!ClientConfig.ambientParticleThrottle) {
            original.call(instance, x, y, z, range, random, block, pos);
            return;
        }
        int mask = AdaptiveFpsMonitor.isLowFps() ? 3 : 1;
        if ((this.rr$tickCounter & mask) == 0) {
            original.call(instance, x, y, z, range, random, block, pos);
        }
    }
}
