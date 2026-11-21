package com.gly091020.winefoxlittlemaidfix.mixin;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.raw.pojo.Converter;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.raw.pojo.RawGeoModel;
import com.gly091020.winefoxlittlemaidfix.util.GeoModelConverter;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

@Mixin(Converter.class)
public class ConverterMixin {
    @Shadow
    @Final
    private static Gson GSON;

    @Inject(method = "fromInputStream", at = @At("HEAD"), cancellable = true)
    private static void convertIS(InputStream stream, CallbackInfoReturnable<RawGeoModel> cir) {
        JsonObject jsonObject = GSON.fromJson(new JsonReader(new InputStreamReader(stream, StandardCharsets.UTF_8)), JsonObject.class);
        // 旧版走结构转换，新版也要过一次以补齐 Gecko 定位器锚点
        cir.setReturnValue(GeoModelConverter.convert(jsonObject));
    }

    @Inject(method = "fromJsonString", at = @At("HEAD"), cancellable = true)
    private static void convertString(String json, CallbackInfoReturnable<RawGeoModel> cir) {
        cir.setReturnValue(GeoModelConverter.convert(GSON.fromJson(json, JsonObject.class)));
    }
}
