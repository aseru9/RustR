package net.rustr.client;

import net.minecraft.world.level.block.state.BlockState;

public final class EntityLightCacheTable {
    public static final int SLOTS = 1024;
    public static final int MASK = SLOTS - 1;
    public long epoch = Long.MIN_VALUE;
    public final long[] keys = new long[SLOTS];
    public final BlockState[] states = new BlockState[SLOTS];
    public final int[] values = new int[SLOTS];
    public final boolean[] valid = new boolean[SLOTS];

    public void reset(long newEpoch) {
        this.epoch = newEpoch;
        for (int i = 0; i < SLOTS; i++) {
            this.valid[i] = false;
            this.states[i] = null;
        }
    }
}
