package net.rustr.engine;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.rustr.RustR;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

public final class IngredientCacheTrimmer {
    private static final Field ITEM_STACKS_FIELD = resolveField("itemStacks");
    private static final Field STACKING_IDS_FIELD = resolveField("stackingIds");
    private static final AtomicLong LAST_PURGE_MS = new AtomicLong(0L);
    private static final long COOLDOWN_MS = 15000L;
    private static volatile Supplier<RecipeManager> clientRecipeSupplier;
    private static volatile Consumer<Runnable> clientExecutor;

    private IngredientCacheTrimmer() {
    }

    public static void setClientHooks(Supplier<RecipeManager> supplier, Consumer<Runnable> executor) {
        clientRecipeSupplier = supplier;
        clientExecutor = executor;
    }

    public static int trimActiveRecipes(boolean force) {
        if (ITEM_STACKS_FIELD == null) {
            return 0;
        }
        long now = System.currentTimeMillis();
        if (!force && (now - LAST_PURGE_MS.get()) < COOLDOWN_MS) {
            return 0;
        }
        LAST_PURGE_MS.set(now);
        int cleared = 0;

        MinecraftServer server = RustR.getActiveServer();
        RecipeManager serverMgr = server != null ? server.getRecipeManager() : null;
        if (server != null && serverMgr != null) {
            if (server.isSameThread()) {
                cleared += purgeManager(serverMgr);
            } else {
                try {
                    server.execute(() -> {
                        if (RustR.getActiveServer() == server) {
                            purgeManager(serverMgr);
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        }

        Supplier<RecipeManager> supplier = clientRecipeSupplier;
        Consumer<Runnable> exec = clientExecutor;
        if (supplier != null && exec != null) {
            try {
                exec.accept(() -> {
                    RecipeManager clientMgr = supplier.get();
                    if (clientMgr != null && clientMgr != serverMgr) {
                        purgeManager(clientMgr);
                    }
                });
            } catch (Throwable ignored) {
            }
        }
        return cleared;
    }

    private static int purgeManager(RecipeManager manager) {
        int cleared = 0;
        try {
            Collection<RecipeHolder<?>> recipes = manager.getRecipes();
            for (RecipeHolder<?> holder : recipes) {
                if (holder == null || holder.value() == null) {
                    continue;
                }
                for (Ingredient ing : holder.value().getIngredients()) {
                    if (ing == null || ing.isEmpty() || ing.isCustom()) {
                        continue;
                    }
                    if (ITEM_STACKS_FIELD.get(ing) != null) {
                        ITEM_STACKS_FIELD.set(ing, null);
                        cleared++;
                    }
                    if (STACKING_IDS_FIELD != null && STACKING_IDS_FIELD.get(ing) != null) {
                        STACKING_IDS_FIELD.set(ing, null);
                        cleared++;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return cleared;
    }

    private static Field resolveField(String name) {
        try {
            Field f = Ingredient.class.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
