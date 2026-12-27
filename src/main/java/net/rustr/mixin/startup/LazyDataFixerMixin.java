package net.rustr.mixin.startup;

import com.mojang.datafixers.DSL.TypeReference;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.rustr.CommonConfig;
import net.minecraft.util.datafix.DataFixers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DataFixers.class)
public abstract class LazyDataFixerMixin {
    @Inject(method = "optimize", at = @At("HEAD"), cancellable = true, require = 0)
    private static void rr$deferDfuOptimize(Set<TypeReference> types, CallbackInfoReturnable<CompletableFuture<?>> cir) {
        if (!CommonConfig.lazyDataFixer) {
            return;
        }
        cir.setReturnValue(CompletableFuture.completedFuture(null));
    }
}
