package net.rustr.mixin.client;

import net.rustr.ClientConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class SkyColorCacheMixin {
    @Unique
    private int rr$skyX = Integer.MIN_VALUE;
    @Unique
    private int rr$skyY = Integer.MIN_VALUE;
    @Unique
    private int rr$skyZ = Integer.MIN_VALUE;
    @Unique
    private long rr$skyTimeBucket = Long.MIN_VALUE;
    @Unique
    private int rr$skyWeatherBits = 0;
    @Unique
    private Vec3 rr$cachedSky;

    @Inject(method = "getSkyColor", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$returnCachedSkyColor(Vec3 pos, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        if (pos == null || !ClientConfig.skyFogLightCaching) {
            return;
        }
        ClientLevel self = (ClientLevel)(Object)this;
        if (self.getSkyFlashTime() > 0) {
            this.rr$cachedSky = null;
            return;
        }
        int bx = (int)Math.floor(pos.x) >> 1;
        int by = (int)Math.floor(pos.y) >> 1;
        int bz = (int)Math.floor(pos.z) >> 1;
        long timeBucket = self.getDayTime() >> 2;
        int weatherBits = (int)(self.getRainLevel(1.0F) * 100.0F) * 101 + (int)(self.getThunderLevel(1.0F) * 100.0F);
        if (this.rr$cachedSky != null
            && bx == this.rr$skyX
            && by == this.rr$skyY
            && bz == this.rr$skyZ
            && timeBucket == this.rr$skyTimeBucket
            && weatherBits == this.rr$skyWeatherBits) {
            cir.setReturnValue(this.rr$cachedSky);
        }
    }

    @Inject(method = "getSkyColor", at = @At("RETURN"), require = 0)
    private void rr$storeSkyColor(Vec3 pos, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        if (pos == null || !ClientConfig.skyFogLightCaching || cir.getReturnValue() == null) {
            return;
        }
        ClientLevel self = (ClientLevel)(Object)this;
        if (self.getSkyFlashTime() > 0) {
            return;
        }
        this.rr$skyX = (int)Math.floor(pos.x) >> 1;
        this.rr$skyY = (int)Math.floor(pos.y) >> 1;
        this.rr$skyZ = (int)Math.floor(pos.z) >> 1;
        this.rr$skyTimeBucket = self.getDayTime() >> 2;
        this.rr$skyWeatherBits = (int)(self.getRainLevel(1.0F) * 100.0F) * 101 + (int)(self.getThunderLevel(1.0F) * 100.0F);
        this.rr$cachedSky = cir.getReturnValue();
    }
}
