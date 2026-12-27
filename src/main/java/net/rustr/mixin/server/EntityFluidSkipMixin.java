package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.rustr.duck.SectionFluidAccess;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityFluidSkipMixin {
    @SuppressWarnings("deprecation")
    @Inject(method = "updateFluidHeightAndDoFluidPushing(Lnet/minecraft/tags/TagKey;D)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$skipDrySections(TagKey<Fluid> fluidTag, double motionScale, CallbackInfoReturnable<Boolean> cir) {
        if (!CommonConfig.entityFluidSkip) {
            return;
        }
        Entity self = (Entity)(Object)this;
        if (self.isInWater() || self.isInLava() || (fluidTag != null && self.getFluidHeight(fluidTag) > 0.0)) {
            return;
        }
        Level level = self.level();
        if (level == null || !rr$areaHasAnyFluid(level, self.getBoundingBox())) {
            cir.setReturnValue(false);
        }
    }

    @Unique
    private static boolean rr$areaHasAnyFluid(Level level, AABB box) {
        if (box == null) {
            return true;
        }
        int minX = Mth.floor(box.minX + 0.001) >> 4;
        int maxX = Mth.floor(box.maxX - 0.001) >> 4;
        int minZ = Mth.floor(box.minZ + 0.001) >> 4;
        int maxZ = Mth.floor(box.maxZ - 0.001) >> 4;
        if (maxX - minX > 4 || maxZ - minZ > 4) {
            return true;
        }
        int minSec = level.getSectionIndex(Mth.floor(box.minY + 0.001));
        int maxSec = level.getSectionIndex(Mth.floor(box.maxY - 0.001));
        int totalSections = level.getSectionsCount();
        if (maxSec < 0 || minSec >= totalSections) {
            return false;
        }
        int clampedMin = Math.max(0, minSec);
        int clampedMax = Math.min(totalSections - 1, maxSec);

        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    return true;
                }
                LevelChunkSection[] sections = chunk.getSections();
                if (sections == null || sections.length == 0) {
                    return true;
                }
                int hi = Math.min(clampedMax, sections.length - 1);
                for (int sy = clampedMin; sy <= hi; sy++) {
                    LevelChunkSection sec = sections[sy];
                    if (sec != null && (!(sec instanceof SectionFluidAccess access) || access.rr$hasAnyFluid())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
