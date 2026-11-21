package com.gly091020.winefoxlittlemaidfix.util;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 记录哪些女仆模型被本模组从旧版（1.10.0）强制转换成了 Gecko 模型，
 * 以及它们原本在 maid_model.json 里声明、并已由 TLM 加载好的动画对象。
 *
 * <p>列表里可能是 {@code IAnimation}（TLM 内置的 Java 动画），也可能是 Nashorn 的
 * {@code ScriptObjectMirror}（模型包自带的 .js 脚本），由 {@code OldMaidAnimationBridge}
 * 分别调用。
 */
public final class ConvertedMaidModels {
    private static final Map<String, List<Object>> ANIMATIONS = new ConcurrentHashMap<>();

    private ConvertedMaidModels() {
    }

    public static void register(String modelId, List<Object> animations) {
        ANIMATIONS.put(modelId, animations == null ? List.of() : List.copyOf(animations));
    }

    public static void unregister(String modelId) {
        ANIMATIONS.remove(modelId);
    }

    public static boolean contains(String modelId) {
        return ANIMATIONS.containsKey(modelId);
    }

    public static List<Object> animations(String modelId) {
        return ANIMATIONS.getOrDefault(modelId, List.of());
    }
}
