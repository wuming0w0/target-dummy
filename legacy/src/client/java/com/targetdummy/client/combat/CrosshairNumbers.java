package com.targetdummy.client.combat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.targetdummy.client.Colors;
import com.targetdummy.common.CrosshairModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 准心周围的伤害数字（HUD）。普通伤害浅金色，暴击橙红且更大。
 * 数据与动画参数在共享的 {@link CrosshairModel} 里，本类只负责量宽与绘制。
 */
public final class CrosshairNumbers {
    private final CombatConfig config;
    private final CrosshairModel model = new CrosshairModel();
    // 文本组件按 Entry 缓存：每帧重复 new Component 会产生大量临时对象，渲染阶段直接用缓存
    private final Map<CrosshairModel.Entry, Component> amountTexts = new IdentityHashMap<>();
    private final Map<CrosshairModel.Entry, Component> detailTexts = new IdentityHashMap<>();

    public CrosshairNumbers(CombatConfig config) {
        this.config = config;
    }

    public void spawn(int entityId, float amount, boolean crit, float baseDamage) {
        model.spawn(entityId, amount, crit, baseDamage,
                config.mergeDamage, config.maxNumbers, config.showDamageDetail);
        this.measure();
    }

    /** 在 tick 阶段量好新文本的宽度并缓存组件，渲染阶段只做绘制 */
    private void measure() {
        Font font = Minecraft.getInstance().font;
        for (CrosshairModel.Entry n : model.entries()) {
            if (!n.dirty) {
                continue;
            }
            Component amount = Component.literal(n.amountText);
            this.amountTexts.put(n, amount);
            n.textWidth = font.width(amount);
            if (n.detailText == null) {
                this.detailTexts.remove(n);
                n.detailWidth = 0.0f;
            } else {
                Component detail = Component.literal(n.detailText);
                this.detailTexts.put(n, detail);
                n.detailWidth = font.width(detail);
            }
            n.dirty = false;
        }
        // 已被移除 / 挤掉的数字一并清掉缓存引用，避免 map 越攒越大
        Set<CrosshairModel.Entry> alive = Collections.newSetFromMap(new IdentityHashMap<>());
        alive.addAll(model.entries());
        this.amountTexts.keySet().retainAll(alive);
        this.detailTexts.keySet().retainAll(alive);
    }

    public void tick() {
        model.tick(config.lifetimeTicks);
        this.measure();
    }

    public void render(GuiGraphics graphics, float partial) {
        if (model.entries().isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;

        for (CrosshairModel.Entry n : model.entries()) {
            float progress = CrosshairModel.progress(n, partial, config.lifetimeTicks);
            float rise = CrosshairModel.rise(progress);
            float alpha = CrosshairModel.alpha(progress);
            float s = CrosshairModel.size(progress, n.crit, config.scale);
            int color = Colors.argb(alpha, n.crit ? config.colorCrit : config.colorNormal);

            float x = cx + n.offsetX;
            float y = cy + n.offsetY - rise;

            Component amountText = this.amountTexts.get(n);
            if (amountText == null) {
                amountText = Component.literal(n.amountText);
                this.amountTexts.put(n, amountText);
            }
            PoseStack pose = graphics.pose();
            pose.pushPose();
            pose.translate(x, y, 0.0f);
            pose.scale(s, s, 1.0f);
            graphics.drawString(font, amountText, Math.round(-n.textWidth / 2.0f), 0, color, true);
            pose.popPose();

            if (n.detailText != null && config.showDamageDetail) {
                Component detailText = this.detailTexts.get(n);
                if (detailText == null) {
                    detailText = Component.literal(n.detailText);
                    this.detailTexts.put(n, detailText);
                }
                float ds = CrosshairModel.detailSize(progress, config.scale);
                int dcolor = Colors.argb(alpha, 0xB0B0B0);
                pose.pushPose();
                pose.translate(x, CrosshairModel.detailY(y, s), 0.0f);
                pose.scale(ds, ds, 1.0f);
                graphics.drawString(font, detailText, Math.round(-n.detailWidth / 2.0f), 0, dcolor, true);
                pose.popPose();
            }
        }
    }
}
