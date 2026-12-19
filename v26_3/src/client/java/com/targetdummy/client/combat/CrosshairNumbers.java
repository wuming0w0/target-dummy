package com.targetdummy.client.combat;

import com.targetdummy.common.CrosshairModel;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import org.joml.Matrix3x2fStack;

/**
 * 准心周围的伤害数字（HUD）。普通伤害浅金色，暴击橙红且更大。
 * 数据与动画参数在共享的 {@link CrosshairModel} 里，本类只负责量宽与绘制。
 */
public final class CrosshairNumbers {
    private final CombatConfig config;
    private final CrosshairModel model = new CrosshairModel();

    public CrosshairNumbers(CombatConfig config) {
        this.config = config;
    }

    public void spawn(int entityId, float amount, boolean crit, float baseDamage) {
        model.spawn(entityId, amount, crit, baseDamage,
                config.mergeDamage, config.maxNumbers, config.showDamageDetail);
        this.measure();
    }

    // 在 tick 阶段量好宽度：渲染阶段现场烘焙新字形会在 26.3 管线里崩溃
    private void measure() {
        Font font = Minecraft.getInstance().font;
        for (CrosshairModel.Entry n : model.entries()) {
            if (!n.dirty) {
                continue;
            }
            n.textWidth = font.width(Component.literal(n.amountText));
            n.detailWidth = n.detailText == null ? 0.0f : font.width(Component.literal(n.detailText));
            n.dirty = false;
        }
    }

    public void tick() {
        model.tick(config.lifetimeTicks);
        this.measure();
    }

    public void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (model.entries().isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        float partial = delta.getGameTimeDeltaPartialTick(false);
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;

        for (CrosshairModel.Entry n : model.entries()) {
            float progress = CrosshairModel.progress(n, partial, config.lifetimeTicks);
            float rise = CrosshairModel.rise(progress);
            float alpha = CrosshairModel.alpha(progress);
            float s = CrosshairModel.size(progress, n.crit, config.scale);
            int color = ARGB.color(alpha, n.crit ? config.colorCrit : config.colorNormal);

            float x = cx + n.offsetX;
            float y = cy + n.offsetY - rise;

            Matrix3x2fStack pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(x, y);
            pose.scale(s, s);
            graphics.text(font, Component.literal(n.amountText), Math.round(-n.textWidth / 2.0f), 0, color, true);
            pose.popMatrix();

            if (n.detailText != null && config.showDamageDetail) {
                float ds = CrosshairModel.detailSize(progress, config.scale);
                int dcolor = ARGB.color(alpha, 0xB0B0B0);
                pose.pushMatrix();
                pose.translate(x, CrosshairModel.detailY(y, s));
                pose.scale(ds, ds);
                graphics.text(font, Component.literal(n.detailText), Math.round(-n.detailWidth / 2.0f), 0, dcolor, true);
                pose.popMatrix();
            }
        }
    }
}
