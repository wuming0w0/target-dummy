package com.targetdummy.client;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 1.20.1 的皮肤加载：DummySkins 已在 IO 线程查好皮肤地址和宽/瘦模型，
 * 这里回到客户端主线程用 SkinManager.registerTexture 登记贴图（外观加载期间先显示默认皮肤）。
 */
final class SkinLookup {
    private SkinLookup() {
    }

    static CompletableFuture<DummySkins.Skin> load(String name, UUID uuid, DummySkins.SkinData data) {
        CompletableFuture<DummySkins.Skin> result = new CompletableFuture<>();
        if (data == null) {
            result.complete(null);
            return result;
        }
        Minecraft.getInstance().execute(() -> {
            try {
                Map<String, String> metadata = new HashMap<>();
                if (data.slim()) {
                    metadata.put("model", "slim");
                }
                MinecraftProfileTexture texture = new MinecraftProfileTexture(data.url(), metadata);
                ResourceLocation location = Minecraft.getInstance().getSkinManager()
                        .registerTexture(texture, MinecraftProfileTexture.Type.SKIN);
                result.complete(location == null ? null : new DummySkins.Skin(location, data.slim()));
            } catch (RuntimeException e) {
                result.complete(null);
            }
        });
        return result;
    }
}
