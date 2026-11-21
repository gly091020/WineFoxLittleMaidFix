package com.gly091020.winefoxlittlemaidfix.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.api.animation.ICustomAnimation;
import com.github.tartaricacid.touhoulittlemaid.api.entity.IMaid;
import com.github.tartaricacid.touhoulittlemaid.client.animation.CustomJsAnimationManger;
import com.github.tartaricacid.touhoulittlemaid.client.animation.inner.IAnimation;
import com.github.tartaricacid.touhoulittlemaid.client.animation.script.EntityMaidWrapper;
import com.github.tartaricacid.touhoulittlemaid.client.animation.script.ModelRendererWrapper;
import com.github.tartaricacid.touhoulittlemaid.client.entity.GeckoMaidEntity;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.builder.Animation;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.controller.AnimationController;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.snapshot.BoneSnapshot;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import com.gly091020.winefoxlittlemaidfix.WineFoxLittleMaidFix;
import com.gly091020.winefoxlittlemaidfix.compat.CompatMods;
import com.gly091020.winefoxlittlemaidfix.compat.MoreAnimationCompat;
import com.gly091020.winefoxlittlemaidfix.util.ConvertedMaidModels;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Mob;

import javax.script.Invocable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 把旧版模型的动画接到 Gecko 渲染管线上。
 *
 * <p>转换后的模型走 {@code GeckoMaidEntity}，原版那套动画不会被调用。旧的动画分两类：
 * <ul>
 *     <li>{@link IAnimation}：TLM 内置的 Java 实现（头、手、坐、护甲……），入参是
 *         {@code HashMap<String, ModelRendererWrapper>}；</li>
 *     <li>Nashorn 脚本对象：模型包自带的 .js，入参是 {@link EntityMaidWrapper}
 *         （内部用 {@code WorldWrapper}、{@code EntityChairWrapper} 等包装游戏对象）。</li>
 * </ul>
 *
 * <p>两类动画都绑死了旧渲染器的 {@link BedrockPart}，所以这里给每根骨骼准备一个“替身”，
 * 跑完后把旋转 / 位移 / 显隐换算到 {@link AnimatedGeoBone}（旧模型空间被
 * {@code scale(-1,-1,1)} 翻转过，注意 X/Y 取反）。
 *
 * <p>只在 {@link ConvertedMaidModels} 里登记过的模型上生效。
 */
public final class OldMaidAnimationBridge implements ICustomAnimation<Mob> {
    private static final float SCALE_FACTOR = 0.0625F;
    /**
     * 旧渲染器的 offset 单位是“格”，Gecko 骨骼的 position 单位是像素
     */
    private static final float OFFSET_TO_PIXELS = 16.0F;

    private static final Map<AnimatedGeoModel, BoneSet> BONE_SETS = Collections.synchronizedMap(new WeakHashMap<>());
    /**
     * 脚本 / 动画内部可能依赖特定骨骼或实体状态，单个出错就跳过，避免每帧刷异常
     */
    private static final Set<Object> BROKEN = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    /**
     * 脚本动画的 maid 包装器，渲染线程内复用，和旧 BedrockModel 的做法一致
     */
    private static final EntityMaidWrapper MAID_WRAPPER = new EntityMaidWrapper();
    /**
     * 为转换模型写的 Geo 动作动画（converted_actions.animation.json），播放时旧 JS 动画要让位
     */
    private static final Set<String> ACTION_ANIMATIONS = Set.of(
            "!??!", "achievement_clap", "bow", "cheer", "chijing", "circledance", "cold_hug_shiver", "come",
            "cry", "dance", "dizziness", "ear_pull_left", "ear_pull_right", "ha", "headpat", "hug", "huoda",
            "jump2", "kick_butt", "laugh", "miyan", "nanshou", "nod", "pet_other_head", "pet_reaction", "poke",
            "pray", "provoke", "refuse", "shake", "shy", "slapleft", "slapright", "sleepy", "sosad", "stretch",
            "tailpull", "terrified", "uhoh", "veryangry", "wave", "wuyu");

    private static Set<String> actionBones(Mob entity, String action) {
        GeckoMaidEntity<?> gecko = entity.getData(GeckoMaidEntity.TYPE);
        if (gecko == null) {
            return Set.of();
        }
        Set<String> bones = null;
        for (var controller : gecko.getAnimationData().getAnimationControllers()) {
            Animation current = controller.getCurrentAnimation();
            if (current == null || !action.equals(current.animationName)) {
                continue;
            }
            if (bones == null) {
                bones = new HashSet<>();
            }
            for (var boneAnimation : current.boneAnimations) {
                bones.add(boneAnimation.boneName);
            }
        }
        return bones == null ? Set.of() : bones;
    }

