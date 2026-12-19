package com.targetdummy.common;

import java.util.Map;

/**
 * 假人药水效果的同步串格式：{@code "minecraft:resistance=2,mymod:blessing=1"}。
 * 统一 id 归一化、等级读取与格式化，保证服务端实体、三端同步串和客户端面板理解一致。
 */
public final class DummyEffectsData {
    /** 面板可设置的最高等级（IV 级） */
    public static final int MAX_LEVEL = 4;
    /** 「清除全部效果」的保留 id，合法效果 id 不含 *，不会冲突 */
    public static final String CLEAR_ALL = "*";

    private DummyEffectsData() {
    }

    /** 没写命名空间的效果 id 补上 minecraft: 前缀；null 视为空串 */
    public static String normalizeId(String id) {
        if (id == null) {
            return "";
        }
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    /** 把开关等级限制在 0..MAX_LEVEL */
    public static int clampLevel(int level) {
        return Math.max(0, Math.min(level, MAX_LEVEL));
    }

    /** 从同步串里读某个效果当前的等级（1 起），没有或格式不对返回 0 */
    public static int parseLevel(String data, String id) {
        if (data == null || data.isEmpty() || id == null || id.isEmpty()) {
            return 0;
        }
        String wanted = normalizeId(id);
        for (String part : data.split(",")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).equals(wanted)) {
                try {
                    return Integer.parseInt(part.substring(eq + 1));
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 0;
    }

    /** 把「效果 id → 等级」格式化成稳定排序的同步串（按 id 字典序，空表返回空串） */
    public static String format(Map<String, Integer> levels) {
        if (levels == null || levels.isEmpty()) {
            return "";
        }
        String[] entries = new String[levels.size()];
        int i = 0;
        for (Map.Entry<String, Integer> entry : levels.entrySet()) {
            entries[i++] = entry.getKey() + "=" + entry.getValue();
        }
        java.util.Arrays.sort(entries);
        return String.join(",", entries);
    }
}
