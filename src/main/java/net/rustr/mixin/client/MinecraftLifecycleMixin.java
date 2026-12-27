package net.rustr.mixin.client;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;
import net.rustr.client.ClientColdChunkSweeper;
import net.rustr.engine.AdaptiveFpsMonitor;
import net.rustr.engine.HardwareProfile;
import net.rustr.engine.MemoryGuardian;
import net.rustr.engine.ModpackBootCache;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftLifecycleMixin {
    @Shadow
    @Nullable
    public Screen screen;
    @Shadow
    @Nullable
    public ClientLevel level;
    @Shadow
    @Nullable
    public LocalPlayer player;
    @Shadow
    @Nullable
    public Entity crosshairPickEntity;
    @Shadow
    @Nullable
    public HitResult hitResult;
    @Shadow
    @Nullable
    public Entity cameraEntity;
    @Unique
    private static volatile boolean rr$postLoadTrimmed = false;
    @Unique
    private boolean rr$wasInWorld = false;
    @Unique
    private double rr$lastPlayerX = Double.NaN;
    @Unique
    private double rr$lastPlayerZ = Double.NaN;

    @Inject(method = "runTick", at = @At("HEAD"), require = 0)
    private void rr$sampleFrameTime(boolean renderLevel, CallbackInfo ci) {
        if (renderLevel && this.level != null) {
            Minecraft mc = (Minecraft)(Object)this;
            if (mc.gameRenderer != null) {
                Camera cam = mc.gameRenderer.getMainCamera();
                if (cam != null) {
                    Vec3 p = cam.getPosition();
                    WorldOptState.updateCamera(p.x, p.y, p.z);
                }
            }
            if (this.screen == null) {
                AdaptiveFpsMonitor.sampleFrame();
            }
        } else {
            WorldOptState.clearCamera();
        }
    }

    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void rr$onClientTick(CallbackInfo ci) {
        if (this.level == null) {
            this.rr$lastPlayerX = Double.NaN;
            this.rr$lastPlayerZ = Double.NaN;
            return;
        }
        LocalPlayer p = this.player;
        if (p != null) {
            double px = p.getX();
            double pz = p.getZ();
            if (!Double.isNaN(this.rr$lastPlayerX)) {
                double dx = px - this.rr$lastPlayerX;
                double dz = pz - this.rr$lastPlayerZ;
                if (dx * dx + dz * dz > 16384.0) {
                    MemoryGuardian.markWorldEntered();
                }
            }
            this.rr$lastPlayerX = px;
            this.rr$lastPlayerZ = pz;
        }
        ClientColdChunkSweeper.onClientTick(this.level);
    }

    @Inject(method = "setLevel", at = @At("RETURN"), require = 0)
    private void rr$onSetLevel(ClientLevel newLevel, ReceivingLevelScreen.Reason reason, CallbackInfo ci) {
        WorldOptState.clearTransientCaches();
        ClientColdChunkSweeper.reset();
        this.rr$lastPlayerX = Double.NaN;
        this.rr$lastPlayerZ = Double.NaN;
        if (newLevel != null) {
            this.rr$wasInWorld = true;
            MemoryGuardian.markWorldEntered();
        }
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("RETURN"), require = 0)
    private void rr$onDisconnect(Screen screenArg, boolean keepResourcePacks, CallbackInfo ci) {
        rr$cleanupDetachedClientState();
    }

    @Inject(method = "clearClientLevel", at = @At("RETURN"), require = 0)
    private void rr$onClearClientLevel(Screen screenArg, CallbackInfo ci) {
        rr$cleanupDetachedClientState();
    }

    @Inject(method = "setScreen", at = @At("HEAD"), require = 0)
    private void rr$onSetScreen(Screen newScreen, CallbackInfo ci) {
        if (this.level == null) {
            rr$postLoadTrimmed = false;
            return;
        }
        if (newScreen == null && !rr$postLoadTrimmed && this.screen != null) {
            rr$postLoadTrimmed = true;
            CompletableFuture.delayedExecutor(15000L, TimeUnit.MILLISECONDS).execute(() -> {
                try {
                    if (this.level != null) {
                        net.rustr.engine.IngredientCacheTrimmer.trimActiveRecipes(true);
                        net.rustr.engine.ModelMemoryPool.clearTransientPools();
                        ModpackBootCache.flushAsync();
                        MemoryGuardian.trimMemory("Post World Join Cleanup", false);
                        if (net.rustr.CommonConfig.adaptiveMemoryTrim) {
                            Runtime rt = Runtime.getRuntime();
                            long usedBytes = rt.totalMemory() - rt.freeMemory();
                            net.rustr.engine.G1HeapUncommitter.applyAdaptiveSoftMax(usedBytes);
                        }
                        MemoryGuardian.trimOsMemoryIfSafe(false);
                    }
                } catch (Throwable ignored) {
                }
            });
        }
        if (newScreen instanceof PauseScreen && MemoryGuardian.currentHeapRatio() >= HardwareProfile.pauseTrimRatio()) {
            CompletableFuture.runAsync(() -> {
                try {
                    MemoryGuardian.trimMemory("Pause Screen Relief", false);
                } catch (Throwable ignored) {
                }
            });
        }
    }

    @Unique
    private void rr$cleanupDetachedClientState() {
        AdaptiveFpsMonitor.reset();
        ClientColdChunkSweeper.reset();
        WorldOptState.clearCamera();
        WorldOptState.clearTransientCaches();
        this.rr$lastPlayerX = Double.NaN;
        this.rr$lastPlayerZ = Double.NaN;
        boolean exitedWorld = this.rr$wasInWorld;
        this.rr$wasInWorld = false;
        if (this.level == null) {
            this.crosshairPickEntity = null;
            this.hitResult = null;
            this.cameraEntity = null;
            rr$postLoadTrimmed = false;
            if (exitedWorld) {
                net.rustr.engine.G1HeapUncommitter.resetSoftMax();
                CompletableFuture.runAsync(() -> MemoryGuardian.trimMemory("World Exit Cleanup", true));
                CompletableFuture.delayedExecutor(2000L, TimeUnit.MILLISECONDS).execute(() -> {
                    if (this.level == null) {
                        MemoryGuardian.trimOsMemoryIfSafe(true);
                    }
                });
            }
        }
    }
}
