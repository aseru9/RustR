package net.rustr;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.rustr.client.ClientBootstrap;
import net.rustr.engine.ColdSectionPool;
import net.rustr.engine.G1HeapUncommitter;
import net.rustr.engine.HardwareProfile;
import net.rustr.engine.IngredientCacheTrimmer;
import net.rustr.engine.MemoryGuardian;
import net.rustr.engine.ModpackBootCache;
import net.rustr.engine.ParallelBootPreloader;
import net.rustr.engine.WorldOptState;
import net.rustr.nativecore.RustBridge;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod("rustr")
public final class RustR {
    public static final String MOD_ID = "rustr";
    public static final String VERSION = "1.0.0";
    private static final Logger LOGGER = LoggerFactory.getLogger("RustR");
    private static volatile MinecraftServer activeServer;

    public RustR(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, CommonConfig.SPEC);
        if (FMLEnvironment.dist.isClient()) {
            container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
            ClientBootstrap.register(container);
        }
        modBus.addListener(this::onConfigLoad);
        modBus.addListener(this::onConfigReload);

        try {
            RustBridge.setPreferredBaseDir(FMLPaths.GAMEDIR.get());
        } catch (Throwable ignored) {
        }
        RustBridge.bootstrap();
        HardwareProfile.detect();
        ModpackBootCache.initialize();
        MemoryGuardian.start();
        ParallelBootPreloader.startIfEnabled();

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);
        NeoForge.EVENT_BUS.addListener(this::onServerTickPost);

        LOGGER.info("[RustR] Initialized v{} ({})", VERSION, RustBridge.getBackendStatus());
    }

    public static MinecraftServer getActiveServer() {
        return activeServer;
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == CommonConfig.SPEC) {
            CommonConfig.bake();
            MemoryGuardian.onCommonConfigLoaded();
        } else if (FMLEnvironment.dist.isClient() && event.getConfig().getSpec() == ClientConfig.SPEC) {
            ClientConfig.bake();
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == CommonConfig.SPEC) {
            CommonConfig.bake();
            MemoryGuardian.onCommonConfigLoaded();
        } else if (FMLEnvironment.dist.isClient() && event.getConfig().getSpec() == ClientConfig.SPEC) {
            boolean prevLeaf = ClientConfig.hiddenLeafCulling;
            ClientConfig.bake();
            ClientBootstrap.onClientConfigReloaded(prevLeaf != ClientConfig.hiddenLeafCulling);
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        ModCommands.registerServer(event.getDispatcher());
    }

    private void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        activeServer = server;
        MemoryGuardian.markServerStopping(false);
        MemoryGuardian.markWorldEntered();

        if (CommonConfig.clampSpawnChunkRadius) {
            try {
                GameRules.IntegerValue rule = server.getGameRules().getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS);
                if (rule.get() > 1) {
                    rule.set(1, server);
                }
            } catch (Throwable ignored) {
            }
        }

        if (server.isDedicatedServer()) {
            CompletableFuture.delayedExecutor(15000L, TimeUnit.MILLISECONDS).execute(() -> {
                try {
                    if (activeServer == server) {
                        IngredientCacheTrimmer.trimActiveRecipes(true);
                        MemoryGuardian.trimMemory("Dedicated Server Post-Start", false);
                        if (CommonConfig.adaptiveMemoryTrim) {
                            Runtime rt = Runtime.getRuntime();
                            long usedBytes = rt.totalMemory() - rt.freeMemory();
                            G1HeapUncommitter.applyAdaptiveSoftMax(usedBytes);
                        }
                        MemoryGuardian.trimOsMemoryIfSafe(false);
                    }
                } catch (Throwable ignored) {
                }
            });
        }
    }

    private void onServerStopping(ServerStoppingEvent event) {
        MemoryGuardian.markServerStopping(true);
    }

    private void onServerStopped(ServerStoppedEvent event) {
        activeServer = null;
        WorldOptState.resetServerTickCaches();
        G1HeapUncommitter.resetSoftMax();
        ColdSectionPool.clearAll();
        CompletableFuture.runAsync(() -> {
            if (activeServer == null) {
                MemoryGuardian.trimMemory("Server Stopped", true);
                MemoryGuardian.markServerStopping(false);
            }
        });
    }

    private void onServerTickPost(ServerTickEvent.Post event) {
        WorldOptState.onServerTick(event.getServer().getTickCount());
        ColdSectionPool.onServerTick(event);
    }
}
