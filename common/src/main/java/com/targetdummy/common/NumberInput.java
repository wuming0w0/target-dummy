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
            return Float.parseFloat(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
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
