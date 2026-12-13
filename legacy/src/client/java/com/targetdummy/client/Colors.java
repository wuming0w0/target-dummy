package com.targetdummy.client;

/** 颜色小工具：把 0-1 的透明度与 0xRRGGBB 合成 ARGB 整数（1.20.1 / 1.21.1 都没有 ARGB 工具类）。 */
public final class Colors {
    private Colors() {
    }

    public static int argb(float alpha, int rgb) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255.0f)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
