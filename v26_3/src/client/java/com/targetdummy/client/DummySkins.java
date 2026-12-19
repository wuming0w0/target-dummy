package com.targetdummy.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 客户端皮肤缓存：按正版玩家名异步拉取皮肤并缓存，下载中或失败返回 null（渲染器回退默认僵尸外观）。
 */
public final class DummySkins {
    private static final Map<String, CompletableFuture<PlayerSkin>> CACHE = new HashMap<>();

    private DummySkins() {
    }

    public static PlayerSkin get(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        CompletableFuture<PlayerSkin> future = CACHE.get(name);
        if (future == null) {
            if (CACHE.size() > 64) {
                CACHE.clear();
            }
            future = Minecraft.getInstance().playerSkinRenderCache()
                    .lookup(ResolvableProfile.createUnresolved(name))
                    .thenApply(optional -> optional
                            .map(PlayerSkinRenderCache.RenderInfo::playerSkin)
                            .orElse(null))
                    .exceptionally(error -> null);
            CACHE.put(name, future);
        }
        return future.getNow(null);
    }
}
