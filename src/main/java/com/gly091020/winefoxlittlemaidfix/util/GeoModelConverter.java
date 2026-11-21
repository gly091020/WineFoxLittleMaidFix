package com.gly091020.winefoxlittlemaidfix.util;

import com.github.tartaricacid.touhoulittlemaid.client.resource.pojo.MaidModelInfo;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.raw.pojo.FormatVersion;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.raw.pojo.RawGeoModel;
import com.gly091020.winefoxlittlemaidfix.mixin.MaidModelInfoAccessor;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 基岩版几何模型版本转换工具。
 *
 * <p>TLM 的 Gecko 渲染管线（{@code GeckoModelLoader}、{@code RawGeometryTree}、{@code GeoBuilder}）
 * 只认识 1.12.0 之后的新版结构：{@code minecraft:geometry} 数组 + {@code description}。
 * 1.10.0（{@link FormatVersion#LEGACY}）旧版是 {@code "geometry.xxx": { ... }} 的根结构，
 * 直接交给 Gecko 管线只会解析出一个没有几何体的 {@link RawGeoModel}。
 *
 * <p>本工具只重排结构，不改变骨骼、立方体、UV 的数值：
 * <ul>
 *     <li>{@code "geometry.xxx"} 的键名 → {@code description.identifier}</li>
 *     <li>{@code texturewidth / textureheight} → {@code description.texture_width / texture_height}</li>
 *     <li>{@code visible_bounds_*} → 移入 {@code description}</li>
 *     <li>{@code bones}、{@code cape} 原样保留</li>
 * </ul>
 *
 * <p>另外会修复两类会让 TLM 新管线死循环的脏数据：
 * <ul>
 *     <li>同名骨骼（老模型很常见）：不合并也不覆盖，保留全部骨骼，后出现的重名骨骼
 *         依次改名为 {@code xxx_2}、{@code xxx_3}…；此后引用该名字的 {@code parent}
 *         指向最新那个骨骼，层级不再有歧义</li>
 *     <li>找不到父骨骼的骨骼降为根骨骼；父子关系成环的断开环上的一条边</li>
 * </ul>
 *
 * <p>输入如果已经是新版（{@link FormatVersion#NEW}），会原样解析返回。
 */
public final class GeoModelConverter {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final String FORMAT_VERSION = "format_version";
    private static final String MINECRAFT_GEOMETRY = "minecraft:geometry";
    private static final String GEOMETRY_PREFIX = "geometry.";
    private static final String DESCRIPTION = "description";
    private static final String BONES = "bones";
    private static final String CAPE = "cape";
    private static final String CUBES = "cubes";
    private static final String SIZE = "size";
    private static final String UV = "uv";
    private static final String UV_SIZE = "uv_size";
    private static final String NAME = "name";
    private static final String PARENT = "parent";

    /**
     * 旧模型没有声明纹理尺寸时的兜底值。
     * 基岩版旧格式（1.8.0 / 1.10.0）默认按 64x64 的纹理处理。
     */
    private static final double DEFAULT_TEXTURE_SIZE = 64.0D;

    private static final String[] CUBE_FACES = {"north", "south", "east", "west", "up", "down"};

    private GeoModelConverter() {
    }

    /**
     * 把输入流中的几何模型转换成新版结构。
     *
     * @param inputStream 模型 JSON 输入流，读取完成后不会主动关闭
     * @return 新版结构的 {@link RawGeoModel}；输入已是新版时原样解析返回
     */
    public static RawGeoModel convert(InputStream inputStream) {
        return convert(readModel(inputStream));
    }

    public static RawGeoModel convert(JsonObject json) {
        if (isLegacy(json)) {
            return GSON.fromJson(convertToModern(json), RawGeoModel.class);
        }
        // 新版模型（例如 1.12.0）也可能是旧骨骼命名，被强制走 Gecko 管线时要补锚点
        ensureAnchors(json);
        return GSON.fromJson(json, RawGeoModel.class);
    }

    public static RawGeoModel convert(String json) {
        return convert(GSON.fromJson(json, JsonObject.class));
    }

    private static JsonObject readModel(InputStream inputStream) {
        if (inputStream == null) {
            throw new JsonParseException("Geometry model input stream is null");
        }
        JsonElement element = JsonParser.parseReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
        if (element == null || !element.isJsonObject()) {
            throw new JsonParseException("Geometry model is not a JSON object");
        }
        return element.getAsJsonObject();
    }

    /**
     * 用 {@link FormatVersion} 判断是否需要转换。
     * 没写 format_version 的模型按根结构判断：有 {@code minecraft:geometry} 数组就算新版。
     */
    private static boolean isLegacy(JsonObject root) {
        JsonElement versionElement = root.get(FORMAT_VERSION);
        if (versionElement != null && versionElement.isJsonPrimitive()) {
            try {
                return FormatVersion.forValue(versionElement.getAsString()) == FormatVersion.LEGACY;
            } catch (IOException e) {
                throw new JsonParseException("Failed to parse format_version: " + versionElement.getAsString(), e);
            }
        }
        return !isJsonArray(root.get(MINECRAFT_GEOMETRY));
    }

    private static JsonObject convertToModern(JsonObject legacyRoot) {
        JsonObject modernRoot = new JsonObject();
        modernRoot.addProperty(FORMAT_VERSION, FormatVersion.NEW.toValue());

        JsonArray geometries = new JsonArray();
        for (Map.Entry<String, JsonElement> entry : legacyRoot.entrySet()) {
            String name = entry.getKey();
            JsonElement value = entry.getValue();
            if (FORMAT_VERSION.equals(name)) {
                continue;
            }
            // 版本号写的是旧版、结构却已经是新版数组：直接复用
            if (MINECRAFT_GEOMETRY.equals(name) && isJsonArray(value)) {
                for (JsonElement geometry : value.getAsJsonArray()) {
                    geometries.add(geometry);
                }
                continue;
            }
            if (value != null && value.isJsonObject()) {
                geometries.add(convertGeometry(name, value.getAsJsonObject()));
            }
        }

        if (geometries.isEmpty()) {
            throw new JsonParseException("Legacy geometry model has no geometry content");
        }
        modernRoot.add(MINECRAFT_GEOMETRY, geometries);
        return modernRoot;
    }

    private static JsonObject convertGeometry(String name, JsonObject legacy) {
        JsonObject geometry = new JsonObject();

        JsonObject description = new JsonObject();
        description.addProperty("identifier", name.startsWith(GEOMETRY_PREFIX) ? name : GEOMETRY_PREFIX + name);
        description.addProperty("texture_width", readNumber(legacy, "texturewidth", DEFAULT_TEXTURE_SIZE));
        description.addProperty("texture_height", readNumber(legacy, "textureheight", DEFAULT_TEXTURE_SIZE));
        copyNumber(legacy, description, "visible_bounds_width");
        copyNumber(legacy, description, "visible_bounds_height");
        copyArray(legacy, description, "visible_bounds_offset");
        geometry.add(DESCRIPTION, description);

        if (legacy.has(CAPE)) {
            geometry.add(CAPE, legacy.get(CAPE));
        }
        if (legacy.has(BONES)) {
            JsonArray bones = convertBones(legacy.get(BONES));
            addMissingAnchors(bones);
            geometry.add(BONES, bones);
        }
        return geometry;
    }

    /**
     * 新版结构的模型也补一次锚点：强制走 Gecko 管线的旧骨骼命名模型（如 1.12.0 的
     * {@code hakurei_reimu_type_b}）没有 Gecko 的定位器。已有锚点的模型不会被改动。
     */
    private static void ensureAnchors(JsonObject root) {
        JsonElement geometries = root.get(MINECRAFT_GEOMETRY);
        if (!isJsonArray(geometries)) {
            return;
        }
        for (JsonElement geometry : geometries.getAsJsonArray()) {
            if (geometry == null || !geometry.isJsonObject()) {
                continue;
            }
            JsonElement bones = geometry.getAsJsonObject().get(BONES);
            if (isJsonArray(bones)) {
                addMissingAnchors(bones.getAsJsonArray());
            }
        }
    }

    /**
     * 给旧模型补上 Gecko 管线需要的锚点骨骼，让 TLM 原生的手持物品 / 头顶物品 / 背包层直接工作：
     * <ul>
     *     <li>{@code Head}：撑在 {@code head} 骨骼底部中心，用于头顶方块、头盔</li>
     *     <li>{@code LeftHandLocator}/{@code RightHandLocator}：挂在手臂骨骼的手腕位置</li>
     *     <li>{@code BackpackLocator}：挂在背包定位骨骼或身体骨骼上部</li>
     * </ul>
     * 骨骼里已经有同名锚点时不会重复添加。
     */
    private static void addMissingAnchors(JsonArray bones) {
        Map<String, JsonObject> byName = new LinkedHashMap<>();
        Map<String, List<JsonObject>> children = new LinkedHashMap<>();
        for (JsonElement element : bones) {
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject bone = element.getAsJsonObject();
            String name = nameOf(bone);
            if (name == null) {
                continue;
            }
            byName.putIfAbsent(name, bone);
            String parent = parentOf(bone);
            if (parent != null) {
                children.computeIfAbsent(parent, key -> new ArrayList<>()).add(bone);
            }
        }

        addHeadAnchor(byName, bones);
        addHandAnchor(byName, children, bones, "Left", "armLeft", "leftArm", "LeftArm", "ArmLeft");
        addHandAnchor(byName, children, bones, "Right", "armRight", "rightArm", "RightArm", "ArmRight");
        addBackpackAnchor(byName, bones);
    }

    private static void addHeadAnchor(Map<String, JsonObject> byName, JsonArray bones) {
        if (byName.containsKey("Head")) {
            return;
        }
        JsonObject head = byName.get("head");
        if (head == null) {
            return;
        }
        // 原版 Head 骨骼的 pivot 就在头部方块底部中心，方块物品以它为基准摆放
        double[] pivot = bottomCenter(head);
        addAnchor(bones, "Head", "head", pivot);
    }

    private static void addHandAnchor(Map<String, JsonObject> byName, Map<String, List<JsonObject>> children,
                                      JsonArray bones, String side, String... armCandidates) {
        String locatorName = side + "HandLocator";
        if (byName.containsKey(locatorName)) {
            return;
        }
        // 旧模型自带的定位骨骼最准，直接挂在它下面
        JsonObject positioning = byName.get("arm" + side + "PositioningBone");
        JsonObject arm = positioning != null ? positioning : firstPresent(byName, armCandidates);
        if (arm == null) {
            return;
        }
        double[] pivot = positioning != null ? readPivot(positioning) : wristPivot(arm, children);
        addAnchor(bones, locatorName, nameOf(arm), pivot);
    }

    private static void addBackpackAnchor(Map<String, JsonObject> byName, JsonArray bones) {
        if (byName.containsKey("BackpackLocator")) {
            return;
        }
        JsonObject positioning = byName.get("backpackPositioningBone");
        if (positioning != null) {
            addAnchor(bones, "BackpackLocator", nameOf(positioning), readPivot(positioning));
            return;
        }
        // 优先挑有方块的躯干骨骼（旧模型可能有多个 body，空的那个算不出高度）
        JsonObject body = null;
        for (String candidate : new String[]{"body", "upperBody", "UpperBody", "UpBody", "AllBody"}) {
            JsonObject bone = byName.get(candidate);
            if (bone == null) {
                continue;
            }
            if (body == null) {
                body = bone;
            }
            if (cubeBounds(bone) != null) {
                body = bone;
                break;
            }
        }
        if (body == null) {
            return;
        }
        if (cubeBounds(body) == null) {
            for (Map.Entry<String, JsonObject> entry : byName.entrySet()) {
                String name = entry.getKey().toLowerCase(Locale.ROOT);
                if ((name.startsWith("body") || name.startsWith("upbody") || name.startsWith("upperbody"))
                        && cubeBounds(entry.getValue()) != null) {
                    body = entry.getValue();
                    break;
                }
            }
        }
        double[] pivot = readPivot(body);
        double[] bounds = cubeBounds(body);
        if (bounds != null) {
            pivot = new double[]{pivot[0], bounds[4] - 1.0D, pivot[2]};
        }
        addAnchor(bones, "BackpackLocator", nameOf(body), pivot);
    }

    private static void addAnchor(JsonArray bones, String name, String parent, double[] pivot) {
        JsonObject anchor = new JsonObject();
        anchor.addProperty(NAME, name);
        anchor.addProperty(PARENT, parent);
        anchor.add("pivot", toArray(pivot));
        bones.add(anchor);
    }

    /**
     * 头部方块底部中心（x/z 取方块范围中心，y 取最低点）
     */
    private static double[] bottomCenter(JsonObject bone) {
        double[] bounds = cubeBounds(bone);
        if (bounds == null) {
            return readPivot(bone);
        }
        return new double[]{(bounds[0] + bounds[3]) / 2.0D, bounds[1], (bounds[2] + bounds[5]) / 2.0D};
    }

    /**
     * 手腕位置：取手臂（含子骨骼）方块的最低点往上抬 2 像素（旧模型整条手臂往往是一个方块，最低点是指尖）
     */
    private static double[] wristPivot(JsonObject arm, Map<String, List<JsonObject>> children) {
        double[] bounds = subtreeBounds(arm, children);
        if (bounds == null) {
            return readPivot(arm);
        }
        return new double[]{(bounds[0] + bounds[3]) / 2.0D, bounds[1] + 2.0D, (bounds[2] + bounds[5]) / 2.0D};
    }

    private static double[] subtreeBounds(JsonObject bone, Map<String, List<JsonObject>> children) {
        double[] bounds = cubeBounds(bone);
        List<JsonObject> childList = children.get(nameOf(bone));
        if (childList != null) {
            for (JsonObject child : childList) {
                bounds = union(bounds, subtreeBounds(child, children));
            }
        }
        return bounds;
    }

    private static double[] union(double[] a, double[] b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return new double[]{
                Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.min(a[2], b[2]),
                Math.max(a[3], b[3]), Math.max(a[4], b[4]), Math.max(a[5], b[5])
        };
    }

    /**
     * @return {@code [minX, minY, minZ, maxX, maxY, maxZ]}，没有方块时返回 null
     */
    private static double[] cubeBounds(JsonObject bone) {
        JsonElement cubesElement = bone.get(CUBES);
        if (!isJsonArray(cubesElement)) {
            return null;
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        double maxZ = -Double.MAX_VALUE;
        boolean found = false;
        for (JsonElement cubeElement : cubesElement.getAsJsonArray()) {
            if (cubeElement == null || !cubeElement.isJsonObject()) {
                continue;
            }
            JsonObject cube = cubeElement.getAsJsonObject();
            double[] origin = readVector(cube.get("origin"));
            double[] size = readVector(cube.get(SIZE));
            if (origin == null || size == null) {
                continue;
            }
            found = true;
            minX = Math.min(minX, origin[0]);
            minY = Math.min(minY, origin[1]);
            minZ = Math.min(minZ, origin[2]);
            maxX = Math.max(maxX, origin[0] + size[0]);
            maxY = Math.max(maxY, origin[1] + size[1]);
            maxZ = Math.max(maxZ, origin[2] + size[2]);
        }
        if (!found) {
            return null;
        }
        return new double[]{minX, minY, minZ, maxX, maxY, maxZ};
    }

    private static double[] readPivot(JsonObject bone) {
        double[] pivot = readVector(bone.get("pivot"));
        return pivot == null ? new double[]{0.0D, 0.0D, 0.0D} : pivot;
    }

    private static double[] readVector(JsonElement element) {
        if (!isJsonArray(element)) {
            return null;
        }
        JsonArray array = element.getAsJsonArray();
        if (array.size() < 3) {
            return null;
        }
        return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
    }

    private static JsonArray toArray(double[] values) {
        JsonArray array = new JsonArray();
        for (double value : values) {
            array.add(value);
        }
        return array;
    }

    private static JsonObject firstPresent(Map<String, JsonObject> byName, String... names) {
        for (String name : names) {
            JsonObject bone = byName.get(name);
            if (bone != null) {
                return bone;
            }
        }
        return null;
    }

    private static JsonArray convertBones(JsonElement bonesElement) {
        List<JsonObject> bones = new ArrayList<>();
        Map<String, JsonObject> byName = new LinkedHashMap<>();
        Map<String, String> latestAlias = new HashMap<>();
        Set<String> usedNames = new HashSet<>();
        if (isJsonArray(bonesElement)) {
            for (JsonElement boneElement : bonesElement.getAsJsonArray()) {
                if (boneElement == null || !boneElement.isJsonObject()) {
                    continue;
                }
                JsonObject bone = boneElement.getAsJsonObject().deepCopy();
                normalizeBoneCubes(bone);
                String originalName = nameOf(bone);
                if (originalName == null) {
                    // 没有名字的骨骼无法参与层级修复，原样保留
                    bones.add(bone);
                    continue;
                }
                // parent 按"当前已出现的最后一个同名骨骼"解析，和后出现的改名保持一致
                String parent = parentOf(bone);
                if (parent != null) {
                    String mapped = latestAlias.get(parent);
                    if (mapped != null) {
                        bone.addProperty(PARENT, mapped);
                    }
                }
                String alias = uniqueName(originalName, usedNames);
                if (!alias.equals(originalName)) {
                    bone.addProperty(NAME, alias);
                }
                usedNames.add(alias);
                latestAlias.put(originalName, alias);
                byName.put(alias, bone);
                bones.add(bone);
            }
        }
        fixBoneHierarchy(byName);
        JsonArray result = new JsonArray();
        bones.forEach(result::add);
        return result;
    }

    /**
     * 重名骨骼不合并、不覆盖：保留全部骨骼，后出现的改成 xxx_2、xxx_3……
     */
    private static String uniqueName(String name, Set<String> usedNames) {
        if (!usedNames.contains(name)) {
            return name;
        }
        int suffix = 2;
        String candidate;
        do {
            candidate = name + "_" + suffix;
            suffix++;
        } while (usedNames.contains(candidate));
        return candidate;
    }

    private static void normalizeBoneCubes(JsonObject bone) {
        JsonElement cubesElement = bone.get(CUBES);
        if (!isJsonArray(cubesElement)) {
            return;
        }
        JsonArray cubes = new JsonArray();
        for (JsonElement cubeElement : cubesElement.getAsJsonArray()) {
            if (cubeElement != null && cubeElement.isJsonObject()) {
                cubes.add(normalizeCubeUv(cubeElement.getAsJsonObject()));
            }
        }
        bone.add(CUBES, cubes);
    }

    /**
     * TLM 的 RawGeometryTree.parseHierarchy 遇到找不到父骨骼或父子成环时会死循环，
     * 这里提前把脏层级修掉：断链/自引用降为根骨骼，环上的骨骼断开 parent。
     */
    private static void fixBoneHierarchy(Map<String, JsonObject> byName) {
        for (Map.Entry<String, JsonObject> entry : byName.entrySet()) {
            JsonObject bone = entry.getValue();
            String parent = parentOf(bone);
            if (parent != null && (parent.equals(entry.getKey()) || !byName.containsKey(parent))) {
                bone.remove(PARENT);
            }
        }
        Map<String, Boolean> visiting = new HashMap<>();
        for (String name : byName.keySet()) {
            breakBoneCycle(name, byName, visiting);
        }
    }

    private static void breakBoneCycle(String name, Map<String, JsonObject> byName, Map<String, Boolean> visiting) {
        Boolean state = visiting.get(name);
        if (Boolean.TRUE.equals(state)) {
            // 回到当前递归路径上的骨骼，说明父子成环，断开这一条边
            byName.get(name).remove(PARENT);
            return;
        }
        if (Boolean.FALSE.equals(state)) {
            return;
        }
        visiting.put(name, Boolean.TRUE);
        String parent = parentOf(byName.get(name));
        if (parent != null && byName.containsKey(parent)) {
            breakBoneCycle(parent, byName, visiting);
        }
        visiting.put(name, Boolean.FALSE);
    }

    private static String nameOf(JsonObject bone) {
        return stringValue(bone.get(NAME));
    }

    private static String parentOf(JsonObject bone) {
        return stringValue(bone.get(PARENT));
    }

    private static String stringValue(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            return null;
        }
        return element.getAsString();
    }

    /**
     * 旧模型里偶尔混入逐面 UV（对象形式的 uv）。TLM 的 GeoMesh 会直接读取 uv_size，
     * 缺省时会空指针，所以这里按基岩版规则用立方体尺寸补上；
     * 面里没有 uv 的则整个面删掉（等价于该面不绘制）。
     */
    private static JsonObject normalizeCubeUv(JsonObject cube) {
        JsonElement uvElement = cube.get(UV);
        if (uvElement == null || !uvElement.isJsonObject()) {
            // 箱型 UV，原样保留
            return cube;
        }
        JsonObject uv = uvElement.getAsJsonObject();
        double[] size = readCubeSize(cube.get(SIZE));
        for (String face : CUBE_FACES) {
            JsonElement faceElement = uv.get(face);
            if (faceElement == null || !faceElement.isJsonObject()) {
                uv.remove(face);
                continue;
            }
            JsonObject faceObject = faceElement.getAsJsonObject();
            if (!isUvPair(faceObject.get(UV))) {
                uv.remove(face);
                continue;
            }
            if (!isUvPair(faceObject.get(UV_SIZE))) {
                double[] faceSize = getFaceSize(face, size);
                JsonArray uvSize = new JsonArray();
                uvSize.add(faceSize[0]);
                uvSize.add(faceSize[1]);
                faceObject.add(UV_SIZE, uvSize);
            }
        }
        return cube;
    }

    private static boolean isJsonArray(JsonElement element) {
        return element != null && element.isJsonArray();
    }

    private static boolean isUvPair(JsonElement element) {
        return isJsonArray(element) && element.getAsJsonArray().size() >= 2;
    }

    private static double readNumber(JsonObject object, String key, double defaultValue) {
        JsonElement element = object.get(key);
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            return element.getAsDouble();
        }
        return defaultValue;
    }

    private static void copyNumber(JsonObject from, JsonObject to, String key) {
        JsonElement element = from.get(key);
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            to.add(key, element);
        }
    }

    private static void copyArray(JsonObject from, JsonObject to, String key) {
        JsonElement element = from.get(key);
        if (isJsonArray(element)) {
            to.add(key, element);
        }
    }

    private static double[] readCubeSize(JsonElement element) {
        if (isJsonArray(element) && element.getAsJsonArray().size() >= 3) {
            JsonArray array = element.getAsJsonArray();
            return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
        }
        return new double[]{1.0D, 1.0D, 1.0D};
    }

    private static double[] getFaceSize(String face, double[] size) {
        return switch (face) {
            case "north", "south" -> new double[]{size[0], size[1]};
            case "east", "west" -> new double[]{size[2], size[1]};
            default -> new double[]{size[0], size[2]};
        };
    }

    public static boolean isOld(JsonObject json){
        try {
            return json.has("format_version") && FormatVersion.forValue(json.get("format_version").getAsString()) == FormatVersion.LEGACY;
        } catch (Exception e) {
            return false;
        }
    }

    public static void clearJsAnim(MaidModelInfo info){
        var newAnim = new ArrayList<ResourceLocation>();
        var info1 = (MaidModelInfoAccessor)info;
        for (ResourceLocation anim: info.getAnimation())
            if(!anim.getPath().endsWith(".js"))
                newAnim.add(anim);
        info1.setAnimation(Collections.unmodifiableList(newAnim));
    }
}
