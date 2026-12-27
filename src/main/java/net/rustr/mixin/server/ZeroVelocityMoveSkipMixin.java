package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class ZeroVelocityMoveSkipMixin {
    @Inject(method = "move", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipZeroMovement(MoverType type, Vec3 pos, CallbackInfo ci) {
        if (type != MoverType.SELF || pos == null || pos.x != 0.0 || pos.y != 0.0 || pos.z != 0.0 || !CommonConfig.zeroVelocityMoveSkip) {
            return;
        }
        Entity self = (Entity)(Object)this;
        if (!(self instanceof ItemEntity || self instanceof ExperienceOrb)) {
            return;
        }
        if (!self.noPhysics
            && !self.isPassenger()
            && self.onGround()
            && !self.isInWater()
            && !self.isInLava()
            && !self.horizontalCollision
            && (self.tickCount & 3) != 0) {
            ci.cancel();
        }
    }
}
