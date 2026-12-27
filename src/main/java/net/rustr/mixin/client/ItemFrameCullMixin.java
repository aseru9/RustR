package net.rustr.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.rustr.ClientConfig;
import net.rustr.client.IrisShadowBridge;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemFrameRenderer.class)
public abstract class ItemFrameCullMixin {
    @Inject(
        method = "render(Lnet/minecraft/world/entity/decoration/ItemFrame;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void rr$cullBackfaceItemFrame(
        ItemFrame entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci
    ) {
        if (entity == null || entity.isInvisible()) {
            return;
        }
        Direction facing = entity.getDirection();
        Level level = entity.level();
        if (facing == null || level == null) {
            return;
        }

        if (ClientConfig.shaderShadowOptimization && IrisShadowBridge.isInShadowPass()) {
            BlockPos behind = entity.getPos().relative(facing.getOpposite());
            if (level.getBlockState(behind).isSolidRender(level, behind)) {
                ci.cancel();
            }
            return;
        }

        if (!ClientConfig.itemFrameBackfaceCull || !WorldOptState.camValid) {
            return;
        }
        double dot = (WorldOptState.camX - entity.getX()) * facing.getStepX()
            + (WorldOptState.camY - entity.getY()) * facing.getStepY()
            + (WorldOptState.camZ - entity.getZ()) * facing.getStepZ();
        if (dot >= -0.25) {
            return;
        }
        BlockPos behind = entity.getPos().relative(facing.getOpposite());
        if (level.getBlockState(behind).isSolidRender(level, behind)) {
            ci.cancel();
        }
    }
}
