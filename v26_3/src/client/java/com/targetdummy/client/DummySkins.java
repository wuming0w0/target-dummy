package com.targetdummy.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 客户端皮肤缓存：按正版玩家名异步拉取皮肤并缓存，下载中或失败返回 null（渲染器回退默认僵尸外观）。
 *
 * <p>玩家名大小写不敏感共用缓存；查询失败按 10 秒起指数退避（最长 5 分钟）后重试，避免一次临时失败整局都没皮肤。
 * 失败次数与退避时间保留在缓存条目上，重试不会再创建新条目把退避状态清零。
 * 超过上限按 LRU 淘汰最久没用的条目，不再整体清空。
 */
public final class DummySkins {
    private static final long BASE_RETRY_MS = 10_000L;
    private static final long MAX_RETRY_MS = 300_000L;
    private static final int MAX_CACHE_ENTRIES = 64;

    /** 访问顺序的 LRU 缓存，全部读写都同步在 CACHE 锁上（下载回调只在初始化时异步，之后只改 entry） */
    private static final Map<String, Entry> CACHE = new LinkedHashMap<>(16, 0.75f, true);

    private static final class Entry {
        volatile PlayerSkin result;
        volatile boolean loading;
        volatile int failures;
        volatile long retryAfterMs;
    }

    private DummySkins() {
    }

    public static PlayerSkin get(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        String key = name.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        Entry entry;
        boolean start = false;
        synchronized (CACHE) {
            entry = CACHE.get(key);
            if (entry == null) {
                if (CACHE.size() >= MAX_CACHE_ENTRIES) {
                    Iterator<Map.Entry<String, Entry>> oldest = CACHE.entrySet().iterator();
                    if (oldest.hasNext()) {
                        oldest.next();
                        oldest.remove();
                    }
                }
                entry = new Entry();
                CACHE.put(key, entry);
            }
            if (entry.result != null) {
                return entry.result;
            }
            if (!entry.loading && now >= entry.retryAfterMs) {
                entry.loading = true;
                start = true;
            }
        }
        if (start) {
            startLookup(name, entry);
        }
        return entry.result;
    }

    /** 发起一次异步查询；失败次数保留在缓存条目上，实现真正的指数退避（10 秒起，最长 5 分钟） */
    private static void startLookup(String name, Entry entry) {
        CompletableFuture<PlayerSkin> future = Minecraft.getInstance().playerSkinRenderCache()
                .lookup(ResolvableProfile.createUnresolved(name))
                .thenApply(optional -> optional
                        .map(PlayerSkinRenderCache.RenderInfo::playerSkin)
                        .orElse(null))
                .exceptionally(error -> null);
        future.whenComplete((skin, error) -> {
            synchronized (entry) {
                entry.loading = false;
                if (skin != null) {
                    entry.result = skin;
                    entry.failures = 0;
                    entry.retryAfterMs = 0L;
                } else {
                    entry.failures = Math.min(entry.failures + 1, 31);
                    long delay = Math.min(MAX_RETRY_MS,
                            BASE_RETRY_MS << Math.min(entry.failures - 1, 5));
                    entry.retryAfterMs = System.currentTimeMillis() + delay;
                }
            }
        });
    }
}
