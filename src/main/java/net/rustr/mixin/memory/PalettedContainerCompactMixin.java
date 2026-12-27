package net.rustr.mixin.memory;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import net.rustr.duck.PalettedContainerCompactAccess;
import net.rustr.engine.CompactedBitStorage;
import net.rustr.nativecore.RustBridge;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PalettedContainer.class)
public abstract class PalettedContainerCompactMixin<T> implements PalettedContainerCompactAccess {
    @Unique
    private static final Field RR$DATA_FIELD;
    @Unique
    private static final Field RR$CFG_FIELD;
    @Unique
    private static final Field RR$STORAGE_FIELD;
    @Unique
    private static final Field RR$PALETTE_FIELD;
    @Unique
    private static final Constructor<?> RR$DATA_CTOR;
    @Unique
    private static final boolean RR$REFLECTION_OK;

    static {
        Field dataF = null;
        Field cfgF = null;
        Field storageF = null;
        Field paletteF = null;
        Constructor<?> ctor = null;
        boolean ok = false;
        try {
            dataF = PalettedContainer.class.getDeclaredField("data");
            dataF.setAccessible(true);
            Class<?> dataClass = dataF.getType();
            cfgF = dataClass.getDeclaredField("configuration");
            cfgF.setAccessible(true);
            storageF = dataClass.getDeclaredField("storage");
            storageF.setAccessible(true);
            paletteF = dataClass.getDeclaredField("palette");
            paletteF.setAccessible(true);
            ctor = dataClass.getDeclaredConstructors()[0];
            ctor.setAccessible(true);
            ok = true;
        } catch (Throwable ignored) {
        }
        RR$DATA_FIELD = dataF;
        RR$CFG_FIELD = cfgF;
        RR$STORAGE_FIELD = storageF;
        RR$PALETTE_FIELD = paletteF;
        RR$DATA_CTOR = ctor;
        RR$REFLECTION_OK = ok;
    }

    @Override
    @Unique
    public boolean rr$isStorageCompacted() {
        if (!RR$REFLECTION_OK) {
            return false;
        }
        try {
            Object current = RR$DATA_FIELD.get(this);
            return current != null && RR$STORAGE_FIELD.get(current) instanceof CompactedBitStorage;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    @Unique
    public synchronized boolean rr$compactStorage(long key) {
        if (!RR$REFLECTION_OK) {
            return false;
        }
        try {
            Object current = RR$DATA_FIELD.get(this);
            if (current == null) {
                return false;
            }
            Object rawStorage = RR$STORAGE_FIELD.get(current);
            if (!(rawStorage instanceof SimpleBitStorage simple)) {
                return false;
            }
            long[] words = simple.getRaw();
            if (words == null || words.length < 16) {
                return false;
            }
            int compressed = RustBridge.compactSection(key, words);
            if (compressed <= 0) {
                return false;
            }
            final Object cfg = RR$CFG_FIELD.get(current);
            final Object palette = RR$PALETTE_FIELD.get(current);
            final CompactedBitStorage[] selfRef = new CompactedBitStorage[1];
            CompactedBitStorage compacted = new CompactedBitStorage(
                key,
                simple.getBits(),
                simple.getSize(),
                words.length,
                () -> {
                    try {
                        CompactedBitStorage target = selfRef[0];
                        if (target == null) {
                            return;
                        }
                        Object now = RR$DATA_FIELD.get(this);
                        if (now != null && RR$STORAGE_FIELD.get(now) == target) {
                            SimpleBitStorage rebuilt = target.materialize();
                            Object curCfg = RR$CFG_FIELD.get(now);
                            Object curPalette = RR$PALETTE_FIELD.get(now);
                            Object restoredData = RR$DATA_CTOR.newInstance(curCfg, rebuilt, curPalette);
                            RR$DATA_FIELD.set(this, restoredData);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            );
            selfRef[0] = compacted;
            Object swapped = RR$DATA_CTOR.newInstance(cfg, (BitStorage)compacted, palette);
            RR$DATA_FIELD.set(this, swapped);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    @Unique
    public synchronized boolean rr$releaseCompactedStorage() {
        if (!RR$REFLECTION_OK) {
            return false;
        }
        try {
            Object current = RR$DATA_FIELD.get(this);
            if (current != null && RR$STORAGE_FIELD.get(current) instanceof CompactedBitStorage compacted) {
                return compacted.releaseIfCompacted();
            }
        } catch (Throwable ignored) {
        }
        return false;
    }
}
