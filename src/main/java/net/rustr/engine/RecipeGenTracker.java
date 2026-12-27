package net.rustr.engine;

import java.util.concurrent.atomic.AtomicLong;

public final class RecipeGenTracker {
    private static final AtomicLong GENERATION = new AtomicLong(1L);
    private static volatile int indexedItems = 0;

    private RecipeGenTracker() {
    }

    public static long currentGeneration() {
        return GENERATION.get();
    }

    public static void bumpGeneration() {
        GENERATION.incrementAndGet();
        indexedItems = 0;
    }

    public static int getIndexedItems() {
        return indexedItems;
    }

    public static void setIndexedItems(int count) {
        indexedItems = Math.max(0, count);
    }
}
