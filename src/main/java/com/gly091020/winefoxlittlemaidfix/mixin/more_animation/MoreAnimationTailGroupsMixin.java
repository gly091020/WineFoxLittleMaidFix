package com.gly091020.winefoxlittlemaidfix.mixin.more_animation;

import com.github.JumDa5he.moreanimation.client.TailGroups;
import com.github.JumDa5he.moreanimation.client.TailGroups.Node;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;
import java.util.Map;

/** 放宽 more_animation 的尾巴识别：祖先名是 tail/body_tail 的骨骼也算尾巴。 */
@Mixin(value = TailGroups.class, remap = false)
public class MoreAnimationTailGroupsMixin {
    @Inject(method = "tail", at = @At("HEAD"), cancellable = true, remap = false)
    private static void winefox$relaxTail(String name, Map<String, Node> nodes, CallbackInfoReturnable<Boolean> cir) {
        Node node = nodes.get(name);
        int guard = 0;
        while (node != null && guard++ < 64) {
            Node parent = nodes.get(node.parent());
            if (parent == null) {
                return;
            }
            if (parent.name() != null && parent.name().toLowerCase(Locale.ROOT).matches("(?:tail|body_tail)[0-9]*")) {
                cir.setReturnValue(true);
                return;
            }
            node = parent;
        }
    }
}
