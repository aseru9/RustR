package net.rustr.mixin.memory;

import net.rustr.engine.StringInternPool;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TranslatableContents.class)
public abstract class TranslatableInternMixin {
    @Shadow
    @Final
    @Mutable
    private String key;
    @Shadow
    @Final
    @Mutable
    private String fallback;

    @Inject(method = "<init>(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V", at = @At("RETURN"), require = 0)
    private void rr$internTranslatable(String keyArg, String fallbackArg, Object[] args, CallbackInfo ci) {
        this.key = StringInternPool.intern(this.key);
        if (this.fallback != null) {
            this.fallback = StringInternPool.intern(this.fallback);
        }
    }
}
