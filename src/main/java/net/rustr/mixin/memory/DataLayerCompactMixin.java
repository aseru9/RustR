package net.rustr.mixin.memory;

import java.util.concurrent.atomic.AtomicBoolean;
import net.rustr.CommonConfig;
import net.rustr.duck.DataLayerCompactAccess;
import net.rustr.engine.ColdSectionPool;
import net.rustr.nativecore.RustBridge;
import net.minecraft.world.level.chunk.DataLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DataLayer.class)
public abstract class DataLayerCompactMixin implements DataLayerCompactAccess {
    @Shadow
    protected byte[] data;
    @Shadow
    private int defaultValue;
    @Unique
    private volatile long rr$compactedKey = 0L;
    @Unique
    private AtomicBoolean rr$cleanerToken;

    @Inject(method = "<init>([B)V", at = @At("RETURN"), require = 0)
    private void rr$collapseUniformLightArray(byte[] bytes, CallbackInfo ci) {
        if (!CommonConfig.uniformLightCollapse) {
            return;
        }
        byte[] arr = this.data;
        if (arr == null || arr.length != 2048) {
            return;
        }
        byte first = arr[0];
        int lo = first & 0xF;
        int hi = (first >>> 4) & 0xF;
        if (lo != hi) {
            return;
        }
        for (int i = 1; i < 2048; i++) {
            if (arr[i] != first) {
                return;
            }
        }
        this.data = null;
        this.defaultValue = lo;
    }

    @Inject(method = "get(I)I", at = @At("HEAD"), require = 0)
    private void rr$restoreBeforeGet(int idx, CallbackInfoReturnable<Integer> cir) {
        if (this.rr$compactedKey != 0L) {
            rr$materialize();
        }
    }

    @Inject(method = "set(II)V", at = @At("HEAD"), require = 0)
    private void rr$restoreBeforeSet(int idx, int val, CallbackInfo ci) {
        if (this.rr$compactedKey != 0L) {
            rr$materialize();
        }
    }

    @Inject(method = "getData", at = @At("HEAD"), require = 0)
    private void rr$restoreBeforeGetData(CallbackInfoReturnable<byte[]> cir) {
        if (this.rr$compactedKey != 0L) {
            rr$materialize();
        }
    }

    @Inject(method = "copy", at = @At("HEAD"), require = 0)
    private void rr$restoreBeforeCopy(CallbackInfoReturnable<DataLayer> cir) {
        if (this.rr$compactedKey != 0L) {
            rr$materialize();
        }
    }

    @Inject(method = "isEmpty", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$notEmptyWhenCompacted(CallbackInfoReturnable<Boolean> cir) {
        if (this.rr$compactedKey != 0L) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "fill", at = @At("HEAD"), require = 0)
    private void rr$releaseBeforeFill(int val, CallbackInfo ci) {
        if (this.rr$compactedKey != 0L) {
            rr$releaseLightLayer();
        }
    }

    @Override
    @Unique
    public boolean rr$isLightCompacted() {
        return this.rr$compactedKey != 0L;
    }

    @Override
    @Unique
    public synchronized boolean rr$compactLightLayer(long key) {
        if (this.rr$compactedKey != 0L || this.data == null || this.data.length != 2048) {
            return false;
        }
        int compressed = RustBridge.compactBytes(key, this.data);
        if (compressed <= 0) {
            return false;
        }
        this.rr$cleanerToken = ColdSectionPool.trackOffHeapKey(this, key);
        this.rr$compactedKey = key;
        this.data = null;
        return true;
    }

    @Override
    @Unique
    public synchronized boolean rr$releaseLightLayer() {
        long key = this.rr$compactedKey;
        if (key == 0L) {
            return false;
        }
        this.rr$compactedKey = 0L;
        AtomicBoolean token = this.rr$cleanerToken;
        this.rr$cleanerToken = null;
        if (token == null || token.compareAndSet(true, false)) {
            return RustBridge.releaseSection(key);
        }
        return false;
    }

    @Unique
    private synchronized void rr$materialize() {
        long key = this.rr$compactedKey;
        if (key == 0L) {
            return;
        }
        AtomicBoolean token = this.rr$cleanerToken;
        this.rr$cleanerToken = null;
        if (token != null) {
            token.set(false);
        }
        byte[] restored = RustBridge.restoreBytes(key, 2048);
        this.data = restored != null ? restored : new byte[2048];
        this.rr$compactedKey = 0L;
    }
}
