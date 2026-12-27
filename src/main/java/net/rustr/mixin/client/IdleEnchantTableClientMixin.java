package net.rustr.mixin.client;

import net.rustr.ClientConfig;
import net.rustr.engine.WorldOptState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EnchantingTableBlockEntity.class)
public abstract class IdleEnchantTableClientMixin {
    @Unique
    private static final double RR$MAX_DIST_SQ = 48.0 * 48.0;

    @Inject(method = "bookAnimationTick", at = @At("HEAD"), cancellable = true, require = 0)
    private static void rr$skipFarBookAnimation(Level level, BlockPos pos, BlockState state, EnchantingTableBlockEntity entity, CallbackInfo ci) {
        if (pos == null || level == null || !level.isClientSide() || !ClientConfig.idleClientBlockEntityCull || !WorldOptState.camValid) {
            return;
        }
        double dx = (pos.getX() + 0.5) - WorldOptState.camX;
        double dy = (pos.getY() + 0.5) - WorldOptState.camY;
        double dz = (pos.getZ() + 0.5) - WorldOptState.camZ;
        if (dx * dx + dy * dy + dz * dz > RR$MAX_DIST_SQ) {
            ci.cancel();
        }
    }
}
