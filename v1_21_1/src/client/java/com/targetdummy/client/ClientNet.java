package com.targetdummy.client;

import com.targetdummy.EquipDummyPayload;
import com.targetdummy.OpenCombatPayload;
import com.targetdummy.RemoveDummyPayload;
import com.targetdummy.UpdateDummyPayload;
import com.targetdummy.client.combat.CombatUi;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * 1.21.1 客户端网络：接收服务端推送的假人数值并打开面板，以及发送面板里的修改。
 */
public final class ClientNet {
    private ClientNet() {
    }

    public static void initClient() {
        ClientPlayNetworking.registerGlobalReceiver(UpdateDummyPayload.TYPE, (payload, context) ->
                context.client().execute(() -> context.client().setScreen(new TargetDummyScreen(
                        payload.entityId(), payload.maxHealth(), payload.regenPerSecond(), payload.respawnTicks()))));
        // 服务端执行 /combat 后让我们开界面（客户端命令没生效时的兜底路径）
        // 只登记请求，setScreen 由下一 tick 的 CombatUi.tick 来做
        ClientPlayNetworking.registerGlobalReceiver(OpenCombatPayload.TYPE,
                (payload, context) -> CombatUi.requestOpen());
    }

    public static void sendUpdate(int entityId, float maxHealth, float regenPerSecond, int respawnTicks) {
        ClientPlayNetworking.send(new UpdateDummyPayload(entityId, maxHealth, regenPerSecond, respawnTicks));
    }

    public static void sendEquip(int entityId, int slotIndex, int inventorySlot) {
        ClientPlayNetworking.send(new EquipDummyPayload(entityId, slotIndex, inventorySlot));
    }

    /** 面板里的「删除假人」按钮：请求服务端把假人连同装备一起处理掉 */
    public static void sendRemove(int entityId) {
        ClientPlayNetworking.send(new RemoveDummyPayload(entityId));
    }
}
