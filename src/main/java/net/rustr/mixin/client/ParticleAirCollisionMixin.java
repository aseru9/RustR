package net.rustr.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Particle.class)
public abstract class ParticleAirCollisionMixin {
    @Shadow
    @Final
    protected ClientLevel level;
    @Unique
    private final BlockPos.MutableBlockPos rr$probePos = new BlockPos.MutableBlockPos();

    @WrapOperation(
        method = "move",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;collideBoundingBox(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/world/level/Level;Ljava/util/List;)Lnet/minecraft/world/phys/Vec3;"
        ),
        require = 0
    )
    private Vec3 rr$skipAirVoxelCollision(
        Entity entity,
        Vec3 movement,
        AABB bb,
        Level world,
        List<?> shapes,
        Operation<Vec3> original
    ) {
        if (this.level != null && movement != null && bb != null && (shapes == null || shapes.isEmpty())) {
            double minX = Math.min(bb.minX, bb.minX + movement.x);
            double minY = Math.min(bb.minY, bb.minY + movement.y);
            double minZ = Math.min(bb.minZ, bb.minZ + movement.z);
            double maxX = Math.max(bb.maxX, bb.maxX + movement.x);
            double maxY = Math.max(bb.maxY, bb.maxY + movement.y);
            double maxZ = Math.max(bb.maxZ, bb.maxZ + movement.z);
            int x0 = (int)Math.floor(minX);
            int y0 = (int)Math.floor(minY - 0.5);
            int z0 = (int)Math.floor(minZ);
            int x1 = (int)Math.floor(maxX);
            int y1 = (int)Math.floor(maxY);
            int z1 = (int)Math.floor(maxZ);
            if ((x1 - x0) <= 1 && (y1 - y0) <= 1 && (z1 - z0) <= 1) {
                boolean allAir = true;
                for (int x = x0; x <= x1 && allAir; x++) {
                    for (int y = y0; y <= y1 && allAir; y++) {
                        for (int z = z0; z <= z1; z++) {
                            if (!this.level.getBlockState(this.rr$probePos.set(x, y, z)).isAir()) {
                                allAir = false;
                                break;
                            }
                        }
                    }
                }
                if (allAir) {
                    return movement;
                }
            }
        }
        return original.call(entity, movement, bb, world, shapes);
    }
}
