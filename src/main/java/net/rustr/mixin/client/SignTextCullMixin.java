package net.rustr.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.rustr.ClientConfig;
import net.rustr.client.IrisShadowBridge;
import net.rustr.engine.AdaptiveFpsMonitor;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.SignRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.SignText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SignRenderer.class)
public abstract class SignTextCullMixin {
    @Unique
    private static final double RR$NORMAL_MAX_DIST_SQ = 48.0 * 48.0;
    @Unique
    private static final double RR$LOW_FPS_MAX_DIST_SQ = 36.0 * 36.0;

    @Inject(method = "renderSignText", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipDistantSignText(
        BlockPos pos,
        SignText text,
        PoseStack poseStack,
        MultiBufferSource buffer,
        int packedLight,
        int lineHeight,
        int maxWidth,
        boolean isFrontText,
        CallbackInfo ci
    ) {
        if (ClientConfig.shaderShadowOptimization && IrisShadowBridge.isInShadowPass()) {
            ci.cancel();
            return;
        }
        if (pos == null || !ClientConfig.signTextDistanceCull || !WorldOptState.camValid) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && mc.player.isScoping()) {
            return;
        }
        double dx = (pos.getX() + 0.5) - WorldOptState.camX;
        double dy = (pos.getY() + 0.5) - WorldOptState.camY;
        double dz = (pos.getZ() + 0.5) - WorldOptState.camZ;
        double maxSq = AdaptiveFpsMonitor.isLowFps() ? RR$LOW_FPS_MAX_DIST_SQ : RR$NORMAL_MAX_DIST_SQ;
        if (dx * dx + dy * dy + dz * dz > maxSq) {
            ci.cancel();
        }
    }
}
