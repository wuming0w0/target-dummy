package com.targetdummy.client.combat;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 战斗数字系统总装（1.20.1 / 1.21.1 共用）：
 * 各版本客户端入口只管把 tick / HUD 两个回调接上来，具体逻辑都在这里。
 */
public final class CombatHud {
    private static CombatConfig config;
    private static CrosshairNumbers crosshair;
    private static DpsTracker dps;
    private static DummyHealthHud dummyHealth;
    private static CombatTracker tracker;

    private CombatHud() {
    }

    public static void init() {
        if (config != null) {
            return;
        }
        config = CombatConfig.current();
        crosshair = new CrosshairNumbers(config);
        dps = new DpsTracker(config);
        dummyHealth = new DummyHealthHud(config);
        tracker = new CombatTracker(config, crosshair, dps);
        AttackEntityCallback.EVENT.register(tracker::onAttack);
    }

    /** 服务端通知命中：必须在客户端主线程调用 */
    public static void onServerHit(int entityId, boolean crit, float baseDamage) {
        if (tracker != null) {
            tracker.onServerHit(entityId, crit, baseDamage);
        }
    }

    /** 服务端通知锁血假人受击（假人血量不变）：必须在客户端主线程调用 */
    public static void onDummyDamage(int entityId, float amount, boolean crit, float baseDamage) {
        if (tracker != null) {
            tracker.onDummyDamage(entityId, amount, crit, baseDamage);
        }
    }

    public static void tick(Minecraft mc) {
        // 先把「待打开的战斗数字界面」处理掉：命令/收包只在上一帧登记，界面在这里才真正打开
        CombatUi.tick(mc);
        if (tracker == null) {
            return;
        }
        tracker.tick(mc);
        crosshair.tick();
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
}
