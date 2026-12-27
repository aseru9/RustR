package net.rustr.mixin.client;

import com.mojang.blaze3d.audio.Listener;
import net.rustr.ClientConfig;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
public abstract class InaudibleSoundSkipMixin {
    @Shadow
    @Final
    private Listener listener;

    @Inject(
        method = "play",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/resources/sounds/SoundInstance;resolve(Lnet/minecraft/client/sounds/SoundManager;)Lnet/minecraft/client/sounds/WeighedSoundEvents;",
            shift = At.Shift.AFTER
        ),
        cancellable = true,
        require = 0
    )
    private void rr$skipOutOfRangeLinearSound(SoundInstance sound, CallbackInfo ci) {
        if (!ClientConfig.inaudibleSoundSkip || sound == null || sound.getSound() == null || sound.isRelative() || sound.isLooping()) {
            return;
        }
        if (sound.getAttenuation() != SoundInstance.Attenuation.LINEAR) {
            return;
        }
        SoundSource source = sound.getSource();
        if (source == SoundSource.MASTER || source == SoundSource.MUSIC || source == SoundSource.RECORDS || source == SoundSource.WEATHER) {
            return;
        }
        float vol;
        try {
            vol = sound.getVolume();
        } catch (Throwable ignored) {
            return;
        }
        if (vol <= 0.0F) {
            ci.cancel();
            return;
        }
        Vec3 pos = this.listener.getTransform().position();
        double maxDist = Math.max(16.0, vol * 16.0) + 4.0;
        double dx = sound.getX() - pos.x;
        double dy = sound.getY() - pos.y;
        double dz = sound.getZ() - pos.z;
        if (dx * dx + dy * dy + dz * dz > maxDist * maxDist) {
            ci.cancel();
        }
    }
}
