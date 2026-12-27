package net.rustr.mixin.memory;

import net.rustr.engine.StringInternPool;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ResourceLocation.class)
public abstract class ResourceLocationInternMixin {
    @Shadow
    @Final
    @Mutable
    private String namespace;
    @Shadow
    @Final
    @Mutable
    private String path;

    @Inject(method = "<init>(Ljava/lang/String;Ljava/lang/String;)V", at = @At("RETURN"), require = 0)
    private void rr$internComponents(String ns, String p, CallbackInfo ci) {
        this.namespace = StringInternPool.intern(this.namespace);
        this.path = StringInternPool.intern(this.path);
    }
}
