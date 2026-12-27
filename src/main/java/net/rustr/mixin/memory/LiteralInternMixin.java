package net.rustr.mixin.memory;

import net.rustr.engine.StringInternPool;
import net.minecraft.network.chat.contents.PlainTextContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlainTextContents.LiteralContents.class)
public abstract class LiteralInternMixin {
    @Shadow
    @Final
    @Mutable
    private String text;

    @Inject(method = "<init>(Ljava/lang/String;)V", at = @At("RETURN"), require = 0)
    private void rr$internLiteral(String textArg, CallbackInfo ci) {
        this.text = StringInternPool.intern(this.text);
    }
}
