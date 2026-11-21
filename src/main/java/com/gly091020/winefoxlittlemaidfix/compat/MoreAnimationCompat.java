package com.gly091020.winefoxlittlemaidfix.compat;

import com.github.JumDa5he.moreanimation.compat.animation.MaidAnimationData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.entity.Mob;

/**
 * 只有 more_animation 加载时才允许加载本类，避免没装时 NoClassDefFoundError
 */
public final class MoreAnimationCompat {
    private MoreAnimationCompat() {
    }

    public static String activeAction(Mob entity) {
        return entity instanceof EntityMaid maid ? MaidAnimationData.activeAction(maid) : "";
    }
}