    @Override
    public void setGeckoRotationAngles(Mob entity, AnimatedGeoModel model, float limbSwing, float limbSwingAmount,
                                       float ageInTicks, float netHeadYaw, float headPitch) {
        IMaid maid = IMaid.convert(entity);
        if (maid == null) {
            return;
        }
        String modelId = maid.getModelId();
        if (modelId == null || !ConvertedMaidModels.contains(modelId) || FAILED.contains(modelId)) {
            return;
        }
        List<Object> animations = ConvertedMaidModels.animations(modelId);
        if (animations.isEmpty()) {
            return;
        }
        // 以 more_animation 的动作状态为准：动作结束后立刻恢复 JS，而不是等控制器把动画清掉
        String action = CompatMods.MORE_ANIMATION.isLoaded() ? MoreAnimationCompat.activeAction(entity) : "";
        Set<String> geoBones = ACTION_ANIMATIONS.contains(action) ? actionBones(entity, action) : Set.of();

        BoneSet bones = BONE_SETS.computeIfAbsent(model, BoneSet::new);
        // GeckoMaidEntity 传进来的 headPitch/netHeadYaw 是 Gecko 约定（已经取过负），
        // 旧动画期望的是 MC 约定，这里先还原
        float vanillaNetHeadYaw = -netHeadYaw;
        float vanillaHeadPitch = -headPitch;
        // GUI 预览给渲染器的 partialTick 固定是 1.0，直接用会让动画按 20 tick/s 跳。
        // 这里改用当前帧的 partial tick 重新插值，世界渲染下与原值等价。
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float smoothAgeInTicks = entity.tickCount + partialTick;
        float smoothLimbSwing = entity.walkAnimation.position(partialTick);
        float smoothLimbSwingAmount = entity.walkAnimation.speed(partialTick);
        try {
            GeckoGlState.set(true);
            bones.reset();
            for (Object animation : animations) {
                if (BROKEN.contains(animation)) {
                    continue;
                }
                try {
                    apply(animation, maid, entity, smoothLimbSwing, smoothLimbSwingAmount, smoothAgeInTicks,
                            vanillaNetHeadYaw, vanillaHeadPitch, bones.wrappers);
                } catch (Exception e) {
                    BROKEN.add(animation);
                    WineFoxLittleMaidFix.LOGGER.error("旧版动画 {} 的 {} 应用失败，已跳过", modelId, animation, e);
                }
            }
            bones.apply(geoBones);
        } catch (Exception e) {
            FAILED.add(modelId);
            WineFoxLittleMaidFix.LOGGER.error("旧版动画 {} 应用失败，已停用该模型的动画桥", modelId, e);
        } finally {
            GeckoGlState.set(false);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void apply(Object animation, IMaid maid, Mob entity, float limbSwing, float limbSwingAmount,
                              float ageInTicks, float netHeadYaw, float headPitch,
                              HashMap<String, ModelRendererWrapper> wrappers) throws Exception {
        if (animation instanceof IAnimation) {
            ((IAnimation) animation).setRotationAngles(limbSwing, limbSwingAmount, ageInTicks, netHeadYaw,
                    headPitch, SCALE_FACTOR, entity, wrappers);
            return;
        }
        // Nashorn 脚本，调用方式和旧 BedrockModel#setupMaidAnim 一致
        float partialTick = ageInTicks - (float) Math.floor(ageInTicks);
        boolean riding = entity.isPassenger() && entity.getVehicle() != null && entity.getVehicle().shouldRiderSit();
        MAID_WRAPPER.setData(maid, entity.getAttackAnim(partialTick), riding);
        try {
            ((Invocable) CustomJsAnimationManger.NASHORN).invokeMethod(animation, "animation", MAID_WRAPPER,
                    limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, SCALE_FACTOR, wrappers);
        } finally {
            MAID_WRAPPER.clearData();
        }
    }

    /**
     * 资源重载后允许之前失败的模型重新尝试
     */
    public static void resetFailure(String modelId) {
        FAILED.remove(modelId);
    }

    private static final class BoneSet {
        private final HashMap<String, ModelRendererWrapper> wrappers = new HashMap<>();
        private final List<BoneRef> bones = new ArrayList<>();

        private BoneSet(AnimatedGeoModel model) {
            for (Map.Entry<String, AnimatedGeoBone> entry : model.bones().entrySet()) {
                AnimatedGeoBone bone = entry.getValue();
                BedrockPart part = new BedrockPart();
                BoneSnapshot snapshot = bone.getInitialSnapshot();
                // Gecko 骨骼是 Bedrock 约定（X/Y 与 Java 相反），旧动画的初始角要换回旧渲染器的约定
                part.setInitRotationAngle(-snapshot.rotationValueX, -snapshot.rotationValueY,
                        snapshot.rotationValueZ);
                part.setPos(bone.getPivotX(), bone.getPivotY(), bone.getPivotZ());
                wrappers.put(entry.getKey(), new ModelRendererWrapper(part));
                bones.add(new BoneRef(bone, part, Boolean.TRUE.equals(bone.geoBone().dontRender())));
            }
        }

        /**
         * 每帧回到绑定姿态再跑动画，避免旧动画里没覆盖到的分支残留上一帧的角度
         */
        private void reset() {
            for (BoneRef ref : bones) {
                BedrockPart part = ref.part;
                part.xRot = part.initRotX;
                part.yRot = part.initRotY;
                part.zRot = part.initRotZ;
                part.offsetX = 0.0F;
                part.offsetY = 0.0F;
                part.offsetZ = 0.0F;
                part.visible = true;
            }
        }

        private void apply(Set<String> geoBones) {
            boolean actionPlaying = !geoBones.isEmpty();
            for (BoneRef ref : bones) {
                String name = ref.bone.getName();
                if (actionPlaying && geoBones.contains(name)) {
                    continue;
                }
                BedrockPart part = ref.part;
                // 旧渲染器是 Java 约定，Gecko 骨骼是 Bedrock 约定：X/Y 取反
                ref.bone.setRotation(-part.xRot, -part.yRot, part.zRot);
                // 旧渲染器的模型空间被 scale(-1,-1,1) 翻转，offset(格) 换到 Gecko 的 position(像素)
                ref.bone.setPosition(part.offsetX * OFFSET_TO_PIXELS,
                        -part.offsetY * OFFSET_TO_PIXELS,
                        part.offsetZ * OFFSET_TO_PIXELS);
                ref.bone.setHidden(ref.dontRender || !part.visible);
            }
        }
    }

    private record BoneRef(AnimatedGeoBone bone, BedrockPart part, boolean dontRender) {
    }
}
