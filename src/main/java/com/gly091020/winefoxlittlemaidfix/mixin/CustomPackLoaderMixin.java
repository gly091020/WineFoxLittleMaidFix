package com.gly091020.winefoxlittlemaidfix.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.animation.CustomJsAnimationManger;
import com.github.tartaricacid.touhoulittlemaid.client.resource.CustomPackLoader;
import com.github.tartaricacid.touhoulittlemaid.client.resource.GeckoModelLoader;
import com.github.tartaricacid.touhoulittlemaid.client.resource.pojo.MaidModelInfo;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.file.AnimationFile;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.resource.GeckoLibCache;
import com.gly091020.winefoxlittlemaidfix.WineFoxLittleMaidFix;
import com.gly091020.winefoxlittlemaidfix.client.OldMaidAnimationBridge;
import com.gly091020.winefoxlittlemaidfix.compat.CompatMods;
import com.gly091020.winefoxlittlemaidfix.util.ConvertedMaidModels;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

/**
 * 把 maid_model.json 里 {@code is_gecko} 为 false 的模型强制切到 Gecko 管线：
 * 目录包（Path）和 Zip 包都支持。转换时会：
 * <ul>
 *     <li>先用 {@link CustomJsAnimationManger} 加载原始动画（内置 IAnimation + 包内 .js 脚本）</li>
 *     <li>把动画列表换成 Gecko 能解析的 json 列表，避免对 .js 调 mergeAnimationFile</li>
 *     <li>调用 TLM 的 Gecko 模型加载，成功后把 is_gecko 置为 true</li>
 * </ul>
 */
@Mixin(CustomPackLoader.class)
public class CustomPackLoaderMixin {
    @Shadow
    private static void loadGeckoMaidModelElement(Path rootPath, MaidModelInfo maidModelItem) {
        throw new UnsupportedOperationException("Implemented via mixin");
    }

    @Shadow
    private static void loadGeckoMaidModelElement(ZipFile zipFile, MaidModelInfo maidModelItem) {
        throw new UnsupportedOperationException("Implemented via mixin");
    }

    // 只匹配目录包。用 "loadMaidModelPack*" 会同时匹配 ZipFile 重载，而那里没有 Path 版本的目标调用，注入会失败
    @WrapOperation(method = "loadMaidModelPack(Ljava/nio/file/Path;Ljava/lang/String;)V", at = @At(value = "INVOKE", target = "Lcom/github/tartaricacid/touhoulittlemaid/client/resource/CustomPackLoader;loadMaidModelElement(Ljava/nio/file/Path;Lcom/github/tartaricacid/touhoulittlemaid/client/resource/pojo/MaidModelInfo;)V"))
    private static void loadAsGeoModel(Path rootPath, MaidModelInfo maidModelItem, Operation<Void> original) {
        String modelId = maidModelItem.getModelId().toString();
        try {
            WineFoxLittleMaidFix.LOGGER.debug("将{}变成酒狐", maidModelItem.getModel());

            prepare(modelId, maidModelItem, CustomJsAnimationManger.getCustomAnimation(rootPath, maidModelItem));
            loadGeckoMaidModelElement(rootPath, maidModelItem);
            ((MaidModelInfoAccessor) maidModelItem).setIsGeckoModel(true);
            mergeConvertedActions(maidModelItem.getModelId());
        } catch (Exception e) {
            ConvertedMaidModels.unregister(modelId);
            WineFoxLittleMaidFix.LOGGER.error("出现错误：", e);
            original.call(rootPath, maidModelItem);
        }
    }

    @WrapOperation(method = "loadMaidModelPack(Ljava/util/zip/ZipFile;Ljava/lang/String;)V", at = @At(value = "INVOKE", target = "Lcom/github/tartaricacid/touhoulittlemaid/client/resource/CustomPackLoader;loadMaidModelElement(Ljava/util/zip/ZipFile;Lcom/github/tartaricacid/touhoulittlemaid/client/resource/pojo/MaidModelInfo;)V"))
    private static void loadZipAsGeoModel(ZipFile zipFile, MaidModelInfo maidModelItem, Operation<Void> original) {
        String modelId = maidModelItem.getModelId().toString();
        try {
            WineFoxLittleMaidFix.LOGGER.debug("将{}变成酒狐", maidModelItem.getModel());

            prepare(modelId, maidModelItem, CustomJsAnimationManger.getCustomAnimation(zipFile, maidModelItem));
            loadGeckoMaidModelElement(zipFile, maidModelItem);
            ((MaidModelInfoAccessor) maidModelItem).setIsGeckoModel(true);
            mergeConvertedActions(maidModelItem.getModelId());
        } catch (Exception e) {
            ConvertedMaidModels.unregister(modelId);
            WineFoxLittleMaidFix.LOGGER.error("出现错误：", e);
            original.call(zipFile, maidModelItem);
        }
    }

    private static final ResourceLocation CONVERTED_ACTIONS =
            ResourceLocation.fromNamespaceAndPath(WineFoxLittleMaidFix.MODID, "animation/converted_actions.animation.json");

    private static AnimationFile convertedActions;

    /**
     * more_animation 存在时，把为转换模型写的动作动画并进模型动画表（同名覆盖 more_animation 的 YSM 版本）
     */
    private static void mergeConvertedActions(ResourceLocation modelId) {
        if (!CompatMods.MORE_ANIMATION.isLoaded()) {
            return;
        }
        AnimationFile animationFile = GeckoLibCache.getInstance().getAnimations().get(modelId);
        if (animationFile == null) {
            return;
        }
        AnimationFile actions = convertedActions();
        if (actions == null) {
            return;
        }
        for (var entry : actions.animations().entrySet()) {
            animationFile.putAnimation(entry.getKey(), entry.getValue());
        }
    }

    private static AnimationFile convertedActions() {
        if (convertedActions == null) {
            AnimationFile file = new AnimationFile();
            try (InputStream stream = Minecraft.getInstance().getResourceManager().open(CONVERTED_ACTIONS)) {
                GeckoModelLoader.mergeAnimationFile(stream, file);
            } catch (Exception e) {
                WineFoxLittleMaidFix.LOGGER.error("加载转换模型动作动画失败：{}", CONVERTED_ACTIONS, e);
                return null;
            }
            convertedActions = file;
        }
        return convertedActions;
    }

    /**
     * 在把 animation 列表换成 Gecko 能读的 json 之前，先把 TLM 加载好的动画对象
     * （IAnimation + Nashorn 脚本）登记给动画桥。
     */
    private static void prepare(String modelId, MaidModelInfo maidModelItem, List<Object> animations) {
        ConvertedMaidModels.register(modelId, animations);
        OldMaidAnimationBridge.resetFailure(modelId);
        ((MaidModelInfoAccessor) maidModelItem).setAnimation(geckoAnimations(maidModelItem.getAnimation()));
    }

    /**
     * Gecko 管线只认识 .animation.json，旧模型动画列表里的 .js 会让 mergeAnimationFile 抛异常。
     * 这里只保留 json；一个不剩时用 TLM 的默认 gecko 动画占位，避免 loadGeckoMaidModelElement 提前 return。
     */
    private static List<ResourceLocation> geckoAnimations(List<ResourceLocation> animations) {
        if (animations != null) {
            List<ResourceLocation> json = animations.stream()
                    .filter(location -> location.getPath().endsWith(".json"))
                    .toList();
            if (!json.isEmpty()) {
                return json;
            }
        }
        return List.of(GeckoModelLoader.DEFAULT_MAID_ANIMATION);
    }
}
