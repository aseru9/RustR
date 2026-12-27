package net.rustr.mixin.client;

import net.rustr.ClientConfig;
import net.rustr.client.IrisShadowBridge;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class ShaderShadowEntityCullMixin {
    @Unique
    private static final double RR$TINY_SHADOW_MAX_DIST_SQ = 24.0 * 24.0;

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private <E extends Entity> void rr$cullTinyFarShadowEntities(
        E entity, Frustum frustum, double camX, double camY, double camZ, CallbackInfoReturnable<Boolean> cir
    ) {
        if (!ClientConfig.shaderShadowOptimization || !IrisShadowBridge.isInShadowPass()) {
            return;
        }
        if (entity instanceof ItemEntity || entity instanceof ExperienceOrb) {
            double cx = WorldOptState.camValid ? WorldOptState.camX : camX;
            double cy = WorldOptState.camValid ? WorldOptState.camY : camY;
            double cz = WorldOptState.camValid ? WorldOptState.camZ : camZ;
            double dx = entity.getX() - cx;
            double dy = entity.getY() - cy;
            double dz = entity.getZ() - cz;
            if (dx * dx + dy * dy + dz * dz > RR$TINY_SHADOW_MAX_DIST_SQ) {
                cir.setReturnValue(false);
            }
        }
    }
}
