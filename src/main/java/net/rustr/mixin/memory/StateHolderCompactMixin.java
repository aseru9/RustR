package net.rustr.mixin.memory;

import com.google.common.collect.Table;
import java.util.Map;
import net.rustr.CommonConfig;
import net.rustr.engine.CompactNeighbourTable;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(StateHolder.class)
public abstract class StateHolderCompactMixin<O, S> {
    @Shadow
    private Table<Property<?>, Comparable<?>, S> neighbours;

    @Inject(method = "populateNeighbours", at = @At("RETURN"), require = 0)
    private void rr$compactNeighbourTable(Map<Map<Property<?>, Comparable<?>>, S> possibleStateMap, CallbackInfo ci) {
        if (CommonConfig.compactStateNeighbours && this.neighbours != null && !this.neighbours.isEmpty()) {
            this.neighbours = CompactNeighbourTable.compact(this.neighbours);
        }
    }
}
