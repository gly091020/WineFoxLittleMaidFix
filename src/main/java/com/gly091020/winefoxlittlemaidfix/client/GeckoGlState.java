package com.gly091020.winefoxlittlemaidfix.client;

/**
 * 标记当前是否正在跑「旧动画 → Gecko」的桥。
 *
 * <p>旧渲染器的模型空间在 {@code LivingEntityRenderer} 里被 {@code scale(-1, -1, 1)} 翻转过，
 * 所以旧动画里 {@code GlWrapper} 的平移/旋转在 Gecko 空间里需要做共轭转换。
 * 桥只在 {@code setCustomAnimations} 期间打开这个标记，不影响旧渲染路径。
 */
public final class GeckoGlState {
    private static boolean gecko;

    private GeckoGlState() {
    }

    public static void set(boolean value) {
        gecko = value;
    }

    public static boolean isGecko() {
        return gecko;
    }
}
