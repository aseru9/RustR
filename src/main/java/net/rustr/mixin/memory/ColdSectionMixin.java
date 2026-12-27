package net.rustr.mixin.memory;

import java.util.function.Predicate;
import net.rustr.duck.PalettedContainerCompactAccess;
import net.rustr.duck.SectionFluidAccess;
import net.rustr.engine.ColdSectionPool;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunkSection.class)
public abstract class ColdSectionMixin implements ColdSectionPool.CompactableSection, SectionFluidAccess {
    @Unique
    private static final Predicate<BlockState> RR$HAS_FLUID = state -> state != null && !state.getFluidState().isEmpty();

    @Shadow
    @Final
    private PalettedContainer<BlockState> states;
    @Unique
    private long rr$lastAccessTick = 0L;
    @Unique
    private volatile byte rr$fluidPresence = -1;

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("HEAD"), require = 0)
    private void rr$touchOnWrite(int x, int y, int z, BlockState state, boolean useLocks, CallbackInfoReturnable<BlockState> cir) {
        this.rr$lastAccessTick = ColdSectionPool.currentTick();
        if (state != null && !state.getFluidState().isEmpty()) {
            this.rr$fluidPresence = 1;
        } else if (this.rr$fluidPresence == 1) {
            this.rr$fluidPresence = -1;
        }
    }

    @Inject(method = "recalcBlockCounts", at = @At("RETURN"), require = 0)
    private void rr$resetFluidFlagOnRecalc(CallbackInfo ci) {
        this.rr$fluidPresence = -1;
    }

    @Inject(method = "read(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("RETURN"), require = 0)
    private void rr$resetFluidFlagOnRead(FriendlyByteBuf buf, CallbackInfo ci) {
        this.rr$fluidPresence = -1;
    }

    @Override
    @Unique
    public boolean rr$hasAnyFluid() {
        byte flag = this.rr$fluidPresence;
        if (flag == -1) {
            flag = this.states.maybeHas(RR$HAS_FLUID) ? (byte)1 : (byte)0;
            this.rr$fluidPresence = flag;
        }
        return flag != 0;
    }

    @Override
    @Unique
    public boolean rr$isCompacted() {
        return this.states instanceof PalettedContainerCompactAccess access && access.rr$isStorageCompacted();
    }

    @Override
    @Unique
    public long rr$getLastAccessTick() {
        return this.rr$lastAccessTick;
    }

    @Override
    @Unique
    public void rr$touchAccessTick(long tick) {
        this.rr$lastAccessTick = tick;
    }

    @Override
    @Unique
    public boolean rr$compact(long key) {
        return this.states instanceof PalettedContainerCompactAccess access && access.rr$compactStorage(key);
    }

    @Override
    @Unique
    public boolean rr$release() {
        return this.states instanceof PalettedContainerCompactAccess access && access.rr$releaseCompactedStorage();
    }
}
