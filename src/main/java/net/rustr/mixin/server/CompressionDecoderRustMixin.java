package net.rustr.mixin.server;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import net.rustr.CommonConfig;
import net.rustr.nativecore.RustBridge;
import net.minecraft.network.CompressionDecoder;
import net.minecraft.network.VarInt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CompressionDecoder.class)
public abstract class CompressionDecoderRustMixin {
    @Unique
    private static final int RR$NATIVE_MIN_BYTES = 4096;
    @Unique
    private static final int RR$MAX_SCRATCH_BYTES = 65536;
    @Unique
    private static final int RR$MAX_DIRECT_NATIVE_BYTES = 1048576;
    @Unique
    private static final ThreadLocal<byte[]> RR$SCRATCH = new ThreadLocal<>();

    @Shadow
    private int threshold;
    @Shadow
    private boolean validateDecompressed;

    @Inject(method = "decode", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$decodeInRust(ChannelHandlerContext ctx, ByteBuf in, List<Object> out, CallbackInfo ci) {
        if (!CommonConfig.compressionBufferReuse || !RustBridge.isNativeReady() || in == null || in.readableBytes() == 0) {
            return;
        }

        int startIdx = in.readerIndex();
        int uncompressedLen = VarInt.read(in);
        if (uncompressedLen == 0) {
            out.add(in.readBytes(in.readableBytes()));
            ci.cancel();
            return;
        }
        if (uncompressedLen <= 0 || uncompressedLen > 8388608) {
            in.readerIndex(startIdx);
            return;
        }
        if (this.validateDecompressed && uncompressedLen < this.threshold) {
            throw new DecoderException("Badly compressed packet - size of " + uncompressedLen + " is below server threshold of " + this.threshold);
        }

        int compressedLen = in.readableBytes();
        if (compressedLen < RR$NATIVE_MIN_BYTES) {
            in.readerIndex(startIdx);
            return;
        }

        byte[] decoded = null;
        if (in.hasArray()) {
            decoded = RustBridge.decompressBytes(in.array(), in.arrayOffset() + in.readerIndex(), compressedLen, uncompressedLen);
            if (decoded != null) {
                in.readerIndex(in.readerIndex() + compressedLen);
            }
        } else if (compressedLen <= RR$MAX_SCRATCH_BYTES) {
            byte[] scratch = RR$SCRATCH.get();
            if (scratch == null || scratch.length < compressedLen) {
                int size = Math.min(RR$MAX_SCRATCH_BYTES, Math.max(4096, Integer.highestOneBit(compressedLen - 1) << 1));
                scratch = new byte[size];
                RR$SCRATCH.set(scratch);
            }
            in.getBytes(in.readerIndex(), scratch, 0, compressedLen);
            decoded = RustBridge.decompressBytes(scratch, 0, compressedLen, uncompressedLen);
            if (decoded != null) {
                in.readerIndex(in.readerIndex() + compressedLen);
            }
        } else if (compressedLen <= RR$MAX_DIRECT_NATIVE_BYTES) {
            byte[] temp = new byte[compressedLen];
            in.getBytes(in.readerIndex(), temp, 0, compressedLen);
            decoded = RustBridge.decompressBytes(temp, 0, compressedLen, uncompressedLen);
            if (decoded != null) {
                in.readerIndex(in.readerIndex() + compressedLen);
            }
        }

        if (decoded == null) {
            in.readerIndex(startIdx);
            return;
        }

        ByteBuf output = ctx.alloc().buffer(uncompressedLen);
        output.writeBytes(decoded);
        out.add(output);
        ci.cancel();
    }
}
