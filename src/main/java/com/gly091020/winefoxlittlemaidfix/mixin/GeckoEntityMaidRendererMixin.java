package com.gly091020.winefoxlittlemaidfix.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.animation.script.GlWrapper;
import com.github.tartaricacid.touhoulittlemaid.client.renderer.entity.GeckoEntityMaidRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.GeoReplacedEntityRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntityRenderer;
import com.gly091020.winefoxlittlemaidfix.client.ConvertedTearLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 给 Gecko 女仆渲染器补上 {@link GlWrapper} 的 PoseStack。
 *
 * <p>旧动画（坐下、骑乘、扫帚）会直接调 GlWrapper 改全局姿态，旧渲染路径里由
 * {@code EntityMaidRenderer} 设置；Gecko 路径没有，导致 NPE 和动画失效。
 *
 * <p>手持物品 / 头顶物品 / 背包不再用自定义层，改为转换时补
 * {@code LeftHandLocator} / {@code RightHandLocator} / {@code Head} / {@code BackpackLocator}
 * 锚点，直接复用 TLM 原生的 Gecko 层。
 */
@Mixin(GeckoEntityMaidRenderer.class)
public class GeckoEntityMaidRendererMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void winefox$addTearLayer(EntityRendererProvider.Context context, CallbackInfo ci) {
        ((GeoReplacedEntityRenderer) (Object) this).addLayer(
                new ConvertedTearLayer((IGeoEntityRenderer<Mob>) (Object) this));
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/Mob;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"))
    private void winefox$setGlWrapperStack(Mob entity, float entityYaw, float partialTick, PoseStack poseStack,
                                           MultiBufferSource bufferSource, int packedLight, CallbackInfo ci) {
        GlWrapper.setPoseStack(poseStack);
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/Mob;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN"))
    private void winefox$clearGlWrapperStack(Mob entity, float entityYaw, float partialTick, PoseStack poseStack,
                                             MultiBufferSource bufferSource, int packedLight, CallbackInfo ci) {
        GlWrapper.clearPoseStack();
    }
}
