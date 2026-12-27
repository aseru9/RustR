package net.rustr.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.rustr.ClientConfig;
import net.rustr.client.IrisShadowBridge;
import net.rustr.engine.WorldOptState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HangingSignBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
public abstract class ShaderShadowBlockEntityCullMixin {
    @Unique
    private static final double RR$DECOR_SHADOW_MAX_SQ = 32.0 * 32.0;
    @Unique
    private static final double RR$CHEST_SHADOW_MAX_SQ = 64.0 * 64.0;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private <E extends BlockEntity> void rr$cullDecorativeShadowBlockEntities(
        E blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, CallbackInfo ci
    ) {
        if (blockEntity == null || !ClientConfig.shaderShadowOptimization || !IrisShadowBridge.isInShadowPass()) {
            return;
        }
        if (blockEntity instanceof SignBlockEntity
            || blockEntity instanceof HangingSignBlockEntity
            || blockEntity instanceof SpawnerBlockEntity) {
            ci.cancel();
            return;
        }
        if (!WorldOptState.camValid) {
            return;
        }
        double limitSq;
        if (blockEntity instanceof SkullBlockEntity
            || blockEntity instanceof EnchantingTableBlockEntity
            || blockEntity instanceof LecternBlockEntity
            || blockEntity instanceof DecoratedPotBlockEntity) {
            limitSq = RR$DECOR_SHADOW_MAX_SQ;
        } else if (blockEntity instanceof ChestBlockEntity || blockEntity instanceof EnderChestBlockEntity) {
            limitSq = RR$CHEST_SHADOW_MAX_SQ;
        } else {
            return;
        }
        BlockPos pos = blockEntity.getBlockPos();
        double dx = (pos.getX() + 0.5) - WorldOptState.camX;
        double dy = (pos.getY() + 0.5) - WorldOptState.camY;
        double dz = (pos.getZ() + 0.5) - WorldOptState.camZ;
        if (dx * dx + dy * dy + dz * dz > limitSq) {
            ci.cancel();
        }
    }
}
