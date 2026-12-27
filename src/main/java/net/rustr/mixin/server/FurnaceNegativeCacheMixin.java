package net.rustr.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.Optional;
import net.rustr.CommonConfig;
import net.rustr.engine.RecipeGenTracker;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class FurnaceNegativeCacheMixin {
    @Unique
    private Item rr$failedItem;
    @Unique
    private long rr$failedGen = -1L;

    @WrapOperation(
        method = "serverTick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/RecipeManager$CachedCheck;getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;"
        ),
        require = 0
    )
    private static Optional<RecipeHolder<?>> rr$skipKnownUnsmeltable(
        RecipeManager.CachedCheck<?, ?> check,
        RecipeInput input,
        Level level,
        Operation<Optional<RecipeHolder<?>>> original,
        @Local(argsOnly = true) AbstractFurnaceBlockEntity furnace
    ) {
        if (!CommonConfig.fastRecipeCache) {
            return original.call(check, input, level);
        }
        ItemStack stack = input != null && input.size() > 0 ? input.getItem(0) : ItemStack.EMPTY;
        if (stack.isEmpty() || !stack.getComponentsPatch().isEmpty()) {
            return original.call(check, input, level);
        }
        FurnaceNegativeCacheMixin self = (FurnaceNegativeCacheMixin)(Object)furnace;
        long gen = RecipeGenTracker.currentGeneration();
        Item item = stack.getItem();
        if (self.rr$failedGen == gen && self.rr$failedItem == item) {
            return Optional.empty();
        }
        Optional<RecipeHolder<?>> result = original.call(check, input, level);
        if (result.isEmpty()) {
            self.rr$failedItem = item;
            self.rr$failedGen = gen;
        } else if (self.rr$failedItem == item) {
            self.rr$failedItem = null;
        }
        return result;
    }
}
