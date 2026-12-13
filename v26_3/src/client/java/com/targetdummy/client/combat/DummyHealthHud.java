package com.targetdummy.client.combat;

import com.targetdummy.TargetDummyEntity;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.util.Locale;

/**
 * 准心对着训练假人时，在准心下方显示它的实时血条与血量数值。
 * 文本在 tick 阶段组装并缓存宽度，血条比例渲染时实时读取。
 */
public final class DummyHealthHud {
    private static final int BAR_WIDTH = 100;
    private static final int BAR_HEIGHT = 7;

    private final CombatConfig config;
    private TargetDummyEntity target;
    private Component hpText;
    private int hpTextWidth;
    private float lastHealth = Float.NaN;
    private float lastMaxHealth = Float.NaN;

    public DummyHealthHud(CombatConfig config) {
        this.config = config;
    }

    public void tick(Minecraft mc) {
        Entity entity = mc.crosshairPickEntity;
        if (this.config.showDummyHealth && entity instanceof TargetDummyEntity dummy) {
            this.target = dummy;
            float health = dummy.getHealth();
            float max = dummy.getMaxHealth();
            // 血量没变就不重建文本/量宽
            if (health != this.lastHealth || max != this.lastMaxHealth) {
                this.lastHealth = health;
                this.lastMaxHealth = max;
                this.hpText = Component.literal(String.format(Locale.ROOT, "%.1f / %.1f", health, max));
                this.hpTextWidth = mc.font.width(this.hpText);
            }
        } else {
            this.target = null;
        }
    }

    public void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        if (this.target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;

        float max = Math.max(1.0f, this.target.getMaxHealth());
        float ratio = Math.max(0.0f, Math.min(1.0f, this.target.getHealth() / max));
        int barX = cx - BAR_WIDTH / 2;
        int barY = cy + 58;

        // 底 + 边框 + 按比例的活血条
        graphics.fill(barX - 1, barY - 1, barX + BAR_WIDTH + 1, barY + BAR_HEIGHT + 1, 0xFF202020);
        graphics.fill(barX, barY, barX + BAR_WIDTH, barY + BAR_HEIGHT, 0xFF000000);
        int fillColor = ratio > 0.6f ? 0xFF55FF55 : ratio > 0.3f ? 0xFFFFAA00 : 0xFFFF4444;
        graphics.fill(barX, barY, barX + Math.round(BAR_WIDTH * ratio), barY + BAR_HEIGHT, fillColor);

        graphics.text(font, this.hpText, cx - this.hpTextWidth / 2, barY + BAR_HEIGHT + 3, 0xFFFFFFFF, true);
    }
}