package net.rustr.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.rustr.CommonConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
public abstract class HopperFastSkipMixin {
    @Inject(method = "suckInItems", at = @At("HEAD"), cancellable = true, require = 0)
    private static void rr$skipFullHopperPull(Level level, Hopper hopper, CallbackInfoReturnable<Boolean> cir) {
        if (!CommonConfig.hopperFastSkip) {
            return;
        }
        if (hopper != null && rr$isContainerFull(hopper)) {
            cir.setReturnValue(false);
        }
    }

    @WrapOperation(
        method = "suckInItems",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;getItemsAtAndAbove(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/entity/Hopper;)Ljava/util/List;"
        ),
        require = 0
    )
    private static List<ItemEntity> rr$skipItemScanUnderSolidBlock(Level level, Hopper hopper, Operation<List<ItemEntity>> original) {
        if (!CommonConfig.hopperFastSkip) {
            return original.call(level, hopper);
        }
        if (level != null && hopper != null && hopper.isGridAligned()) {
            BlockPos above = BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1.0, hopper.getLevelZ());
            if (level.isLoaded(above)) {
                BlockState state = level.getBlockState(above);
                if (state != null
                    && state.isCollisionShapeFullBlock(level, above)
                    && !state.is(BlockTags.DOES_NOT_BLOCK_HOPPERS)) {
                    return List.of();
                }
            }
        }
        return original.call(level, hopper);
    }

    @Unique
    private static boolean rr$isContainerFull(Hopper hopper) {
        if (hopper.getMaxStackSize() > 64) {
            return false;
        }
        int size = hopper.getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = hopper.getItem(i);
            if (stack == null || stack.isEmpty() || stack.getCount() < Math.min(stack.getMaxStackSize(), hopper.getMaxStackSize(stack))) {
                return false;
            }
        }
        return true;
    }
}
