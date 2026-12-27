package net.rustr.mixin.server;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.rustr.CommonConfig;
import net.rustr.engine.RecentRecipeRing;
import net.rustr.engine.RecipeGenTracker;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RecipeManager.class, priority = 900)
public abstract class FastRecipeCacheMixin {
    @Unique
    private static final ThreadLocal<RecentRecipeRing> RR$RING = ThreadLocal.withInitial(RecentRecipeRing::new);
    @Unique
    private static volatile RecipeHolder<?>[] rr$indexedHolders = new RecipeHolder<?>[0];
    @Unique
    private static volatile Int2ObjectOpenHashMap<int[]> rr$invertedIndex;
    @Unique
    private static volatile Object rr$indexedOwner;
    @Unique
    private static volatile long rr$indexedGen = -1L;

    @Inject(method = "replaceRecipes", at = @At("RETURN"), require = 0)
    private void rr$onRecipesReplaced(Iterable<RecipeHolder<?>> recipes, CallbackInfo ci) {
        RecipeGenTracker.bumpGeneration();
        long gen = RecipeGenTracker.currentGeneration();
        rr$indexedGen = -1L;
        rr$indexedOwner = null;
        rr$invertedIndex = null;
        rr$indexedHolders = new RecipeHolder<?>[0];
        if (!CommonConfig.fastRecipeCache || recipes == null) {
            return;
        }
        RecipeManager self = (RecipeManager)(Object)this;
        CompletableFuture.delayedExecutor(600L, TimeUnit.MILLISECONDS).execute(() -> {
            if (RecipeGenTracker.currentGeneration() != gen || !CommonConfig.fastRecipeCache) {
                return;
            }
            List<RecipeHolder<?>> snapshot;
            try {
                snapshot = new ArrayList<>(self.getRecipes());
            } catch (Throwable ignored) {
                return;
            }
            rr$buildRecipeIndex(self, snapshot, gen);
        });
    }

    @Unique
    private static void rr$buildRecipeIndex(RecipeManager owner, List<RecipeHolder<?>> recipes, long gen) {
        RecipeHolder<?>[] table = new RecipeHolder<?>[recipes.size()];
        Int2ObjectOpenHashMap<IntArrayList> builder = new Int2ObjectOpenHashMap<>(2048);
        IntOpenHashSet itemIds = new IntOpenHashSet(16);

        for (int idx = 0; idx < recipes.size(); idx++) {
            if (RecipeGenTracker.currentGeneration() != gen) {
                return;
            }
            RecipeHolder<?> holder = recipes.get(idx);
            table[idx] = holder;
            if (holder == null || holder.value() == null) {
                continue;
            }
            itemIds.clear();
            try {
                for (Ingredient ing : holder.value().getIngredients()) {
                    if (ing == null || ing.isEmpty() || ing.isCustom()) {
                        continue;
                    }
                    Ingredient.Value[] values;
                    try {
                        values = ing.getValues();
                    } catch (Throwable ignored) {
                        continue;
                    }
                    if (values == null) {
                        continue;
                    }
                    for (Ingredient.Value v : values) {
                        if (v instanceof Ingredient.ItemValue iv) {
                            ItemStack st = iv.item();
                            if (st != null && !st.isEmpty()) {
                                int id = BuiltInRegistries.ITEM.getId(st.getItem());
                                if (id >= 0) {
                                    itemIds.add(id);
                                }
                            }
                        } else if (v instanceof Ingredient.TagValue tv) {
                            BuiltInRegistries.ITEM.getTag(tv.tag()).ifPresent(tagSet -> {
                                for (Holder<Item> h : tagSet) {
                                    int id = BuiltInRegistries.ITEM.getId(h.value());
                                    if (id >= 0) {
                                        itemIds.add(id);
                                    }
                                }
                            });
                        }
                    }
                }
            } catch (Throwable ignored) {
                continue;
            }
            if (itemIds.isEmpty()) {
                continue;
            }
            IntIterator it = itemIds.iterator();
            while (it.hasNext()) {
                int itemId = it.nextInt();
                IntArrayList list = builder.get(itemId);
                if (list == null) {
                    list = new IntArrayList(4);
                    builder.put(itemId, list);
                }
                list.add(idx);
            }
        }
        if (RecipeGenTracker.currentGeneration() == gen) {
            Int2ObjectOpenHashMap<int[]> frozen = new Int2ObjectOpenHashMap<>(builder.size());
            builder.int2ObjectEntrySet().fastForEach(e -> frozen.put(e.getIntKey(), e.getValue().toIntArray()));
            rr$indexedHolders = table;
            rr$invertedIndex = frozen;
            rr$indexedOwner = owner;
            rr$indexedGen = gen;
            RecipeGenTracker.setIndexedItems(frozen.size());
        }
    }

