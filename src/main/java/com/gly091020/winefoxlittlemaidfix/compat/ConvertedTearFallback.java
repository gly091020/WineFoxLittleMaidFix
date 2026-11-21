package com.gly091020.winefoxlittlemaidfix.compat;

import com.github.JumDa5he.moreanimation.client.tears.TearProfile;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Map;

/**
 * 方块模型的泪痕：没有眼睛骨骼，就按正脸比例直接生成两条从眼角到下巴的路径，
 * 坐标相对头部骨骼链的最后一根（通常是补出来的 Head 锚点）。
 */
public final class ConvertedTearFallback {
    private static final Map<AnimatedGeoModel, Optional<TearProfile>> CACHE = new WeakHashMap<>();
    private static final float[] PATH_T = {0.0F, 0.18F, 0.45F, 0.75F, 1.0F};

    private ConvertedTearFallback() {
    }

    public static TearProfile profile(AnimatedGeoModel model) {
        return CACHE.computeIfAbsent(model, ConvertedTearFallback::build).orElse(null);
    }

    /** 根 → 头的骨骼链，最后一个是画泪痕时的锚点骨骼 */
    public static List<AnimatedGeoBone> headChain(AnimatedGeoModel model) {
        List<AnimatedGeoBone> chain = model.headBones();
        if (!chain.isEmpty()) {
            return chain;
        }
        AnimatedGeoBone head = findHead(model);
        if (head == null) {
            return List.of();
        }
        LinkedList<AnimatedGeoBone> out = new LinkedList<>();
        Set<String> seen = new HashSet<>();
        AnimatedGeoBone current = head;
        while (current != null && seen.add(current.getName())) {
            out.addFirst(current);
            var parent = current.geoBone().parent();
            current = parent == null ? null : model.bones().get(parent.name());
        }
        return List.copyOf(out);
    }

    public static AnimatedGeoBone findHead(AnimatedGeoModel model) {
        AnimatedGeoBone exact = model.bones().get("head");
        if (exact != null) {
            return exact;
        }
        AnimatedGeoBone found = null;
        for (AnimatedGeoBone bone : model.bones().values()) {
            String name = normalized(bone.getName());
            if (!name.equals("head") && !name.equals("mhead") && !name.equals("allhead")) {
                continue;
            }
            if (found != null) {
                return null;
            }
            found = bone;
        }
        return found;
    }

    private static Optional<TearProfile> build(AnimatedGeoModel model) {
        AnimatedGeoBone head = findHead(model);
        List<AnimatedGeoBone> chain = headChain(model);
        if (head == null || chain.isEmpty()) {
            return Optional.empty();
        }
        AnimatedGeoBone anchor = chain.get(chain.size() - 1);
        var mesh = head.geoBone().cubes();
        Vector3f min = null;
        Vector3f max = null;
        float bestVolume = -1.0F;
        for (int i = 0; i < mesh.getCubeCount(); i++) {
            Vector3f cmin = new Vector3f(Float.POSITIVE_INFINITY);
            Vector3f cmax = new Vector3f(Float.NEGATIVE_INFINITY);
            for (int k = 0; k < 8; k++) {
                Vector3f p = new Vector3f(mesh.position(i));
                if ((k & 1) != 0) p.add(mesh.dx(i));
                if ((k & 2) != 0) p.add(mesh.dy(i));
                if ((k & 4) != 0) p.add(mesh.dz(i));
                p.mul(16.0F);
                cmin.min(p);
                cmax.max(p);
            }
            float dx = cmax.x - cmin.x;
            float dy = cmax.y - cmin.y;
            float dz = cmax.z - cmin.z;
            if (dx <= 1.0F || dy <= 1.0F || dz <= 1.0F) {
                continue;
            }
            float volume = dx * dy * dz;
            if (volume > bestVolume) {
                bestVolume = volume;
                min = cmin;
                max = cmax;
            }
        }
        if (min == null) {
            return Optional.empty();
        }
        float sx = max.x - min.x;
        float sy = max.y - min.y;
        // 换算到锚点骨骼的局部空间（像素）
        float ax = anchor.getPivotX();
        float ay = anchor.getPivotY();
        float az = anchor.getPivotZ();
        float faceMinX = min.x - ax;
        float faceMinY = min.y - ay;
        float faceMaxX = max.x - ax;
        float centerX = (faceMinX + faceMaxX) * 0.5F;
        float front = min.z - az - 0.02F;
        float eyeX = sx * 0.24F;
        float top = faceMinY + sy * 0.21F;
        float bottom = faceMinY + sy * 0.06F;
        float width = Math.max(1.0F, sx * 0.14F);
        List<Vector3f> left = new ArrayList<>(PATH_T.length);
        List<Vector3f> right = new ArrayList<>(PATH_T.length);
        for (float t : PATH_T) {
            float y = top + (bottom - top) * t;
            float inward = 1.0F - 0.18F * t;
            left.add(new Vector3f(centerX - eyeX * inward, y, front));
            right.add(new Vector3f(centerX + eyeX * inward, y, front));
        }
        return Optional.of(new TearProfile("converted:" + head.getName(), "tlm", anchor.getName(),
                left, right, width));
    }

    private static String normalized(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
