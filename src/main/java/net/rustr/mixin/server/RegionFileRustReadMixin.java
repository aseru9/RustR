package net.rustr.mixin.server;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import net.rustr.CommonConfig;
import net.rustr.engine.ColdSectionPool;
import net.rustr.engine.RustChunkOutputBuffer;
import net.rustr.nativecore.RustBridge;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RegionFile.class)
public abstract class RegionFileRustReadMixin {
    @Unique
    private final long rr$regionId = ColdSectionPool.nextRegionId();

    @Shadow
    @Final
    RegionFileVersion version;

    @Shadow
    protected abstract void write(ChunkPos pos, ByteBuffer data) throws IOException;

    @Unique
    private long rr$cacheKey(ChunkPos pos) {
        if (pos == null) {
            return 0L;
        }
        int localSlot = (pos.x & 31) | ((pos.z & 31) << 5);
        return (this.rr$regionId << 10) | (localSlot & 0x3FFL);
    }

    @Inject(method = "createChunkInputStream", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$decompressRegionChunkInRust(
        ChunkPos pos, byte versionId, InputStream rawStream, CallbackInfoReturnable<DataInputStream> cir
    ) throws IOException {
        if (versionId != 2 || !CommonConfig.rustRegionDecompress || !RustBridge.isNativeReady()) {
            return;
        }
        long cacheKey = rr$cacheKey(pos);
        if (cacheKey != 0L) {
            byte[] cached = RustBridge.regionCacheGet(cacheKey);
            if (cached != null && cached.length > 0) {
                cir.setReturnValue(new DataInputStream(new ByteArrayInputStream(cached)));
                return;
            }
        }
        if (!(rawStream instanceof ByteArrayInputStream bais)) {
            return;
        }
        bais.mark(0);
        byte[] compressed = bais.readAllBytes();
        byte[] decoded = RustBridge.decompressStream(compressed);
        if (decoded != null && decoded.length > 0) {
            if (cacheKey != 0L) {
                RustBridge.regionCachePut(cacheKey, decoded);
            }
            cir.setReturnValue(new DataInputStream(new ByteArrayInputStream(decoded)));
            return;
        }
        bais.reset();
    }

    @Inject(method = "getChunkDataOutputStream", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$compressRegionChunkInRust(ChunkPos pos, CallbackInfoReturnable<DataOutputStream> cir) {
        if (this.version != RegionFileVersion.VERSION_DEFLATE || !CommonConfig.rustRegionDecompress || !RustBridge.isNativeReady()) {
            return;
        }
        long cacheKey = rr$cacheKey(pos);
        cir.setReturnValue(new DataOutputStream(new RustChunkOutputBuffer(cacheKey, framed -> this.write(pos, framed))));
    }

    @Inject(method = "write(Lnet/minecraft/world/level/ChunkPos;Ljava/nio/ByteBuffer;)V", at = @At("HEAD"), require = 0)
    private void rr$invalidateRegionCacheOnWrite(ChunkPos pos, ByteBuffer data, CallbackInfo ci) {
        long cacheKey = rr$cacheKey(pos);
        if (cacheKey != 0L) {
            RustBridge.regionCacheInvalidate(cacheKey);
        }
    }

    @Inject(method = "clear", at = @At("HEAD"), require = 0)
    private void rr$invalidateRegionCacheOnClear(ChunkPos pos, CallbackInfo ci) {
        long cacheKey = rr$cacheKey(pos);
        if (cacheKey != 0L) {
            RustBridge.regionCacheInvalidate(cacheKey);
        }
    }
}