    @Inject(
        method = "getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;",
        at = @At("HEAD"),
        cancellable = true,
        require = 0
    )
    @SuppressWarnings("unchecked")
    private <I extends RecipeInput, T extends Recipe<I>> void rr$lookupRecentRecipe(
        RecipeType<T> recipeType, I input, Level level, RecipeHolder<T> last, CallbackInfoReturnable<Optional<RecipeHolder<T>>> cir
    ) {
        if (!CommonConfig.fastRecipeCache) {
            return;
        }
        if (recipeType == null || input == null || input.isEmpty() || level == null) {
            return;
        }
        if (last != null && last.value() != null && last.value().matches(input, level)) {
            return;
        }
        long gen = RecipeGenTracker.currentGeneration();
        RecentRecipeRing ring = RR$RING.get();
        if (ring.generation != gen) {
            ring.reset(gen);
        } else {
            for (int i = 0; i < RecentRecipeRing.SLOTS; i++) {
                RecipeHolder<?> candidate = ring.entries[i];
                if (candidate != null && candidate != last && candidate.value() != null && candidate.value().getType() == recipeType) {
                    try {
                        Recipe<I> typed = (Recipe<I>)candidate.value();
                        if (typed.matches(input, level)) {
                            if (i > 0) {
                                ring.entries[i] = ring.entries[0];
                                ring.entries[0] = candidate;
                            }
                            cir.setReturnValue(Optional.of((RecipeHolder<T>)candidate));
                            return;
                        }
                    } catch (ClassCastException ignored) {
                    }
                }
            }
        }

        Int2ObjectOpenHashMap<int[]> index = rr$invertedIndex;
        if (index != null && rr$indexedGen == gen && rr$indexedOwner == (Object)this) {
            RecipeHolder<?>[] holders = rr$indexedHolders;
            int size = input.size();
            int[] best = null;
            int checked = 0;
            for (int i = 0; i < size && checked < 16; i++) {
                ItemStack stack = input.getItem(i);
                if (stack != null && !stack.isEmpty()) {
                    int itemId = BuiltInRegistries.ITEM.getId(stack.getItem());
                    if (itemId >= 0) {
                        checked++;
                        int[] bucket = index.get(itemId);
                        if (bucket != null && bucket.length > 0 && (best == null || bucket.length < best.length)) {
                            best = bucket;
                            if (best.length == 1) {
                                break;
                            }
                        }
                    }
                }
            }
            if (best != null) {
                for (int recipeIdx : best) {
                    if (recipeIdx >= 0 && recipeIdx < holders.length) {
                        RecipeHolder<?> holder = holders[recipeIdx];
                        if (holder != null && holder.value() != null && holder.value().getType() == recipeType) {
                            try {
                                Recipe<I> typed = (Recipe<I>)holder.value();
                                if (typed.matches(input, level)) {
                                    ring.push(holder);
                                    cir.setReturnValue(Optional.of((RecipeHolder<T>)holder));
                                    return;
                                }
                            } catch (ClassCastException ignored) {
                            }
                        }
                    }
                }
            }
        }
    }

    @Inject(
        method = "getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;",
        at = @At("RETURN"),
        require = 0
    )
    private <I extends RecipeInput, T extends Recipe<I>> void rr$storeMatchedRecipe(
        RecipeType<T> recipeType, I input, Level level, RecipeHolder<T> last, CallbackInfoReturnable<Optional<RecipeHolder<T>>> cir
    ) {
        Optional<RecipeHolder<T>> res = cir.getReturnValue();
        if (res == null || res.isEmpty()) {
            return;
        }
        long gen = RecipeGenTracker.currentGeneration();
        RecentRecipeRing ring = RR$RING.get();
        if (ring.generation != gen) {
            ring.reset(gen);
        }
        ring.push(res.get());
    }
}
