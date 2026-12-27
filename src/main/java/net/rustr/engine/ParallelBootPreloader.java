package net.rustr.engine;

import java.util.concurrent.atomic.AtomicBoolean;
import net.rustr.CommonConfig;
import net.neoforged.fml.loading.FMLEnvironment;

public final class ParallelBootPreloader {
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final String[] COMMON_CLASSES = new String[]{
        "net.minecraft.world.level.chunk.LevelChunk",
        "net.minecraft.world.level.chunk.LevelChunkSection",
        "net.minecraft.world.level.chunk.PalettedContainer",
        "net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator",
        "net.minecraft.world.level.levelgen.DensityFunctions",
        "net.minecraft.world.item.crafting.RecipeManager",
        "net.minecraft.server.level.ChunkMap",
        "net.minecraft.server.level.ServerLevel"
    };
    private static final String[] CLIENT_CLASSES = new String[]{
        "net.minecraft.client.renderer.LevelRenderer",
        "net.minecraft.client.renderer.GameRenderer",
        "net.minecraft.client.renderer.entity.EntityRenderDispatcher",
        "net.minecraft.client.renderer.block.BlockRenderDispatcher",
        "net.minecraft.client.resources.model.ModelManager",
        "net.minecraft.client.multiplayer.ClientPacketListener"
    };

    private ParallelBootPreloader() {
    }

    public static void startIfEnabled() {
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        if (!CommonConfig.parallelBootPreload) {
            return;
        }
        if (Runtime.getRuntime().availableProcessors() <= 2) {
            return;
        }
        Thread worker = new Thread(() -> {
            ClassLoader cl = ParallelBootPreloader.class.getClassLoader();
            preload(cl, COMMON_CLASSES);
            if (FMLEnvironment.dist.isClient()) {
                preload(cl, CLIENT_CLASSES);
            }
        }, "RustR-BootPreloader");
        worker.setDaemon(true);
        worker.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        worker.start();
    }

    private static void preload(ClassLoader cl, String[] names) {
        for (String name : names) {
            try {
                Class.forName(name, false, cl);
            } catch (Throwable ignored) {
            }
        }
    }
}
