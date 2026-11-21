package com.gly091020.winefoxlittlemaidfix.client;

import com.github.JumDa5he.moreanimation.client.tears.LocalTears;
import com.github.JumDa5he.moreanimation.client.tears.TearProfile;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.util.RenderUtils;
import com.gly091020.winefoxlittlemaidfix.WineFoxLittleMaidFix;
import com.gly091020.winefoxlittlemaidfix.compat.CompatMods;
import com.gly091020.winefoxlittlemaidfix.compat.ConvertedTearFallback;
import com.gly091020.winefoxlittlemaidfix.util.ConvertedMaidModels;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * 方块模型的纯色泪痕：在 more_animation 的泪痕抓取点直接画两条软边色带，
 * 不依赖它那套基于眼睛骨骼的渲染。
 */
public final class ConvertedTears {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            WineFoxLittleMaidFix.MODID, "textures/effect/tear_streak.png");

    private ConvertedTears() {
    }

    public static void draw(EntityMaid maid, AnimatedGeoModel model, PoseStack rendered,
                            MultiBufferSource buffers, int light) {
        if (!CompatMods.MORE_ANIMATION.isLoaded() || model == null) {
            return;
        }
        if (!ConvertedMaidModels.contains(maid.getModelId()) || !LocalTears.accepts(maid, buffers)) {
            return;
        }
        TearProfile profile = ConvertedTearFallback.profile(model);
        List<AnimatedGeoBone> chain = ConvertedTearFallback.headChain(model);
        if (profile == null || chain.isEmpty()) {
            return;
        }
        PoseStack pose = new PoseStack();
        pose.last().pose().set(rendered.last().pose());
        for (AnimatedGeoBone bone : chain) {
            RenderUtils.prepMatrixForBone(pose, bone);
        }
        AnimatedGeoBone anchor = chain.get(chain.size() - 1);
        pose.translate(anchor.getPivotX() / 16.0F, anchor.getPivotY() / 16.0F, anchor.getPivotZ() / 16.0F);
        Matrix4f matrix = pose.last().pose();
        VertexConsumer vertices = buffers.getBuffer(RenderType.entityTranslucent(TEXTURE));
        float half = profile.width() / 32.0F;
        drawPath(vertices, matrix, profile.left(), half, light);
        drawPath(vertices, matrix, profile.right(), half, light);
    }

    private static void drawPath(VertexConsumer vertices, Matrix4f matrix, List<Vector3f> points,
                                 float half, int light) {
        int count = points.size();
        for (int i = 0; i + 1 < count; i++) {
            Vector3f a = new Vector3f(points.get(i)).div(16.0F);
            Vector3f b = new Vector3f(points.get(i + 1)).div(16.0F);
            float v0 = (float) i / (count - 1);
            float v1 = (float) (i + 1) / (count - 1);
            quad(vertices, matrix, a.x - half, a.y, a.z, a.x + half, b.x - half, b.y, b.z, b.x + half,
                    v0, v1, light);
        }
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix,
                             float ax0, float ay, float az, float ax1,
                             float bx0, float by, float bz, float bx1,
                             float v0, float v1, int light) {
        vertex(vertices, matrix, ax0, ay, az, 0.0F, v0, light);
        vertex(vertices, matrix, ax1, ay, az, 1.0F, v0, light);
        vertex(vertices, matrix, bx1, by, bz, 1.0F, v1, light);
        vertex(vertices, matrix, bx0, by, bz, 0.0F, v1, light);
        // 背面同理，避免朝向判断错误时整条泪痕被剔除
        vertex(vertices, matrix, bx0, by, bz, 0.0F, v1, light);
        vertex(vertices, matrix, bx1, by, bz, 1.0F, v1, light);
        vertex(vertices, matrix, ax1, ay, az, 1.0F, v0, light);
        vertex(vertices, matrix, ax0, ay, az, 0.0F, v0, light);
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix,
                               float x, float y, float z, float u, float v, int light) {
        vertices.addVertex(matrix, x, y, z)
                .setColor(1.0F, 1.0F, 1.0F, 0.9F)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(0.0F, 0.0F, 1.0F);
    }
}
