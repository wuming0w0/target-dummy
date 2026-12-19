package com.targetdummy.common;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 准心伤害数字的纯数据模型：合并、生命周期、随机偏移，以及上飘/淡出/缩放的动画参数。
 * 各版本只负责把文本量宽并画到屏幕上。
 */
public final class CrosshairModel {
    public static final class Entry {
        public int entityId;
        public float amount;
        public float raw;
        public boolean rawComplete;
        public boolean crit;
        public int age;
        public float offsetX;
        public float offsetY;
        public String amountText = "";
        public String detailText;
        public float textWidth;
        public float detailWidth;
        public boolean dirty = true;
    }

    private final List<Entry> active = new ArrayList<>();

    public List<Entry> entries() {
        return active;
    }

    public void spawn(int entityId, float amount, boolean crit, float baseDamage,
                      boolean merge, int maxNumbers, boolean showDetail) {
        if (merge) {
            for (Entry n : active) {
                if (n.entityId == entityId) {
                    n.amount += amount;
                    n.raw += baseDamage;
                    if (baseDamage <= 0.0f) {
                        n.rawComplete = false;
                    }
                    n.crit |= crit;
                    n.age = 0;
                    retext(n, showDetail);
                    return;
                }
            }
        }
        if (active.size() >= maxNumbers) {
            active.remove(0);
        }
        Entry n = new Entry();
        n.entityId = entityId;
        n.amount = amount;
        n.raw = baseDamage;
        n.rawComplete = baseDamage > 0.0f;
        n.crit = crit;
        n.age = 0;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        n.offsetX = (float) rng.nextDouble(-28, 28);
        n.offsetY = (float) rng.nextDouble(-4, 12);
        retext(n, showDetail);
        active.add(n);
    }

    private static void retext(Entry n, boolean showDetail) {
        n.amountText = NumFormat.trim(n.amount);
        n.detailText = null;
        if (showDetail && n.rawComplete && n.raw > 0.0f && n.raw >= n.amount - 0.05f) {
            float reduced = n.raw - n.amount;
            n.detailText = reduced > 0.05f
                    ? "原始 " + NumFormat.trim(n.raw) + " · 减免 " + NumFormat.trim(reduced)
                    : "原始 " + NumFormat.trim(n.raw);
        }
        n.dirty = true;
    }

    public void tick(int lifetimeTicks) {
        active.removeIf(n -> ++n.age >= lifetimeTicks);
    }

    public static float progress(Entry n, float partial, int lifetimeTicks) {
        float life = Math.max(1, lifetimeTicks);
        return Math.min(1.0f, (n.age + partial) / life);
    }

    public static float pop(float progress) {
        return progress < 0.15f ? 0.5f + 0.6f * (progress / 0.15f)
                : progress < 0.3f ? 1.1f - 0.1f * ((progress - 0.15f) / 0.15f) : 1.0f;
    }

    public static float rise(float progress) {
        return progress * 16.0f;
    }

    public static float alpha(float progress) {
        return progress < 0.6f ? 1.0f : 1.0f - (progress - 0.6f) / 0.4f;
    }

    public static float size(float progress, boolean crit, float scale) {
        return scale * (crit ? 1.5f : 1.0f) * pop(progress);
    }

    public static float detailSize(float progress, float scale) {
        return scale * 0.75f * pop(progress);
    }

    public static float detailY(float y, float mainSize) {
        return y + 9.0f * mainSize + 2.0f;
    }
}
