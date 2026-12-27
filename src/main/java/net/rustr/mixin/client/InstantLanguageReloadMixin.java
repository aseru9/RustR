package net.rustr.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.concurrent.CompletableFuture;
import net.rustr.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LanguageSelectScreen.class)
public abstract class InstantLanguageReloadMixin {
    @WrapOperation(
        method = "onDone",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;reloadResourcePacks()Ljava/util/concurrent/CompletableFuture;"),
        require = 0
    )
    private CompletableFuture<Void> rr$fastLanguageReload(Minecraft mc, Operation<CompletableFuture<Void>> original) {
        if (ClientConfig.instantLanguageReload && mc != null && mc.getLanguageManager() != null && mc.getResourceManager() != null) {
            try {
                mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
                mc.updateTitle();
                mc.getNarrator().checkStatus(true);
                return CompletableFuture.completedFuture(null);
            } catch (Throwable ignored) {
            }
        }
        return original.call(mc);
    }
}
