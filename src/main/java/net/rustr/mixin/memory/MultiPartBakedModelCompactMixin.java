package net.rustr.mixin.memory;

import java.util.List;
import java.util.function.Predicate;
import net.rustr.engine.ModelMemoryPool;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MultiPartBakedModel.class, priority = 1500)
public abstract class MultiPartBakedModelCompactMixin {
    @Shadow
    @Final
    @Mutable
    private List<Pair<Predicate<BlockState>, BakedModel>> selectors;
    @Shadow
    @Final
    @Mutable
    protected ItemTransforms transforms;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void rr$compactMultiPart(List<Pair<Predicate<BlockState>, BakedModel>> selectorsArg, CallbackInfo ci) {
        if (!ModelMemoryPool.isFerriteCorePresent()) {
            this.selectors = ModelMemoryPool.compactList(this.selectors);
            this.transforms = ModelMemoryPool.internTransforms(this.transforms);
        }
    }
}
