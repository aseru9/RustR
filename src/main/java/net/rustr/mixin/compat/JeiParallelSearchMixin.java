package net.rustr.mixin.compat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.rustr.engine.JeiParallelSearchBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.gui.search.ElementSearch", remap = false)
public abstract class JeiParallelSearchMixin {
    @Unique
    private List<CompletableFuture<Object[]>> rr$pendingSearchBuilds;
    @Unique
    private Object rr$deferredTooltipPrefix;
    @Unique
    private Collection<?> rr$deferredTooltipIngredients;

    @Inject(method = "rebuildSearchIndex", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void rr$parallelBuildSearchIndex(@Coerce Object index, Collection<?> ingredients, CallbackInfo ci) {
        if (JeiParallelSearchBridge.isLazyTooltipIndex(index, ingredients)) {
            Object prefixInfo = JeiParallelSearchBridge.resolvePrefixInfo(this, index);
            if (prefixInfo != null && JeiParallelSearchBridge.isTooltipDeferAllowed(prefixInfo)) {
                this.rr$deferredTooltipPrefix = prefixInfo;
                this.rr$deferredTooltipIngredients = ingredients;
                ci.cancel();
                return;
            }
        }
        if (!JeiParallelSearchBridge.isParallelSafeIndex(index)) {
            return;
        }
        CompletableFuture<Object[]> future = JeiParallelSearchBridge.submitBuild(this, index, ingredients);
        if (future != null) {
            if (this.rr$pendingSearchBuilds == null) {
                this.rr$pendingSearchBuilds = new ArrayList<>(5);
            }
            this.rr$pendingSearchBuilds.add(future);
            ci.cancel();
        }
    }

    @Inject(method = "updateCombinedSearchables", at = @At("HEAD"), require = 0, remap = false)
    private void rr$joinParallelSearchBuilds(CallbackInfo ci) {
        List<CompletableFuture<Object[]>> pending = this.rr$pendingSearchBuilds;
        if (pending != null) {
            this.rr$pendingSearchBuilds = null;
            JeiParallelSearchBridge.finishBuilds(this, pending);
        }
    }

    @Inject(method = "getSearchResults", at = @At("HEAD"), require = 0, remap = false)
    private void rr$materializeTooltipsOnDemand(@Coerce Object tokenInfo, CallbackInfoReturnable<Set<?>> cir) {
        Object prefix = this.rr$deferredTooltipPrefix;
        Collection<?> ingredients = this.rr$deferredTooltipIngredients;
        if (prefix != null && ingredients != null && JeiParallelSearchBridge.isTooltipToken(tokenInfo, prefix)) {
            this.rr$deferredTooltipPrefix = null;
            this.rr$deferredTooltipIngredients = null;
            JeiParallelSearchBridge.materializeDeferred(this, prefix, ingredients);
        }
    }
}
