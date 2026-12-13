package com.targetdummy.client.combat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.targetdummy.client.Colors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 准心周围的伤害数字（HUD）。普通伤害浅金色，暴击橙红且更大。
 * 弹出缩放 + 上飘 + 淡出，带随机横向偏移避免重叠。
 */
public final class CrosshairNumbers {
    private final CombatConfig config;
    private final List<Num> active = new ArrayList<>();

    public CrosshairNumbers(CombatConfig config) {
        this.config = config;
    }

    public void spawn(int entityId, float amount, boolean crit) {
        // 合并开关打开时，同一目标存活的数字直接累加，不再新弹一个
        if (this.config.mergeDamage) {
            for (Num n : this.active) {
                if (n.entityId == entityId) {
                    n.amount += amount;
                    n.crit |= crit;
                    n.age = 0;
                    this.retext(n);
                    return;
                }
            }
        }
        if (active.size() >= config.maxNumbers) {
            active.remove(0);
        }
        Num n = new Num();
        n.entityId = entityId;
        n.amount = amount;
        n.crit = crit;
        n.age = 0;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        n.offsetX = (float) rng.nextDouble(-28, 28);
        n.offsetY = (float) rng.nextDouble(-4, 12);
        this.retext(n);
        active.add(n);
    }

    private void retext(Num n) {
        n.text = Component.literal(trim(n.amount));
        // 在 tick 阶段量好宽度，渲染阶段只做绘制
        n.textWidth = Minecraft.getInstance().font.width(n.text);
    }

    public void tick() {
        active.removeIf(n -> ++n.age >= config.lifetimeTicks);
    }

    public void render(GuiGraphics graphics, float partial) {
        if (active.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;
        float life = Math.max(1, config.lifetimeTicks);

        for (Num n : active) {
            float progress = Math.min(1.0f, (n.age + partial) / life);
            float pop = progress < 0.15f ? 0.5f + 0.6f * (progress / 0.15f)
                    : progress < 0.3f ? 1.1f - 0.1f * ((progress - 0.15f) / 0.15f) : 1.0f;
            float rise = progress * 16.0f;
            float alpha = progress < 0.6f ? 1.0f : 1.0f - (progress - 0.6f) / 0.4f;
            float s = config.scale * (n.crit ? 1.5f : 1.0f) * pop;
            int color = Colors.argb(alpha, n.crit ? config.colorCrit : config.colorNormal);

            float x = cx + n.offsetX;
            float y = cy + n.offsetY - rise;

            PoseStack pose = graphics.pose();
            pose.pushPose();
            pose.translate(x, y, 0.0f);
            pose.scale(s, s, 1.0f);
            graphics.drawString(font, n.text, Math.round(-n.textWidth / 2.0f), 0, color, true);
            pose.popPose();
        }
    }

    private static String trim(float amount) {
        if (amount == Math.floor(amount)) {
            return String.valueOf((int) amount);
        }
        return String.format(Locale.ROOT, "%.1f", amount);
    }

    private static final class Num {
        int entityId;
        float amount;
        Component text;
        float textWidth;
        boolean crit;
        int age;
        float offsetX;
        float offsetY;
    }
}
