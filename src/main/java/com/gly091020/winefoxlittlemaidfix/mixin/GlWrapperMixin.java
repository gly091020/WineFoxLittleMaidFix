package com.gly091020.winefoxlittlemaidfix.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.animation.script.GlWrapper;
import com.gly091020.winefoxlittlemaidfix.client.GeckoGlState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 旧渲染器在模型空间里做了 {@code scale(-1, -1, 1)}，所以旧动画调用 {@link GlWrapper}
 * 的平移/旋转在 Gecko 空间里是共轭关系：
 * <ul>
 *     <li>{@code translate(x, y, z)} → {@code translate(-x, -y, z)}</li>
 *     <li>{@code rotate(angle, x, y, z)} → {@code rotate(angle, -x, -y, z)}</li>
 *     <li>{@code scale} 不变</li>
 * </ul>
 * 只在 {@link GeckoGlState} 打开时（也就是旧动画桥正在运行）才转换，旧渲染路径不受影响。
 */
@Mixin(GlWrapper.class)
public class GlWrapperMixin {
    @Shadow
    private static PoseStack poseStack;

    @Inject(method = "translate", at = @At("HEAD"), cancellable = true)
    private static void winefox$translate(double x, double y, double z, CallbackInfo ci) {
        if (GeckoGlState.isGecko() && poseStack != null) {
            poseStack.translate(-x, -y, z);
            ci.cancel();
        }
    }

    @Inject(method = "rotate", at = @At("HEAD"), cancellable = true)
    private static void winefox$rotate(double angle, double x, double y, double z, CallbackInfo ci) {
        if (GeckoGlState.isGecko() && poseStack != null) {
            Vector3f axis = new Vector3f(sign(x), sign(y), sign(z));
            poseStack.mulPose(new Quaternionf().rotateAxis((float) angle * Mth.DEG_TO_RAD, axis));
            ci.cancel();
        }
    }

    private static float sign(double value) {
        if (value >= 1.0E-5) {
            return 1.0F;
        } else if (value <= -1.0E-5) {
            return -1.0F;
        }
        return 0.0F;
    }
}
