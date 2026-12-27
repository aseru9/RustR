package net.rustr.mixin.memory;

import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.rustr.CommonConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StructureTemplateManager.class)
public abstract class StructureTemplateLruMixin {
    @Shadow
    @Final
    private Map<ResourceLocation, Optional<StructureTemplate>> structureRepository;

    @Inject(method = "get", at = @At("RETURN"), require = 0)
    private void rr$boundTemplateCache(ResourceLocation id, CallbackInfoReturnable<Optional<StructureTemplate>> cir) {
        int limit = Math.max(32, CommonConfig.structureTemplateCacheLimit);
        if (this.structureRepository.size() > limit + 32) {
            int toRemove = this.structureRepository.size() - limit;
            Iterator<Map.Entry<ResourceLocation, Optional<StructureTemplate>>> it = this.structureRepository.entrySet().iterator();
            while (toRemove > 0 && it.hasNext()) {
                Map.Entry<ResourceLocation, Optional<StructureTemplate>> e = it.next();
                if (!Objects.equals(e.getKey(), id)) {
                    it.remove();
                    toRemove--;
                }
            }
        }
    }
}
