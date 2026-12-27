package net.rustr.mixin.memory;

import net.rustr.engine.StringInternPool;
import net.minecraft.nbt.StringTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(StringTag.class)
public abstract class StringTagInternMixin {
    @ModifyVariable(method = "valueOf", at = @At("HEAD"), argsOnly = true, require = 0)
    private static String rr$internShortNbtString(String value) {
        return StringInternPool.intern(value);
    }
}
