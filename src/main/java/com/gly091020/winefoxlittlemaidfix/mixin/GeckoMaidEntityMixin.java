package com.gly091020.winefoxlittlemaidfix.mixin;

import com.github.tartaricacid.touhoulittlemaid.api.entity.IMaid;
import com.github.tartaricacid.touhoulittlemaid.client.animation.HardcodedAnimationManger;
import com.github.tartaricacid.touhoulittlemaid.client.entity.GeckoMaidEntity;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.event.predicate.AnimationEvent;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.context.AnimationContext;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.model.provider.data.EntityModelData;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 单人游戏暂停时 {@code GeckoMaidEntity.setCustomAnimations} 会跳过整套动画
 * （{@code !Minecraft.isPaused()} 门禁），旧动画桥也跟着不执行：
 * 坐下/骑乘的 {@code GlWrapper} 平移丢失，女仆就悬在空中。
 *
 * <p>这里在暂停时补跑一次硬编码动画桥，保持住坐姿与整体位移。
 */
@Mixin(GeckoMaidEntity.class)
public abstract class GeckoMaidEntityMixin {
    @Shadow
    @Final
    private IMaid maid;

    @Inject(method = "setCustomAnimations", at = @At("RETURN"))
    private void winefox$animateWhilePaused(AnimationContext<?> context, AnimationEvent<?> event,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (!Minecraft.getInstance().isPaused()) {
            return;
        }
        List<Object> extraData = event.getExtraData();
        if (extraData.size() != 1 || !(extraData.get(0) instanceof EntityModelData data)) {
            return;
        }
        AnimatedGeoModel model = ((GeckoMaidEntity<?>) (Object) this).getCurrentModel();
        if (model == null) {
            return;
        }
        HardcodedAnimationManger.playGeckoMaidAnimation(this.maid, model,
                event.getLimbSwing(), event.getLimbSwingAmount(),
                this.maid.asEntity().tickCount + event.getPartialTick(),
                data.netHeadYaw, data.headPitch);
    }
}
