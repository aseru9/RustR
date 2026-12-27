package net.rustr.engine;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import net.rustr.nativecore.RustBridge;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;

public final class CompactedBitStorage implements BitStorage {
    private final long key;
    private final int bits;
    private final int size;
    private final int rawLength;
    private final Runnable onRestore;
    private final AtomicBoolean offHeapActive;
    private volatile SimpleBitStorage materialized;
    private volatile boolean released;

    public CompactedBitStorage(long key, int bits, int size, int rawLength, Runnable onRestore) {
        this.key = key;
        this.bits = bits;
        this.size = size;
        this.rawLength = rawLength;
        this.onRestore = onRestore;
        this.offHeapActive = ColdSectionPool.trackOffHeapKey(this, key);
    }

    public SimpleBitStorage materialize() {
        SimpleBitStorage local = this.materialized;
        if (local != null) {
            return local;
        }
        SimpleBitStorage rebuilt;
        boolean newlyRestored = false;
        synchronized (this) {
            if (this.materialized != null) {
                return this.materialized;
            }
            this.offHeapActive.set(false);
            long[] words = RustBridge.restoreSection(this.key, this.rawLength);
            if (words == null || words.length != this.rawLength) {
                words = new long[this.rawLength];
            }
            this.released = true;
            rebuilt = new SimpleBitStorage(this.bits, this.size, words);
            this.materialized = rebuilt;
            newlyRestored = true;
        }
        if (newlyRestored && this.onRestore != null) {
            this.onRestore.run();
        }
        return rebuilt;
    }

    public boolean releaseIfCompacted() {
        if (this.released || this.materialized != null) {
            return false;
        }
        synchronized (this) {
            if (this.released || this.materialized != null) {
                return false;
            }
            this.released = true;
            if (this.offHeapActive.compareAndSet(true, false)) {
                return RustBridge.releaseSection(this.key);
            }
            return false;
        }
    }

    @Override
    public int getAndSet(int index, int value) {
        return materialize().getAndSet(index, value);
    }

    @Override
    public void set(int index, int value) {
        materialize().set(index, value);
    }

    @Override
    public int get(int index) {
        return materialize().get(index);
    }

    @Override
    public long[] getRaw() {
        return materialize().getRaw();
    }

    @Override
    public int getSize() {
        return this.size;
    }

    @Override
    public int getBits() {
        return this.bits;
    }

    @Override
    public void getAll(IntConsumer consumer) {
        materialize().getAll(consumer);
    }

    @Override
    public void unpack(int[] out) {
        materialize().unpack(out);
    }

    @Override
    public BitStorage copy() {
        return materialize().copy();
    }
}
