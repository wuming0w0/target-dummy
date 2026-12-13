package com.targetdummy.client;

import com.targetdummy.TargetDummyMod;
import com.targetdummy.UpdateDummyPayload;
import com.targetdummy.client.combat.CombatConfig;
import com.targetdummy.client.combat.CombatConfigScreen;
import com.targetdummy.client.combat.CombatTracker;
import com.targetdummy.client.combat.CrosshairNumbers;
import com.targetdummy.client.combat.DpsTracker;
import com.targetdummy.client.combat.DummyHealthHud;
import com.targetdummy.client.combat.HealNumbers;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class TargetDummyClient implements ClientModInitializer {
    @Override
    @SuppressWarnings("deprecation") // 原版 EntityRenderers.register 是 private，EntityRendererRegistry 仍是唯一公共注册入口
    public void onInitializeClient() {
        EntityRendererRegistry.register(TargetDummyMod.TARGET_DUMMY, TargetDummyRenderer::new);

        // 收到服务端推送的假人数值：直接打开配置面板（重复右键会带着最新数值重新打开）
        ClientPlayNetworking.registerGlobalReceiver(UpdateDummyPayload.TYPE, (payload, context) -> {
            Minecraft client = context.client();
            client.execute(() -> client.setScreenAndShow(new TargetDummyScreen(payload)));
        });

        // 战斗数字系统：伤害在准心（暴击变色），回血在敌人头顶，另有 DPS 统计与假人血条
        CombatConfig config = CombatConfig.current();
        CrosshairNumbers crosshair = new CrosshairNumbers(config);
        HealNumbers heals = new HealNumbers(config);
        DpsTracker dps = new DpsTracker(config);
        DummyHealthHud dummyHealth = new DummyHealthHud(config);
        CombatTracker tracker = new CombatTracker(config, crosshair, heals, dps);

        AttackEntityCallback.EVENT.register(tracker::onAttack);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            tracker.tick(mc);
            crosshair.tick();
            heals.tick();
            dps.tick(mc);
            dummyHealth.tick(mc);
        });
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(TargetDummyMod.MOD_ID, "combat_hud"), (graphics, delta) -> {
                    crosshair.render(graphics, delta);
                    dps.render(graphics, delta);
                    dummyHealth.render(graphics, delta);
                });
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(heals::render);

        // /combat 打开游戏内配置界面
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("combat").executes(ctx -> {
                    Minecraft.getInstance().execute(() ->
                            Minecraft.getInstance().setScreenAndShow(new CombatConfigScreen(config)));
                    return 1;
                })));
    }
}