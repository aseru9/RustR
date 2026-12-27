package net.rustr.mixin.memory;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityLeakFixMixin {
    @Shadow
    @Nullable
    private LivingEntity lastHurtByMob;
    @Shadow
    @Nullable
    private LivingEntity lastHurtMob;
    @Shadow
    @Nullable
    protected Player lastHurtByPlayer;

    @Inject(method = "baseTick", at = @At("TAIL"), require = 0)
    private void rr$clearDeadEntityRefs(CallbackInfo ci) {
        LivingEntity self = (LivingEntity)(Object)this;
        if ((self.tickCount & 63) != 0) {
            return;
        }
        if (this.lastHurtByMob != null && this.lastHurtByMob.isRemoved()) {
            this.lastHurtByMob = null;
        }
        if (this.lastHurtMob != null && this.lastHurtMob.isRemoved()) {
            this.lastHurtMob = null;
        }
        if (this.lastHurtByPlayer != null && this.lastHurtByPlayer.isRemoved()) {
            this.lastHurtByPlayer = null;
        }
    }
}
