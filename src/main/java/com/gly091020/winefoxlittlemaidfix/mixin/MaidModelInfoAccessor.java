package com.gly091020.winefoxlittlemaidfix.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.resource.pojo.MaidModelInfo;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(MaidModelInfo.class)
public interface MaidModelInfoAccessor {
    @Accessor
    void setIsGeckoModel(boolean v);

    @Accessor
    void setAnimation(List<ResourceLocation> animation);
}
