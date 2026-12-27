package net.rustr.mixin.client;

import net.rustr.engine.ColdSectionPool;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkUnloadMixin {
    @Shadow
    public abstract LevelChunk getChunk(int x, int z, ChunkStatus status, boolean load);

    @Inject(method = "drop", at = @At("HEAD"), require = 0)
    private void rr$releaseCompactedClientChunk(ChunkPos pos, CallbackInfo ci) {
        if (pos != null) {
            LevelChunk chunk = this.getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
            if (chunk != null) {
                ColdSectionPool.releaseChunk(chunk);
            }
        }
    }
}
