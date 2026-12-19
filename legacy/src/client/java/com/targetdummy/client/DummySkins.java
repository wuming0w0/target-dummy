package com.targetdummy.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 客户端皮肤缓存（1.20.1 / 1.21.1 共用）：按正版玩家名异步解析 UUID 与皮肤，
 * 各版本登记贴图的方式不同，放在各自版本的 SkinLookup 里。
 * 下载中或失败返回 null，渲染器回退默认僵尸外观；失败后 10 秒再重试。
 */
public final class DummySkins {
    public record Skin(ResourceLocation texture, boolean slim) {
    }

    record SkinData(String url, boolean slim, String texturesValue) {
    }

    private static final Map<String, Entry> CACHE = new HashMap<>();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "targetdummy-skin");
        thread.setDaemon(true);
        return thread;
    });

    private static final class Entry {
        volatile Skin result;
        volatile boolean loading;
        volatile long retryAfterMs;
    }

    private DummySkins() {
    }

    public static Skin get(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        Entry entry;
        synchronized (CACHE) {
            entry = CACHE.get(name);
            if (entry == null) {
                if (CACHE.size() > 64) {
                    CACHE.clear();
                }
                entry = new Entry();
                CACHE.put(name, entry);
            }
        }
        Skin skin = entry.result;
        if (skin != null) {
            return skin;
        }
        synchronized (entry) {
            if (entry.loading) {
                return null;
            }
            if (System.currentTimeMillis() < entry.retryAfterMs) {
                return null;
            }
            entry.loading = true;
        }
        Entry target = entry;
        CompletableFuture.supplyAsync(() -> lookupUuid(name), IO)
                .thenCompose(uuid -> uuid == null
                        ? CompletableFuture.completedFuture(null)
                        : SkinLookup.load(name, uuid))
                .exceptionally(error -> null)
                .whenComplete((loaded, error) -> {
                    synchronized (target) {
                        target.loading = false;
                        if (loaded != null) {
                            target.result = loaded;
                        } else {
                            target.retryAfterMs = System.currentTimeMillis() + 10_000L;
                        }
                    }
                });
        return null;
    }

    /** 正版名 → UUID，失败返回 null */
    private static UUID lookupUuid(String name) {
        JsonObject json = getJson("https://api.minecraftservices.com/minecraft/profile/lookup/name/" + name);
        if (json == null) {
            json = getJson("https://api.mojang.com/users/profiles/minecraft/" + name);
        }
        if (json == null || !json.has("id")) {
            return null;
        }
        try {
            String id = json.get("id").getAsString();
            return UUID.fromString(id.replaceFirst(
                    "(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** UUID → 皮肤下载地址与宽/瘦模型（1.20.1 端直接登记贴图时用），失败返回 null */
    static SkinData fetchSkinData(UUID uuid) {
        String id = uuid.toString().replace("-", "");
        JsonObject json = getJson("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
        if (json == null || !json.has("properties") || !json.get("properties").isJsonArray()) {
            return null;
        }
        for (var element : json.getAsJsonArray("properties")) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject property = element.getAsJsonObject();
            if (!property.has("name") || !"textures".equalsIgnoreCase(property.get("name").getAsString())) {
                continue;
            }
            try {
                String rawValue = property.get("value").getAsString();
                String decoded = new String(
                        Base64.getDecoder().decode(rawValue),
                        StandardCharsets.UTF_8);
                JsonObject root = JsonParser.parseString(decoded).getAsJsonObject();
                if (!root.has("textures") || !root.get("textures").isJsonObject()) {
                    continue;
                }
                JsonObject textures = root.getAsJsonObject("textures");
                if (!textures.has("SKIN") || !textures.get("SKIN").isJsonObject()) {
                    continue;
                }
                JsonObject skin = textures.getAsJsonObject("SKIN");
                if (!skin.has("url")) {
                    continue;
                }
                boolean slim = false;
                if (skin.has("metadata") && skin.get("metadata").isJsonObject()) {
                    JsonObject metadata = skin.getAsJsonObject("metadata");
                    slim = metadata.has("model")
                            && "slim".equalsIgnoreCase(metadata.get("model").getAsString());
                }
                return new SkinData(skin.get("url").getAsString(), slim, rawValue);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    private static JsonObject getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                return null;
            }
            var parsed = JsonParser.parseString(response.body());
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }
}
