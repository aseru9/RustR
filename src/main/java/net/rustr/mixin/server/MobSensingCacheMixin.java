package net.rustr.mixin.server;

import it.unimi.dsi.fastutil.ints.IntSet;
import net.rustr.CommonConfig;
import net.rustr.engine.WorldOptState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.sensing.Sensing;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Sensing.class)
public abstract class MobSensingCacheMixin {
    @Shadow
    @Final
    private Mob mob;
    @Shadow
    @Final
    private IntSet seen;
    @Shadow
    @Final
    private IntSet unseen;

    @Inject(method = "hasLineOfSight", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$checkSymmetricCache(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (!CommonConfig.mobSensingCache) {
            return;
        }
        if (target == null || this.mob == null || this.mob.level() == null || this.mob.level().isClientSide()) {
            return;
        }
        int targetId = target.getId();
        if (this.seen.contains(targetId) || this.unseen.contains(targetId)) {
            return;
        }
        if (Math.abs(this.mob.getEyeHeight() - target.getEyeHeight()) > 0.25F) {
            return;
        }
        byte cached = WorldOptState.getSymmetricSight(this.mob.getId(), targetId);
        if (cached >= 0) {
            boolean visible = cached == 1;
            if (visible) {
                this.seen.add(targetId);
            } else {
                this.unseen.add(targetId);
            }
            cir.setReturnValue(visible);
        }
    }

    @Inject(method = "hasLineOfSight", at = @At("RETURN"), require = 0)
    private void rr$recordSymmetricCache(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (!CommonConfig.mobSensingCache) {
            return;
        }
        if (target != null && this.mob != null && this.mob.level() != null && !this.mob.level().isClientSide()) {
            if (Math.abs(this.mob.getEyeHeight() - target.getEyeHeight()) <= 0.25F) {
                WorldOptState.putSymmetricSight(this.mob.getId(), target.getId(), Boolean.TRUE.equals(cir.getReturnValue()));
            }
        }
    }
}
