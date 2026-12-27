package net.rustr.engine;

import net.minecraft.world.item.crafting.RecipeHolder;

public final class RecentRecipeRing {
    public static final int SLOTS = 8;
    public long generation = -1L;
    public final RecipeHolder<?>[] entries = new RecipeHolder<?>[SLOTS];

    public void reset(long gen) {
        this.generation = gen;
        for (int i = 0; i < SLOTS; i++) {
            this.entries[i] = null;
        }
    }

    public void push(RecipeHolder<?> holder) {
        if (this.entries[0] == holder) {
            return;
        }
        for (int i = SLOTS - 1; i > 0; i--) {
            this.entries[i] = this.entries[i - 1];
        }
        this.entries[0] = holder;
    }
}
