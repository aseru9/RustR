package net.rustr.mixin.server;

import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.rustr.CommonConfig;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PoiSection.class)
public abstract class PoiSectionFastEmptyMixin {
    @Shadow
    @Final
    private Short2ObjectMap<PoiRecord> records;

    @Inject(method = "getRecords", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$shortCircuitEmptySection(
        Predicate<Holder<PoiType>> typePredicate, PoiManager.Occupancy status, CallbackInfoReturnable<Stream<PoiRecord>> cir
    ) {
        if (!CommonConfig.poiFastEmpty) {
            return;
        }
        if (this.records.isEmpty()) {
            cir.setReturnValue(Stream.empty());
        }
    }
}
