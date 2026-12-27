package net.rustr.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.rustr.ClientConfig;
import net.rustr.client.IrisShadowBridge;
import net.rustr.engine.AdaptiveFpsMonitor;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityShadowCullMixin {
    @Unique
    private static final float RR$NORMAL_MIN_WEIGHT = 0.06F;
    @Unique
    private static final float RR$LOW_FPS_MIN_WEIGHT = 0.15F;

    @Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true, require = 0)
    private static void rr$cullFaintShadow(
        PoseStack poseStack, MultiBufferSource buffer, Entity entity, float weight, float partialTicks, LevelReader level, float size, CallbackInfo ci
    ) {
        if (ClientConfig.shaderShadowOptimization && IrisShadowBridge.isInShadowPass()) {
            ci.cancel();
            return;
        }
        if (!ClientConfig.entityShadowCulling) {
            return;
        }
        float threshold = AdaptiveFpsMonitor.isLowFps() ? RR$LOW_FPS_MIN_WEIGHT : RR$NORMAL_MIN_WEIGHT;
        if (weight < threshold || size <= 0.01F) {
            ci.cancel();
        }
    }
}
