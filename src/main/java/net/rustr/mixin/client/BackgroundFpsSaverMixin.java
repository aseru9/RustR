package net.rustr.mixin.client;

import net.rustr.ClientConfig;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class BackgroundFpsSaverMixin {
    @Shadow
    public abstract boolean isWindowActive();

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true, require = 0)
    private void rr$limitUnfocusedFps(CallbackInfoReturnable<Integer> cir) {
        if (this.isWindowActive()) {
            return;
        }
        if (!ClientConfig.backgroundFpsSaver) {
            return;
        }
        int cap = Math.max(5, Math.min(60, ClientConfig.backgroundFpsLimit));
        Integer current = cir.getReturnValue();
        if (current == null || current <= 0 || current > cap) {
            cir.setReturnValue(cap);
        }
    }
}
