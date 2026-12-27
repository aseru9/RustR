package net.rustr.duck;

import net.minecraft.world.phys.AABB;

public interface EntitySectionCheckAccess {
    boolean rr$hasOtherEntityInArea(AABB area, Object excluded);
}
