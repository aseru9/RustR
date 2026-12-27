package net.rustr.mixin.server;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import java.util.zip.Deflater;
import net.rustr.CommonConfig;
import net.rustr.nativecore.RustBridge;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.network.VarInt;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CompressionEncoder.class)
public abstract class CompressionBufferReuseMixin {
    @Unique
    private static final int RR$MAX_PACKET_BYTES = 8388608;
    @Unique
    private static final int RR$MAX_SCRATCH_BYTES = 65536;
    @Unique
    private static final int RR$MAX_DIRECT_NATIVE_BYTES = 1048576;
    @Unique
    private static final int RR$NATIVE_MIN_BYTES = 4096;
    @Unique
    private static final ThreadLocal<byte[]> RR$SCRATCH = new ThreadLocal<>();

    @Shadow
    @Final
    private byte[] encodeBuf;
    @Shadow
    @Final
    private Deflater deflater;
    @Shadow
    private int threshold;

    @Inject(
        method = "encode(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Lio/netty/buffer/ByteBuf;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    private void rr$encodeZeroAlloc(ChannelHandlerContext ctx, ByteBuf msg, ByteBuf out, CallbackInfo ci) {
        if (!CommonConfig.compressionBufferReuse || msg == null || out == null) {
            return;
        }
        int readable = msg.readableBytes();
        if (readable < this.threshold || readable > RR$MAX_PACKET_BYTES) {
            return;
        }

        boolean useNative = RustBridge.isNativeReady() && readable >= RR$NATIVE_MIN_BYTES;

        if (msg.hasArray()) {
            int offset = msg.arrayOffset() + msg.readerIndex();
            if (useNative) {
                byte[] compressed = RustBridge.compressBytes(msg.array(), offset, readable, 4);
                if (compressed != null) {
                    msg.readerIndex(msg.readerIndex() + readable);
                    VarInt.write(out, readable);
                    out.writeBytes(compressed);
                    ci.cancel();
                    return;
                }
            }
            VarInt.write(out, readable);
            this.deflater.setInput(msg.array(), offset, readable);
            msg.readerIndex(msg.readerIndex() + readable);
            rr$flushDeflater(out);
            ci.cancel();
            return;
        }

        if (readable <= RR$MAX_SCRATCH_BYTES) {
            byte[] scratch = RR$SCRATCH.get();
            if (scratch == null || scratch.length < readable) {
                int size = Math.min(RR$MAX_SCRATCH_BYTES, Math.max(4096, Integer.highestOneBit(readable - 1) << 1));
                scratch = new byte[size];
                RR$SCRATCH.set(scratch);
            }
            msg.readBytes(scratch, 0, readable);
            if (useNative) {
                byte[] compressed = RustBridge.compressBytes(scratch, 0, readable, 4);
                if (compressed != null) {
                    VarInt.write(out, readable);
                    out.writeBytes(compressed);
                    ci.cancel();
                    return;
                }
            }
            VarInt.write(out, readable);
            this.deflater.setInput(scratch, 0, readable);
            rr$flushDeflater(out);
            ci.cancel();
            return;
        }

        if (useNative && readable <= RR$MAX_DIRECT_NATIVE_BYTES) {
            byte[] temp = new byte[readable];
            msg.getBytes(msg.readerIndex(), temp, 0, readable);
            byte[] compressed = RustBridge.compressBytes(temp, 0, readable, 4);
            if (compressed != null) {
                msg.readerIndex(msg.readerIndex() + readable);
                VarInt.write(out, readable);
                out.writeBytes(compressed);
                ci.cancel();
            }
        }
    }

    @Unique
    private void rr$flushDeflater(ByteBuf out) {
        try {
            this.deflater.finish();
            while (!this.deflater.finished()) {
                int n = this.deflater.deflate(this.encodeBuf);
                if (n > 0) {
                    out.writeBytes(this.encodeBuf, 0, n);
                } else if (this.deflater.needsInput()) {
                    break;
                }
            }
        } finally {
            this.deflater.reset();
        }
    }
}
