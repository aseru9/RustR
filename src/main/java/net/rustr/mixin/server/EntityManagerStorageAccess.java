package net.rustr.mixin.server;

import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PersistentEntitySectionManager.class)
public interface EntityManagerStorageAccess<T extends EntityAccess> {
    @Accessor("sectionStorage")
    EntitySectionStorage<T> rr$getSectionStorage();
}
