package com.targetdummy.client;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.PlayerSkin;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 1.21.1 的皮肤加载：先查会话服拿到 textures 属性，塞进 GameProfile 再交给原版 SkinManager.getOrLoad
 * （getOrLoad 只读 profile 自带的 textures 属性，不联网；没有它就会回退默认皮肤）。
 * 本方法在 DummySkins 的 IO 线程上被调用，贴图登记由 SkinManager 自己切回主线程完成。
 */
final class SkinLookup {
    private SkinLookup() {
    }

    static CompletableFuture<DummySkins.Skin> load(String name, UUID uuid) {
        DummySkins.SkinData data = DummySkins.fetchSkinData(uuid);
        if (data == null) {
            return CompletableFuture.completedFuture(null);
        }
        GameProfile profile = new GameProfile(uuid, name);
        profile.getProperties().put("textures", new Property("textures", data.texturesValue()));
        return Minecraft.getInstance().getSkinManager()
                .getOrLoad(profile)
                .thenApply(skin -> skin == null ? null
                        : new DummySkins.Skin(skin.texture(), skin.model() == PlayerSkin.Model.SLIM))
                .exceptionally(error -> null);
    }
}
