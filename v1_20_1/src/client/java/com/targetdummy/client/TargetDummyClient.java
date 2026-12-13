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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.20.1 客户端入口：注册假人渲染器、网络接收、战斗数字 HUD 与 /combat 命令。
 */
public class TargetDummyClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("targetdummy");
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(TargetDummyMod.TARGET_DUMMY, TargetDummyRenderer::new);

        ClientNet.initClient();
        CombatHud.init();

        ClientTickEvents.END_CLIENT_TICK.register(CombatHud::tick);
        // 1.20.1 的 HUD 回调第二个参数是 float partial tick
        HudRenderCallback.EVENT.register((graphics, tickDelta) -> CombatHud.renderHud(graphics, tickDelta));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> CombatHud.renderWorld(ctx, ctx.tickDelta()));

        // /combat 打开游戏内配置界面（1.20.1 里叫 ClientCommandManager）
        // 注意：这里只能「登记请求」，由下一 tick 的 CombatUi.tick 打开界面，
        // 当场 setScreen 会被聊天栏随后的 setScreen(null) 一起关掉（＝输入 /combat 毫无反应）
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("combat").executes(ctx -> {
                    CombatUi.requestOpen();
                    ctx.getSource().sendFeedback(Component.literal("正在打开战斗数字设置"));
                    return 1;
                })));

        LOGGER.info("[targetdummy] 客户端初始化完成：渲染器、面板网络、战斗数字 HUD、/combat 均已注册");
    }
}
