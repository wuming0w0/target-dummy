package com.targetdummy.common;

/** 面板文本框的数值解析：解析失败时回退到默认值，避免空串/手滑输入导致界面崩溃。 */
public final class NumberInput {
    private NumberInput() {
    }

    public static float parseFloat(String text, float fallback) {
        if (text == null) {
            return fallback;
        }
        try {
            float value = Float.parseFloat(text.trim());
            // 面板输入框允许输入任意字符，"NaN"/"Infinity" 会被 Float.parseFloat 接受，
            // 不拦下来就会把 NaN 送进属性 / 渲染参数，所以非有限值一律当输入失败处理
            return Float.isFinite(value) ? value : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 把数值夹到允许范围；NaN 回退到下限（面板与网络层统一用这一套范围） */
    public static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }

    public static int parseInt(String text, int fallback) {
        if (text == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
