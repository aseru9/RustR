package net.rustr.mixin.server;

import java.util.List;
import net.rustr.CommonConfig;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ExperienceOrb.class)
public abstract class XpOrbClumpMixin {
    @Shadow
    public int value;
    @Shadow
    private int count;

    @Inject(method = "scanForEntities", at = @At("TAIL"), require = 0)
    private void rr$clumpSameValueOrbs(CallbackInfo ci) {
        if (!CommonConfig.xpOrbClumping) {
            return;
        }
        ExperienceOrb self = (ExperienceOrb)(Object)this;
        Level level = self.level();
        if (level == null || level.isClientSide() || self.isRemoved() || (self.tickCount & 7) != 0) {
            return;
        }
        List<ExperienceOrb> nearby = level.getEntitiesOfClass(
            ExperienceOrb.class,
            self.getBoundingBox().inflate(2.5),
            other -> other != self && !other.isRemoved() && other.getId() > self.getId()
        );
        if (nearby.isEmpty()) {
            return;
        }
        long mergedCount = Math.max(1, this.count);
        for (ExperienceOrb other : nearby) {
            XpOrbClumpMixin otherAccess = (XpOrbClumpMixin)(Object)other;
            if (otherAccess.value == this.value) {
                long next = mergedCount + Math.max(1, otherAccess.count);
                if (next <= Integer.MAX_VALUE) {
                    mergedCount = next;
                    other.discard();
                }
            }
        }
        this.count = (int)mergedCount;
    }
}
