package net.rustr.mixin.server;

import net.rustr.duck.EntitySectionCheckAccess;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntitySectionStorage.class)
public abstract class EntitySectionCheckMixin<T extends EntityAccess> implements EntitySectionCheckAccess {
    @Shadow
    public abstract void forEachAccessibleNonEmptySection(AABB area, AbortableIterationConsumer<EntitySection<T>> consumer);

    @Override
    @Unique
    public boolean rr$hasOtherEntityInArea(AABB area, Object excluded) {
        boolean[] found = new boolean[1];
        this.forEachAccessibleNonEmptySection(area, section -> {
            if (section == null || section.isEmpty()) {
                return AbortableIterationConsumer.Continuation.CONTINUE;
            }
            if (section.size() > 1) {
                found[0] = true;
                return AbortableIterationConsumer.Continuation.ABORT;
            }
            section.getEntities(area, entry -> {
                if (entry != excluded) {
                    found[0] = true;
                    return AbortableIterationConsumer.Continuation.ABORT;
                }
                return AbortableIterationConsumer.Continuation.CONTINUE;
            });
            return found[0] ? AbortableIterationConsumer.Continuation.ABORT : AbortableIterationConsumer.Continuation.CONTINUE;
        });
        return found[0];
    }
}
