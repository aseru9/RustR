package net.rustr.mixin.server;

import net.rustr.CommonConfig;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Connection.class)
public abstract class NettyFlushCoalesceMixin {
    @ModifyVariable(method = "doSendPacket", at = @At("HEAD"), argsOnly = true, require = 0)
    private boolean rr$coalesceFlush(boolean flush, Packet<?> packet, PacketSendListener listener) {
        if (!flush || !CommonConfig.compressionBufferReuse) {
            return flush;
        }
        Connection self = (Connection)(Object)this;
        if (self.isMemoryConnection() && self.isConnected() && self.getPacketListener() instanceof ServerGamePacketListenerImpl) {
            return false;
        }
        return true;
    }
}
