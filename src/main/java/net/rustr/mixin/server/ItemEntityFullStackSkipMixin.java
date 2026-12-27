package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class ItemEntityFullStackSkipMixin {
    @Inject(method = "mergeWithNeighbours", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipFullStackMergeScan(CallbackInfo ci) {
        if (!CommonConfig.itemFullStackSkip) {
            return;
        }
        ItemEntity self = (ItemEntity)(Object)this;
        ItemStack stack = self.getItem();
        if (stack.isEmpty() || stack.getCount() >= stack.getMaxStackSize()) {
            ci.cancel();
        }
    }
}
