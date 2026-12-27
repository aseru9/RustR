package net.rustr.mixin.memory;

import net.rustr.engine.ColdSectionPool;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ColdChunkUnloadMixin {
    @Inject(method = "unload(Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("TAIL"), require = 0)
    private void rr$releaseCompactedOnUnload(LevelChunk chunk, CallbackInfo ci) {
        if (chunk != null) {
            ColdSectionPool.releaseChunk(chunk);
        }
    }
}
