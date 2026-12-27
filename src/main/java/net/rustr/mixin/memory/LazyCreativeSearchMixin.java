package net.rustr.mixin.memory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.rustr.ClientConfig;
import net.minecraft.client.multiplayer.SessionSearchTrees;
import net.minecraft.client.multiplayer.SessionSearchTrees.Key;
import net.minecraft.client.searchtree.SearchTree;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SessionSearchTrees.class)
public abstract class LazyCreativeSearchMixin {
    @Shadow
    public abstract void updateCreativeTags(List<ItemStack> items, Key key);

    @Shadow
    public abstract void updateCreativeTooltips(Provider registries, List<ItemStack> items, Key key);

    @Unique
    private final Map<Key, Runnable> rr$deferredTags = new ConcurrentHashMap<>(4);
    @Unique
    private final Map<Key, Runnable> rr$deferredTooltips = new ConcurrentHashMap<>(4);
    @Unique
    private final ThreadLocal<Boolean> rr$building = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(
        method = "updateCreativeTags(Ljava/util/List;Lnet/minecraft/client/multiplayer/SessionSearchTrees$Key;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void rr$deferTags(List<ItemStack> items, Key key, CallbackInfo ci) {
        if (Boolean.TRUE.equals(this.rr$building.get()) || key == null || items == null) {
            return;
        }
        if (!ClientConfig.lazyCreativeSearch) {
            return;
        }
        final List<ItemStack> copy = new ArrayList<>(items);
        this.rr$deferredTags.put(key, () -> {
            this.rr$building.set(Boolean.TRUE);
            try {
                this.updateCreativeTags(copy, key);
            } finally {
                this.rr$building.set(Boolean.FALSE);
            }
        });
        ci.cancel();
    }

    @Inject(
        method = "updateCreativeTooltips(Lnet/minecraft/core/HolderLookup$Provider;Ljava/util/List;Lnet/minecraft/client/multiplayer/SessionSearchTrees$Key;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void rr$deferTooltips(Provider registries, List<ItemStack> items, Key key, CallbackInfo ci) {
        if (Boolean.TRUE.equals(this.rr$building.get()) || key == null || items == null || registries == null) {
            return;
        }
        if (!ClientConfig.lazyCreativeSearch) {
            return;
        }
        final List<ItemStack> copy = new ArrayList<>(items);
        this.rr$deferredTooltips.put(key, () -> {
            this.rr$building.set(Boolean.TRUE);
            try {
                this.updateCreativeTooltips(registries, copy, key);
            } finally {
                this.rr$building.set(Boolean.FALSE);
            }
        });
        ci.cancel();
    }

    @Inject(
        method = "creativeTagSearch(Lnet/minecraft/client/multiplayer/SessionSearchTrees$Key;)Lnet/minecraft/client/searchtree/SearchTree;",
        at = @At("HEAD"),
        require = 0
    )
    private void rr$materializeTags(Key key, CallbackInfoReturnable<SearchTree<ItemStack>> cir) {
        if (key != null) {
            Runnable task = this.rr$deferredTags.remove(key);
            if (task != null) {
                task.run();
            }
        }
    }

    @Inject(
        method = "creativeNameSearch(Lnet/minecraft/client/multiplayer/SessionSearchTrees$Key;)Lnet/minecraft/client/searchtree/SearchTree;",
        at = @At("HEAD"),
        require = 0
    )
    private void rr$materializeTooltips(Key key, CallbackInfoReturnable<SearchTree<ItemStack>> cir) {
        if (key != null) {
            Runnable task = this.rr$deferredTooltips.remove(key);
            if (task != null) {
                task.run();
            }
        }
    }
}
