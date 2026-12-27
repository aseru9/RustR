package net.rustr.mixin.startup;

import java.util.List;
import net.rustr.ClientConfig;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.RecipeBookCategories;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientRecipeBook.class)
public abstract class LazyRecipeBookMixin {
    @Shadow
    public abstract void setupCollections(Iterable<RecipeHolder<?>> recipes, RegistryAccess registryAccess);

    @Unique
    private Iterable<RecipeHolder<?>> rr$pendingRecipes;
    @Unique
    private RegistryAccess rr$pendingAccess;
    @Unique
    private boolean rr$materializing;

    @Inject(method = "setupCollections", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$deferRecipeBookSetup(Iterable<RecipeHolder<?>> recipes, RegistryAccess registryAccess, CallbackInfo ci) {
        if (this.rr$materializing || recipes == null || registryAccess == null) {
            return;
        }
        if (!ClientConfig.lazyRecipeBook) {
            return;
        }
        this.rr$pendingRecipes = recipes;
        this.rr$pendingAccess = registryAccess;
        ci.cancel();
    }

    @Inject(method = "getCollections", at = @At("HEAD"), require = 0)
    private void rr$materializeOnGetCollections(CallbackInfoReturnable<List<RecipeCollection>> cir) {
        rr$materializeIfNeeded();
    }

    @Inject(method = "getCollection", at = @At("HEAD"), require = 0)
    private void rr$materializeOnGetCategory(RecipeBookCategories category, CallbackInfoReturnable<List<RecipeCollection>> cir) {
        rr$materializeIfNeeded();
    }

    @Unique
    private void rr$materializeIfNeeded() {
        Iterable<RecipeHolder<?>> recipes = this.rr$pendingRecipes;
        RegistryAccess access = this.rr$pendingAccess;
        if (recipes != null && access != null) {
            this.rr$pendingRecipes = null;
            this.rr$pendingAccess = null;
            this.rr$materializing = true;
            try {
                this.setupCollections(recipes, access);
            } finally {
                this.rr$materializing = false;
            }
        }
    }
}
