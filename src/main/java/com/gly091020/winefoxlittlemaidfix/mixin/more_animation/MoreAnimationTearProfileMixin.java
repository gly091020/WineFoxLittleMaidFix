package com.gly091020.winefoxlittlemaidfix.mixin.more_animation;

import com.github.JumDa5he.moreanimation.client.tears.TearProfile;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.gly091020.winefoxlittlemaidfix.compat.ConvertedTearFallback;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 转换模型没有眼睛骨骼，more_animation 原本会判定“不支持流泪”；
 * 这里补一份按正脸比例推出来的泪痕资料，让它的泪痕渲染直接复用。
 */
@Mixin(value = TearProfile.class, remap = false)
public class MoreAnimationTearProfileMixin {
    private static final java.util.Set<Object> LOGGED = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    @Inject(method = "gecko", at = @At("HEAD"), cancellable = true, remap = false)
    private static void winefox$convertedTears(AnimatedGeoModel model, CallbackInfoReturnable<TearProfile> cir) {
        TearProfile profile = ConvertedTearFallback.profile(model);
        if (profile != null) {
            if (LOGGED.add(model.geoModel())) {
                com.gly091020.winefoxlittlemaidfix.WineFoxLittleMaidFix.LOGGER.info(
                        "[tears] profile={} head={} points={} width={}", profile.id(), profile.head(),
                        profile.points(), profile.width());
            }
            cir.setReturnValue(profile);
        }
    }
}
