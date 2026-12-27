package net.rustr.mixin.client;

import net.rustr.ClientConfig;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.effect.MobEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightTexture.class)
public abstract class LightTextureCacheMixin {
    @Shadow
    private boolean updateLightTexture;
    @Unique
    private long rr$lastStateHash = Long.MIN_VALUE;
    @Unique
    private int rr$skippedFrames = 0;

    @Inject(method = "updateLightTexture", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipUnchangedLightUpload(float partialTicks, CallbackInfo ci) {
        if (!this.updateLightTexture) {
            return;
        }
        if (!ClientConfig.skyFogLightCaching) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc != null ? mc.level : null;
        LocalPlayer player = mc != null ? mc.player : null;
        if (level == null || player == null || mc.gameRenderer == null || mc.options == null || mc.options.gamma() == null) {
            this.rr$lastStateHash = Long.MIN_VALUE;
            return;
        }
        if (level.getSkyFlashTime() > 0 || player.hasEffect(MobEffects.NIGHT_VISION) || player.hasEffect(MobEffects.DARKNESS)) {
            this.rr$lastStateHash = Long.MIN_VALUE;
            return;
        }
        long h = 17L;
        h = 31L * h + WorldOptState.getLightCacheGeneration();
        h = 31L * h + System.identityHashCode(level);
        h = 31L * h + Float.floatToRawIntBits(level.getSkyDarken(1.0F));
        h = 31L * h + Double.doubleToRawLongBits(mc.options.gamma().get());
        h = 31L * h + Float.floatToRawIntBits(player.getWaterVision());
        h = 31L * h + Float.floatToRawIntBits(mc.gameRenderer.getDarkenWorldAmount(partialTicks));
        h = 31L * h + (int)(level.getGameTime() / 4L);

        if (h == this.rr$lastStateHash && this.rr$skippedFrames < 4) {
            this.rr$skippedFrames++;
            this.updateLightTexture = false;
            ci.cancel();
            return;
        }
        this.rr$lastStateHash = h;
        this.rr$skippedFrames = 0;
    }
}
