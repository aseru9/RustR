package net.rustr.mixin.startup;

import net.rustr.CommonConfig;
import net.rustr.engine.AdaptiveFpsMonitor;
import net.rustr.engine.HardwareProfile;
import net.rustr.engine.MemoryGuardian;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
public abstract class SingleplayerChunkStreamMixin {
    @Shadow
    @Final
    private boolean memoryConnection;
    @Shadow
    private float desiredChunksPerTick;
    @Shadow
    private int maxUnacknowledgedBatches;

    @Inject(method = "sendNextChunks", at = @At("HEAD"), require = 0)
    private void rr$boostLocalChunkStream(ServerPlayer player, CallbackInfo ci) {
        if (!this.memoryConnection || !CommonConfig.singleplayerChunkStreamBoost) {
            return;
        }
        boolean joining = MemoryGuardian.isInWorldJoinGraceWindow();
        if (!joining && AdaptiveFpsMonitor.isLowFps()) {
            return;
        }
        boolean lowEnd = HardwareProfile.getTier() == HardwareProfile.Tier.LOW_END;
        float minRate = joining ? (lowEnd ? 14.0F : 32.0F) : (lowEnd ? 6.0F : 12.0F);
        int minBatches = joining ? (lowEnd ? 2 : 4) : 2;
        if (this.desiredChunksPerTick < minRate) {
            this.desiredChunksPerTick = minRate;
        }
        if (this.maxUnacknowledgedBatches < minBatches) {
            this.maxUnacknowledgedBatches = minBatches;
        }
    }
}
