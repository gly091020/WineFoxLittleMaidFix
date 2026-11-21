package com.gly091020.winefoxlittlemaidfix.client;

import com.github.tartaricacid.touhoulittlemaid.client.entity.GeckoMaidEntity;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.GeoLayerRenderer;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.IGeoEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Mob;

/** 模型渲染完成后的泪痕层，避免画在模型前面导致穿透/遮挡问题 */
public class ConvertedTearLayer extends GeoLayerRenderer<Mob, IGeoEntityRenderer<Mob>> {
    public ConvertedTearLayer(IGeoEntityRenderer<Mob> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int light, Mob entity,
                       float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!(entity instanceof EntityMaid maid)) {
            return;
        }
        GeckoMaidEntity<?> gecko = entity.getData(GeckoMaidEntity.TYPE);
        if (gecko == null) {
            return;
        }
        ConvertedTears.draw(maid, gecko.getCurrentModel(), poseStack, buffers, light);
    }

    @Override
    public GeoLayerRenderer<Mob, IGeoEntityRenderer<Mob>> copy(IGeoEntityRenderer<Mob> renderer) {
        return new ConvertedTearLayer(renderer);
    }
}
