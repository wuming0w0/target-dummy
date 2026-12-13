package com.targetdummy.client.combat;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 世界内的回血数字：绿色「+数值」，从敌人头顶上方飘出，上飘 + 淡出。
 * 沿用 26.3 的世界内 submitText 渲染（已验证可用，支持缩放与透明度）。
 */
public final class HealNumbers {
    private final CombatConfig config;
    private final List<Num> active = new ArrayList<>();

    public HealNumbers(CombatConfig config) {
        this.config = config;
    }

    public void spawn(int entityId, Vec3 pos, float amount) {
        // 合并开关打开时，同一目标存活的回血数字直接累加，并跟随最新头顶位置
        if (this.config.mergeHealing) {
            for (Num n : this.active) {
                if (n.entityId == entityId) {
                    n.amount += amount;
                    n.age = 0;
                    n.x = pos.x;
                    n.y = pos.y;
                    n.z = pos.z;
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
        n.x = pos.x;
        n.y = pos.y;
        n.z = pos.z;
        n.age = 0;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        n.jitterX = (float) rng.nextDouble(-0.3, 0.3);
        n.jitterZ = (float) rng.nextDouble(-0.3, 0.3);
        this.retext(n);
        active.add(n);
    }

    private void retext(Num n) {
        n.text = Component.literal("+" + trim(n.amount));
        n.textWidth = Minecraft.getInstance().font.width(n.text);
    }

    public void tick() {
        active.removeIf(n -> ++n.age >= config.lifetimeTicks);
    }

    public void render(LevelRenderContext ctx) {
        if (active.isEmpty()) {
            return;
        }
        CameraRenderState camera = ctx.levelState().cameraRenderState;
        Vec3 cam = camera.pos;
        PoseStack poseStack = ctx.poseStack();
        SubmitNodeCollector collector = ctx.submitNodeCollector();
        float partial = ctx.levelState().worldPartialTicks;
        float life = Math.max(1, config.lifetimeTicks);

        for (Num n : active) {
            float progress = Math.min(1.0f, (n.age + partial) / life);
            float rise = progress * 0.6f;
            float alpha = progress < 0.6f ? 1.0f : 1.0f - (progress - 0.6f) / 0.4f;
            float pop = progress < 0.15f ? 0.6f + 0.4f * (progress / 0.15f) : 1.0f;
            float s = 0.025f * config.scale * pop;

            poseStack.pushPose();
            poseStack.translate(n.x + n.jitterX - cam.x, n.y + rise - cam.y, n.z + n.jitterZ - cam.z);
            poseStack.rotate(camera.orientation);
            poseStack.scale(s, -s, s);

            float x = -n.textWidth / 2.0f;
            int textColor = ARGB.color(alpha, config.colorHeal);
            int bgColor = ARGB.color(alpha * 0.3f, 0x003300);
            collector.submitText(poseStack, x, 0.0f, n.text.getVisualOrderText(), false,
                    Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, textColor, bgColor, 0);
            poseStack.popPose();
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
        double x;
        double y;
        double z;
        Component text;
        float textWidth;
        int age;
        float jitterX;
        float jitterZ;
    }
}