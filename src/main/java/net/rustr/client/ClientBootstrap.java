package net.rustr.client;

import net.rustr.ModCommands;
import net.rustr.engine.IngredientCacheTrimmer;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

public final class ClientBootstrap {
    private ClientBootstrap() {
    }

    public static void register(ModContainer container) {
        IngredientCacheTrimmer.setClientHooks(ClientBootstrap::getClientRecipeManager, ClientBootstrap::runOnClientThread);
        container.registerExtensionPoint(
            IConfigScreenFactory.class,
            (modContainer, parent) -> new ConfigurationScreen(modContainer, parent, ClientConfigScreenFilter.INSTANCE)
        );
        NeoForge.EVENT_BUS.addListener(ClientBootstrap::onRegisterClientCommands);
    }

    private static RecipeManager getClientRecipeManager() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null ? mc.level.getRecipeManager() : null;
    }

    private static void runOnClientThread(Runnable task) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) {
                return;
            }
            if (mc.isSameThread()) {
                task.run();
            } else {
                mc.execute(task);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void onClientConfigReloaded(boolean rebuildChunks) {
        WorldOptState.clearTransientCaches();
        if (!rebuildChunks) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> {
                    if (mc.level != null && mc.levelRenderer != null) {
                        mc.levelRenderer.allChanged();
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        ModCommands.registerClient(event.getDispatcher(), () -> onClientConfigReloaded(true));
    }
}
