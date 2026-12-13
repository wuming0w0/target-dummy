package com.targetdummy.client;

import com.targetdummy.TargetDummyMod;
import com.targetdummy.client.combat.CombatHud;
import com.targetdummy.client.combat.CombatUi;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.network.chat.Component;

/**
 * 1.21.1 客户端入口：注册假人渲染器、网络接收、战斗数字 HUD 与 /combat 命令。
 */
public class TargetDummyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(TargetDummyMod.TARGET_DUMMY, TargetDummyRenderer::new);

        ClientNet.initClient();
        CombatHud.init();

        ClientTickEvents.END_CLIENT_TICK.register(CombatHud::tick);
        // 1.21.1 的 HUD 回调第二个参数是 DeltaTracker
        HudRenderCallback.EVENT.register((graphics, delta) ->
                CombatHud.renderHud(graphics, delta.getGameTimeDeltaPartialTick(false)));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx ->
                CombatHud.renderWorld(ctx, ctx.tickCounter().getGameTimeDeltaPartialTick(false)));

        // /combat 打开游戏内配置界面
        // 只能「登记请求」，由下一 tick 的 CombatUi.tick 真正打开：
        // 在命令里当场 setScreen 会被聊天栏自己的 setScreen(null) 立刻关掉
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("combat").executes(ctx -> {
                    CombatUi.requestOpen();
                    ctx.getSource().sendFeedback(Component.literal("正在打开战斗数字设置"));
                    return 1;
                })));
    }
}
