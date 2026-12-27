package net.rustr.engine;

import java.lang.ref.WeakReference;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

public final class BiomeRingCache {
    public static final int SLOTS = 16;
    public static final int MASK = SLOTS - 1;
    private static final WeakReference<Object> EMPTY_REF = new WeakReference<>(null);
    public WeakReference<Object> managerRef = EMPTY_REF;
    public long generation = Long.MIN_VALUE;
    public final int[] xs = new int[SLOTS];
    public final int[] ys = new int[SLOTS];
    public final int[] zs = new int[SLOTS];
    @SuppressWarnings("unchecked")
    public final Holder<Biome>[] holders = new Holder[SLOTS];

    public void reset(Object mgr, long gen) {
        this.managerRef = mgr != null ? new WeakReference<>(mgr) : EMPTY_REF;
        this.generation = gen;
        for (int i = 0; i < SLOTS; i++) {
            this.holders[i] = null;
        }
    }
}
