package net.rustr.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.rustr.ClientConfig;
import net.rustr.client.IrisShadowBridge;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class NameTagWidthCacheMixin<T extends Entity> {
    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipNameTagInShadowPass(
        T entity, Component displayName, PoseStack poseStack, MultiBufferSource buffer, int packedLight, float partialTick, CallbackInfo ci
    ) {
        if (ClientConfig.shaderShadowOptimization && IrisShadowBridge.isInShadowPass()) {
            ci.cancel();
        }
    }

    @WrapOperation(
        method = "renderNameTag",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/network/chat/FormattedText;)I"),
        require = 0
    )
    private int rr$memoizeNameTagWidth(Font font, FormattedText text, Operation<Integer> original) {
        if (text == null || !ClientConfig.nameTagWidthCache) {
            return original.call(font, text);
        }
        String raw = text.getString();
        if (raw == null || raw.isEmpty() || raw.length() > 96) {
            return original.call(font, text);
        }
        Integer cached = WorldOptState.getCachedNameWidth(raw);
        if (cached != null) {
            return cached;
        }
        int computed = original.call(font, text);
        WorldOptState.cacheNameWidth(raw, computed);
        return computed;
    }
}
