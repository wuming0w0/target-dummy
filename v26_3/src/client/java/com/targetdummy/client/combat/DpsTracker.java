package com.targetdummy.client.combat;

import com.targetdummy.common.DpsModel;
import com.targetdummy.common.NumFormat;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;

import java.util.Locale;

/**
 * 打桩 DPS 统计（26.3 渲染层）。数学在共享的 {@link DpsModel} 里，本类只负责
 * 在 tick 阶段组装并缓存文本宽度，render pass 内不做字体测量。准心下方两行显示。
 */
public final class DpsTracker {
    private static final int COLOR_DPS = 0xFFFFFFFF;
    private static final int COLOR_SUB = 0xFFAAAAAA;

    private final CombatConfig config;
    private final DpsModel model = new DpsModel();

    private Component line1;
    private Component line2;
    private int line1Width;
    private int line2Width;
    private int lastDpsKey;
    private int lastTotalKey;
    private int lastPeakKey;
    private int lastElapsedKey;
    private int lastHits;
    private boolean displayCached;

    public DpsTracker(CombatConfig config) {
        this.config = config;
    }

    public void recordHit(float damage) {
        this.model.recordHit(damage);
    }

    public void tick(Minecraft mc) {
        this.model.tick(mc.level != null && mc.player != null, this.config.dpsResetTicks);
        this.updateDisplay();
    }

    private void updateDisplay() {
        if (!this.model.hasData() || !this.config.showDps) {
            this.line1 = null;
            this.line2 = null;
            this.displayCached = false;
            return;
        }
        DpsModel.Snapshot s = this.model.sample();
        int dpsKey = Math.round(s.dps() * 10.0f);
        int totalKey = Math.round(s.total() * 10.0f);
        int peakKey = Math.round(s.peak() * 10.0f);
        int elapsedKey = Math.round(s.elapsed() * 10.0f);
        if (this.displayCached && dpsKey == this.lastDpsKey && totalKey == this.lastTotalKey
                && peakKey == this.lastPeakKey && elapsedKey == this.lastElapsedKey && s.hits() == this.lastHits) {
            return;
        }
        this.lastDpsKey = dpsKey;
        this.lastTotalKey = totalKey;
        this.lastPeakKey = peakKey;
        this.lastElapsedKey = elapsedKey;
        this.lastHits = s.hits();
        this.displayCached = true;

        Font font = Minecraft.getInstance().font;
        this.line1 = Component.literal(String.format(Locale.ROOT, "%.1f DPS", s.dps()));
        String sub = String.format(Locale.ROOT, "总伤 %s · 峰值 %.1f · %.1fs · 命中 %d · 均击 %.1f",
                NumFormat.trim(s.total()), s.peak(), s.elapsed(), s.hits(), s.average());
        int maxWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth() - 16;
        if (font.width(sub) > maxWidth) {
            sub = font.plainSubstrByWidth(sub, maxWidth);
        }
        this.line2 = Component.literal(sub);
        this.line1Width = font.width(this.line1);
        this.line2Width = font.width(this.line2);
    }

    public void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (this.line1 == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;

        Matrix3x2fStack pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(cx, cy + 26);
        pose.scale(1.3f * this.config.scale, 1.3f * this.config.scale);
        graphics.text(font, this.line1, Math.round(-this.line1Width / 2.0f), 0, COLOR_DPS, true);
        // 第二行放在同一缩放坐标系里，缩放调大时不会和第一行重叠
        graphics.text(font, this.line2, Math.round(-this.line2Width / 2.0f), 12, COLOR_SUB, true);
        pose.popMatrix();
    }
}