package net.rustr.mixin.client;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Optional;
import net.rustr.ClientConfig;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerNameResolver.class)
public abstract class FastIpPingMixin {
    @Inject(method = "resolveAddress", at = @At("HEAD"), cancellable = true, require = 0)
    private void rr$resolveLiteralIpv4WithoutDns(ServerAddress address, CallbackInfoReturnable<Optional<ResolvedServerAddress>> cir) {
        if (address == null || !ClientConfig.fastIpPing) {
            return;
        }
        byte[] ipv4 = rr$parseIpv4Literal(address.getHost());
        if (ipv4 != null) {
            try {
                InetAddress inet = InetAddress.getByAddress(address.getHost(), ipv4);
                cir.setReturnValue(Optional.of(ResolvedServerAddress.from(new InetSocketAddress(inet, address.getPort()))));
            } catch (Throwable ignored) {
            }
        }
    }

    @Unique
    private static byte[] rr$parseIpv4Literal(String host) {
        if (host == null || host.length() < 7 || host.length() > 15) {
            return null;
        }
        byte[] out = new byte[4];
        int part = 0;
        int val = 0;
        int digits = 0;
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c >= '0' && c <= '9') {
                val = val * 10 + (c - '0');
                if (val > 255) {
                    return null;
                }
                digits++;
            } else if (c == '.') {
                if (digits == 0 || part >= 3) {
                    return null;
                }
                out[part++] = (byte)val;
                val = 0;
                digits = 0;
            } else {
                return null;
            }
        }
        if (digits == 0 || part != 3) {
            return null;
        }
        out[3] = (byte)val;
        return out;
    }
}
