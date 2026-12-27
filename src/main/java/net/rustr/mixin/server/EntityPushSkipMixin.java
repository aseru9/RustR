package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.rustr.duck.EntitySectionCheckAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class EntityPushSkipMixin {
    @Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipEmptyPushScan(CallbackInfo ci) {
        if (!CommonConfig.entityPushSkip) {
            return;
        }
        LivingEntity self = (LivingEntity)(Object)this;
        Level level = self.level();
        if (!(level instanceof ServerLevel serverLevel) || !serverLevel.getPartEntities().isEmpty()) {
            return;
        }
        PersistentEntitySectionManager<Entity> manager = ((ServerLevelEntityAccess)serverLevel).rr$getEntityManager();
        if (manager != null && self.getBoundingBox() != null) {
            @SuppressWarnings("unchecked")
            EntitySectionStorage<Entity> storage = ((EntityManagerStorageAccess<Entity>)manager).rr$getSectionStorage();
            if (storage instanceof EntitySectionCheckAccess check && !check.rr$hasOtherEntityInArea(self.getBoundingBox(), self)) {
                ci.cancel();
            }
        }
    }
}
