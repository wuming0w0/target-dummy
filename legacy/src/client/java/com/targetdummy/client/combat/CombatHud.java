package com.targetdummy.client.combat;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 战斗数字系统总装（1.20.1 / 1.21.1 共用）：
 * 各版本客户端入口只管把 tick / HUD / 世界渲染三个回调接上来，具体逻辑都在这里。
 */
public final class CombatHud {
    private static CombatConfig config;
    private static CrosshairNumbers crosshair;
    private static HealNumbers heals;
    private static DpsTracker dps;
    private static DummyHealthHud dummyHealth;
    private static CombatTracker tracker;

    private CombatHud() {
    }

    public static void init() {
        if (config != null) {
            return;
        }
        config = CombatConfig.load();
        crosshair = new CrosshairNumbers(config);
        heals = new HealNumbers(config);
        dps = new DpsTracker(config);
        dummyHealth = new DummyHealthHud(config);
        tracker = new CombatTracker(config, crosshair, heals, dps);
        AttackEntityCallback.EVENT.register(tracker::onAttack);
    }

    public static CombatConfig config() {
        init();
        return config;
    }

    public static void tick(Minecraft mc) {
        // 先把「待打开的战斗数字界面」处理掉：命令/收包只在上一帧登记，界面在这里才真正打开
        CombatUi.tick(mc);
        if (tracker == null) {
            return;
        }
        tracker.tick(mc);
        crosshair.tick();
        heals.tick();
        dps.tick(mc);
        dummyHealth.tick(mc);
    }

    /** HUD 层：准心伤害数字、DPS、假人血条 */
    public static void renderHud(GuiGraphics graphics, float partial) {
        if (tracker == null) {
            return;
        }
        crosshair.render(graphics, partial);
        dps.render(graphics, partial);
        dummyHealth.render(graphics, partial);
    }

    /** 世界层：敌人头顶的回血数字 */
    public static void renderWorld(WorldRenderContext ctx, float partial) {
        if (heals != null) {
            heals.render(ctx, partial);
        }
    }
}
