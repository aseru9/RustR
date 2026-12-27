package net.rustr.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.rustr.ClientConfig;
import net.rustr.client.IrisShadowBridge;
import net.rustr.engine.AdaptiveFpsMonitor;
import net.minecraft.client.Camera;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.function.Predicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public abstract class ParticleDistanceCullMixin {
    @Unique
    private static final double RR$NORMAL_MAX_DIST_SQ = 96.0 * 96.0;
    @Unique
    private static final double RR$LOW_FPS_MAX_DIST_SQ = 64.0 * 64.0;

    @Inject(
        method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void rr$skipParticlesInShadowPass(
        LightTexture lightTexture, Camera camera, float partialTicks, Frustum frustum, Predicate<?> filter, CallbackInfo ci
    ) {
        if (ClientConfig.shaderShadowOptimization && IrisShadowBridge.isInShadowPass()) {
            ci.cancel();
        }
    }

    @WrapOperation(
        method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"
        ),
        require = 0
    )
    private void rr$cullFarParticles(Particle particle, VertexConsumer buffer, Camera camera, float partialTicks, Operation<Void> original) {
        if (particle != null && camera != null && ClientConfig.particleDistanceCull) {
            AABB bb = particle.getBoundingBox();
            Vec3 cam = camera.getPosition();
            double dx = ((bb.minX + bb.maxX) * 0.5) - cam.x;
            double dy = ((bb.minY + bb.maxY) * 0.5) - cam.y;
            double dz = ((bb.minZ + bb.maxZ) * 0.5) - cam.z;
            double maxSq = AdaptiveFpsMonitor.isLowFps() ? RR$LOW_FPS_MAX_DIST_SQ : RR$NORMAL_MAX_DIST_SQ;
            if (dx * dx + dy * dy + dz * dz > maxSq) {
                return;
            }
        }
        original.call(particle, buffer, camera, partialTicks);
    }
}
