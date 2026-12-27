package net.rustr.engine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import net.rustr.nativecore.RustBridge;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;

public final class RustChunkOutputBuffer extends ByteArrayOutputStream {
    @FunctionalInterface
    public interface ChunkWriter {
        void write(ByteBuffer framed) throws IOException;
    }

    private final long cacheKey;
    private final ChunkWriter writer;
    private boolean closed;

    public RustChunkOutputBuffer(long cacheKey, ChunkWriter writer) {
        super(4096);
        this.cacheKey = cacheKey;
        this.writer = writer;
    }

    @Override
    public void close() throws IOException {
        if (this.closed) {
            return;
        }
        this.closed = true;
        if (this.cacheKey != 0L) {
            RustBridge.regionCacheInvalidate(this.cacheKey);
        }
        byte[] compressed = RustBridge.compressBytes(this.buf, 0, this.count, 4);
        if (compressed == null || compressed.length == 0) {
            ByteArrayOutputStream fallback = new ByteArrayOutputStream(this.count / 2 + 16);
            try (OutputStream zos = RegionFileVersion.VERSION_DEFLATE.wrap(fallback)) {
                zos.write(this.buf, 0, this.count);
            }
            compressed = fallback.toByteArray();
        }
        int payloadLen = compressed.length + 1;
        ByteBuffer framed = ByteBuffer.allocate(4 + payloadLen);
        framed.putInt(payloadLen);
        framed.put((byte)2);
        framed.put(compressed);
        framed.flip();
        this.writer.write(framed);
    }
}
