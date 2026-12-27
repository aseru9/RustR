package net.rustr.mixin.memory;

import net.rustr.engine.StringInternPool;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(CompoundTag.class)
public abstract class CompoundTagKeyInternMixin {
    @ModifyVariable(method = "put", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private String rr$internNbtKey(String key) {
        return StringInternPool.intern(key);
    }
}
