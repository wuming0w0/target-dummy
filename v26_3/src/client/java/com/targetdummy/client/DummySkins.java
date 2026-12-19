package com.targetdummy.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端皮肤缓存：按正版玩家名异步拉取皮肤并缓存，下载中或失败返回 null（渲染器回退默认僵尸外观）。
 *
 * <p>玩家名大小写不敏感共用缓存；查询失败不再把 null 永久留在缓存里，
 * 而是按 10 秒起指数退避（最长 5 分钟）后重试，避免一次临时失败整局都没皮肤。
 */
public final class DummySkins {
    private static final long BASE_RETRY_MS = 10_000L;
    private static final long MAX_RETRY_MS = 300_000L;
    private static final int MAX_CACHE_ENTRIES = 64;

    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();

    private static final class Entry {
        final CompletableFuture<PlayerSkin> future;
        volatile int failures;
        volatile long retryAfterMs;

        Entry(CompletableFuture<PlayerSkin> future) {
            this.future = future;
        }
    }

    private DummySkins() {
    }

    public static PlayerSkin get(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        String key = name.toLowerCase(Locale.ROOT);
        Entry entry = CACHE.get(key);
        if (entry == null || (entry.retryAfterMs != 0L && System.currentTimeMillis() >= entry.retryAfterMs)) {
            if (entry == null && CACHE.size() >= MAX_CACHE_ENTRIES) {
                CACHE.clear();
            }
            entry = start(name, key);
        }
        PlayerSkin skin = entry.future.getNow(null);
        if (skin != null) {
            entry.failures = 0;
            entry.retryAfterMs = 0L;
        }
        return skin;
    }

    private static Entry start(String name, String key) {
        CompletableFuture<PlayerSkin> future = Minecraft.getInstance().playerSkinRenderCache()
                .lookup(ResolvableProfile.createUnresolved(name))
                .thenApply(optional -> optional
                        .map(PlayerSkinRenderCache.RenderInfo::playerSkin)
                        .orElse(null))
                .exceptionally(error -> null);
        Entry entry = new Entry(future);
        CACHE.put(key, entry);
        future.whenComplete((skin, error) -> {
            if (skin == null) {
                entry.failures++;
                long delay = Math.min(MAX_RETRY_MS, BASE_RETRY_MS << Math.min(entry.failures - 1, 5));
                entry.retryAfterMs = System.currentTimeMillis() + delay;
            }
        });
        return entry;
    }
}
