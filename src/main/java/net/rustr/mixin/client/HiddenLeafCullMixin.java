package net.rustr.mixin.client;

import net.rustr.ClientConfig;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockBehaviour.class)
public abstract class HiddenLeafCullMixin {
    @Inject(method = "skipRendering", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$cullAdjacentLeafFace(BlockState state, BlockState adjacentState, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (!((Object)this instanceof LeavesBlock)) {
            return;
        }
        if (!ClientConfig.hiddenLeafCulling) {
            return;
        }
        if (adjacentState != null && adjacentState.getBlock() == state.getBlock()) {
            cir.setReturnValue(true);
        }
    }
}
