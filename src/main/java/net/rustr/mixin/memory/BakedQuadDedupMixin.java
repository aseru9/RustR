package net.rustr.mixin.memory;

import net.rustr.engine.ModelMemoryPool;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BakedQuad.class)
public abstract class BakedQuadDedupMixin {
    @Shadow
    @Final
    @Mutable
    protected int[] vertices;

    @Inject(
        method = "<init>([IILnet/minecraft/core/Direction;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;ZZ)V",
        at = @At("RETURN"),
        require = 0
    )
    private void rr$dedupVertices(
        int[] verticesArg, int tintIndex, Direction direction, TextureAtlasSprite sprite, boolean shade, boolean hasAmbientOcclusion, CallbackInfo ci
    ) {
        if (this.vertices != null) {
            this.vertices = ModelMemoryPool.deduplicateVertices(this.vertices);
        }
    }
}
