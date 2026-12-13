package com.targetdummy.client;

import com.targetdummy.EquipDummyPacket;
import com.targetdummy.OpenCombatPacket;
import com.targetdummy.RemoveDummyPacket;
import com.targetdummy.UpdateDummyPacket;
import com.targetdummy.client.combat.CombatUi;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * 1.20.1 客户端网络：接收服务端推送的假人数值并打开面板，以及发送面板里的修改。
 */
public final class ClientNet {
    private ClientNet() {
    }

    public static void initClient() {
        // 1.20.1 的回调第二个参数是 LocalPlayer（1.20.5+ 才换成 Context），客户端实例自己取
        ClientPlayNetworking.registerGlobalReceiver(UpdateDummyPacket.TYPE, (packet, player, sender) -> {
            Minecraft client = Minecraft.getInstance();
            client.execute(() -> client.setScreen(new TargetDummyScreen(
                    packet.entityId(), packet.maxHealth(), packet.regenPerSecond(), packet.respawnTicks())));
        });
        // 服务端执行 /combat 后让我们开界面（客户端命令没生效时的兜底路径）
        // 只登记请求，真正的 setScreen 放到下一个客户端 tick（CombatUi.tick），
        // 避免和聊天栏关闭等界面切换抢时序
        ClientPlayNetworking.registerGlobalReceiver(OpenCombatPacket.TYPE, (packet, player, sender) ->
                CombatUi.requestOpen());
    }

    public static void sendUpdate(int entityId, float maxHealth, float regenPerSecond, int respawnTicks) {
        ClientPlayNetworking.send(new UpdateDummyPacket(entityId, maxHealth, regenPerSecond, respawnTicks));
    }

    public static void sendEquip(int entityId, int slotIndex, int inventorySlot) {
        ClientPlayNetworking.send(new EquipDummyPacket(entityId, slotIndex, inventorySlot));
    }

    /** 面板里的「删除假人」按钮：请求服务端把假人连同装备一起处理掉 */
    public static void sendRemove(int entityId) {
        ClientPlayNetworking.send(new RemoveDummyPacket(entityId));
    }
}
