package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Shapes.class)
public abstract class VoxelShapeFastPathMixin {
    @Inject(
        method = "joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private static void rr$fastShapeJoin(VoxelShape first, VoxelShape second, BooleanOp op, CallbackInfoReturnable<Boolean> cir) {
        if (!CommonConfig.voxelShapeFastPath) {
            return;
        }
        if (op == BooleanOp.AND) {
            if (first == Shapes.empty() || second == Shapes.empty()) {
                cir.setReturnValue(false);
                return;
            }
            if (first == second) {
                cir.setReturnValue(!first.isEmpty());
                return;
            }
        } else if (op == BooleanOp.ONLY_FIRST) {
            if (first == Shapes.empty() || first == second) {
                cir.setReturnValue(false);
                return;
            }
            if (second == Shapes.empty()) {
                cir.setReturnValue(!first.isEmpty());
                return;
            }
        } else if (op == BooleanOp.ONLY_SECOND) {
            if (second == Shapes.empty() || first == second) {
                cir.setReturnValue(false);
                return;
            }
            if (first == Shapes.empty()) {
                cir.setReturnValue(!second.isEmpty());
                return;
            }
        }
    }
}
