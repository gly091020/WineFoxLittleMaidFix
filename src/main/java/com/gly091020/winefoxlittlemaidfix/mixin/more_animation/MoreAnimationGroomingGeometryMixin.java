package com.gly091020.winefoxlittlemaidfix.mixin.more_animation;

import com.github.JumDa5he.moreanimation.groom.GroomingGeometry;
import com.github.JumDa5he.moreanimation.groom.GroomingGeometry.Bone;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.gly091020.winefoxlittlemaidfix.util.ConvertedMaidModels;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 转换模型的 head 整棵子树都当头发，供梳毛识别。 */
@Mixin(value = GroomingGeometry.class, remap = false)
public abstract class MoreAnimationGroomingGeometryMixin {
    @Unique
    private static boolean winefox$converted;

    @Inject(method = "apply", at = @At("HEAD"), remap = false)
    private static void winefox$begin(EntityMaid maid, Object key, Map<String, ?> bones, PoseStack root, CallbackInfo ci) {
        winefox$converted = maid != null && maid.getModelId() != null && ConvertedMaidModels.contains(maid.getModelId());
    }

    @Inject(method = "apply", at = @At("RETURN"), remap = false)
    private static void winefox$end(EntityMaid maid, Object key, Map<String, ?> bones, PoseStack root, CallbackInfo ci) {
        winefox$converted = false;
    }

    @Inject(method = "hair", at = @At("HEAD"), cancellable = true, remap = false)
    private static void winefox$headAsHair(Bone bone, Map<String, Bone> bones, CallbackInfoReturnable<Bone> cir) {
        if (!winefox$converted) {
            return;
        }
        Bone head = winefox$head(bones);
        if (head == null) {
            return;
        }
        if (bone.name().equals(head.name())) {
            cir.setReturnValue(head);
            return;
        }
        Set<String> seen = new HashSet<>();
        Bone cur = bone;
        Bone child = bone;
        while (cur != null && seen.add(cur.name())) {
            if (cur == head) {
                cir.setReturnValue(child);
                return;
            }
            child = cur;
            cur = bones.get(cur.parent());
        }
    }

    @Unique
    private static Bone winefox$head(Map<String, Bone> bones) {
        Bone exact = null;
        for (Bone b : bones.values()) {
            if (!b.name().equals("head")) {
                continue;
            }
            if (!b.cubes().isEmpty()) {
                return b;
            }
            if (exact == null) {
                exact = b;
            }
        }
        if (exact != null) {
            return exact;
        }
        Bone named = null;
        for (Bone b : bones.values()) {
            String n = winefox$normal(b.name());
            if (!n.equals("head") && !n.equals("mhead") && !n.equals("allhead")) {
                continue;
            }
            if (!b.cubes().isEmpty()) {
                return b;
            }
            if (named == null) {
                named = b;
            }
        }
        return named;
    }

    @Unique
    private static String winefox$normal(String n) {
        return n == null ? "" : n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
