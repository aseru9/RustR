package net.rustr.mixin.memory;

import java.util.List;
import java.util.Map;
import net.rustr.engine.ModelMemoryPool;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.RenderTypeGroup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SimpleBakedModel.class, priority = 1500)
public abstract class SimpleBakedModelCompactMixin {
    @Shadow
    @Final
    @Mutable
    protected List<BakedQuad> unculledFaces;
    @Shadow
    @Final
    @Mutable
    protected Map<Direction, List<BakedQuad>> culledFaces;
    @Shadow
    @Final
    @Mutable
    protected ItemTransforms transforms;
    @Shadow
    @Final
    @Mutable
    protected ChunkRenderTypeSet blockRenderTypes;
    @Shadow
    @Final
    @Mutable
    protected List<RenderType> itemRenderTypes;
    @Shadow
    @Final
    @Mutable
    protected List<RenderType> fabulousItemRenderTypes;

    @Inject(
        method = "<init>(Ljava/util/List;Ljava/util/Map;ZZZLnet/minecraft/client/renderer/texture/TextureAtlasSprite;Lnet/minecraft/client/renderer/block/model/ItemTransforms;Lnet/minecraft/client/renderer/block/model/ItemOverrides;Lnet/neoforged/neoforge/client/RenderTypeGroup;)V",
        at = @At("RETURN"),
        require = 0
    )
    private void rr$compactModel(
        List<BakedQuad> unculledFacesArg,
        Map<Direction, List<BakedQuad>> culledFacesArg,
        boolean hasAmbientOcclusion,
        boolean usesBlockLight,
        boolean isGui3d,
        TextureAtlasSprite particleIcon,
        ItemTransforms transformsArg,
        ItemOverrides overrides,
        RenderTypeGroup renderTypes,
        CallbackInfo ci
    ) {
        this.unculledFaces = ModelMemoryPool.compactList(this.unculledFaces);
        this.culledFaces = ModelMemoryPool.compactCulledFaces(this.culledFaces);
        this.transforms = ModelMemoryPool.internTransforms(this.transforms);
        if (renderTypes != null && !renderTypes.isEmpty()) {
            this.blockRenderTypes = ModelMemoryPool.internBlockRenderTypes(this.blockRenderTypes, renderTypes);
            this.itemRenderTypes = ModelMemoryPool.internItemRenderTypes(this.itemRenderTypes, renderTypes.entity());
            this.fabulousItemRenderTypes = ModelMemoryPool.internItemRenderTypes(this.fabulousItemRenderTypes, renderTypes.entityFabulous());
        }
    }
}
