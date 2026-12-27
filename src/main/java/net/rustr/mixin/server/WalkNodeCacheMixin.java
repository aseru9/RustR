package net.rustr.mixin.server;

import java.util.IdentityHashMap;
import net.rustr.CommonConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeCacheMixin {
    @Unique
    private static final ThreadLocal<IdentityHashMap<BlockState, PathType>> RR$SIMPLE_TYPES =
        ThreadLocal.withInitial(() -> new IdentityHashMap<>(128));

    @Inject(method = "getPathTypeFromState", at = @At("HEAD"), cancellable = true, require = 0)
    private static void rr$fastStaticPathType(BlockGetter level, BlockPos pos, CallbackInfoReturnable<PathType> cir) {
        if (!CommonConfig.pathfindingCache || level == null || pos == null) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state == null) {
            return;
        }
        if (state.isAir()) {
            cir.setReturnValue(PathType.OPEN);
            return;
        }
        PathType cached = RR$SIMPLE_TYPES.get().get(state);
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(method = "getPathTypeFromState", at = @At("RETURN"), require = 0)
    private static void rr$recordSimplePathType(BlockGetter level, BlockPos pos, CallbackInfoReturnable<PathType> cir) {
        if (!CommonConfig.pathfindingCache || level == null || pos == null) {
            return;
        }
        PathType result = cir.getReturnValue();
        if (result == PathType.BLOCKED || result == PathType.OPEN || result == PathType.WALKABLE) {
            BlockState state = level.getBlockState(pos);
            if (state != null
                && !state.isAir()
                && !state.hasBlockEntity()
                && state.getFluidState().isEmpty()
                && state.isSolidRender(level, pos)
                && state.getBlock().getClass().getName().startsWith("net.minecraft.world.level.block.")) {
                IdentityHashMap<BlockState, PathType> map = RR$SIMPLE_TYPES.get();
                if (map.size() < 512) {
                    map.put(state, result);
                }
            }
        }
    }
}
