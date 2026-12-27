package net.rustr.mixin.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.rustr.ClientConfig;
import net.rustr.nativecore.RustBridge;
import net.minecraft.client.renderer.texture.MipmapGenerator;
import net.neoforged.neoforge.client.ClientHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MipmapGenerator.class)
public abstract class NativeMipmapMixin {
    @Inject(method = "generateMipLevels", at = @At("HEAD"), cancellable = true, require = 0)
    private static void rr$generateMipmapsInRust(NativeImage[] images, int mipLevel, CallbackInfoReturnable<NativeImage[]> cir) {
        if (!ClientConfig.nativeMipmapGeneration) {
            return;
        }
        if (!RustBridge.isNativeReady() || images == null || images.length == 0 || mipLevel <= 0 || mipLevel > 15) {
            return;
        }
        if (mipLevel + 1 <= images.length) {
            cir.setReturnValue(images);
            return;
        }
        if (images.length > 1) {
            return;
        }
        NativeImage base = images[0];
        if (base == null || base.format() != NativeImage.Format.RGBA) {
            return;
        }
        int w = base.getWidth();
        int h = base.getHeight();
        if (w < 2 || h < 2 || w > 16384 || h > 16384 || (w & 1) != 0 || (h & 1) != 0) {
            return;
        }
        if (mipLevel > ClientHooks.getMaxMipmapLevel(w, h)) {
            return;
        }

        NativeImage[] out = new NativeImage[mipLevel + 1];
        long[] ptrs = new long[mipLevel + 1];
        out[0] = base;
        ptrs[0] = ((NativeImagePtrAccess)(Object)base).rr$getPixelsPtr();
        if (ptrs[0] == 0L) {
            return;
        }

        int curW = w;
        int curH = h;
        for (int level = 1; level <= mipLevel; level++) {
            if (curW < 2 || curH < 2 || (curW & 1) != 0 || (curH & 1) != 0) {
                rr$closeGenerated(out, images, level);
                return;
            }
            curW >>= 1;
            curH >>= 1;
            NativeImage next = (level < images.length && images[level] != null)
                ? images[level]
                : new NativeImage(curW, curH, false);
            if (next.format() != NativeImage.Format.RGBA || next.getWidth() != curW || next.getHeight() != curH) {
                if (level >= images.length || next != images[level]) {
                    next.close();
                }
                rr$closeGenerated(out, images, level);
                return;
            }
            long ptr = ((NativeImagePtrAccess)(Object)next).rr$getPixelsPtr();
            if (ptr == 0L) {
                if (level >= images.length || next != images[level]) {
                    next.close();
                }
                rr$closeGenerated(out, images, level);
                return;
            }
            out[level] = next;
            ptrs[level] = ptr;
        }

        if (!RustBridge.generateMipChainPtr(ptrs, w, h)) {
            rr$closeGenerated(out, images, mipLevel + 1);
            return;
        }
        cir.setReturnValue(out);
    }

    @Unique
    private static void rr$closeGenerated(NativeImage[] out, NativeImage[] original, int upTo) {
        for (int i = 1; i < upTo; i++) {
            if (out[i] != null && (i >= original.length || out[i] != original[i])) {
                out[i].close();
            }
        }
    }
}
