package com.targetdummy.client;

import com.targetdummy.DummyDamagePayload;
import com.targetdummy.EquipDummyPayload;
import com.targetdummy.HitNotifyPayload;
import com.targetdummy.OpenCombatPayload;
import com.targetdummy.RemoveDummyPayload;
import com.targetdummy.SetDummyEffectPayload;
import com.targetdummy.SetHealthLockPayload;
import com.targetdummy.SetSkinPayload;
import com.targetdummy.UpdateDummyPayload;
import com.targetdummy.client.combat.CombatHud;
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
        // 服务端命中通知（弓、弩、三叉戟、近战等），记成自己的命中，并附带原始伤害
        ClientPlayNetworking.registerGlobalReceiver(HitNotifyPayload.TYPE, (payload, context) ->
                context.client().execute(() -> CombatHud.onServerHit(payload.targetId(), payload.crit(), payload.baseDamage())));
        // 锁血假人受击通知：假人血量不变，直接按服务端发来的实际伤害飘数字并计入 DPS
        ClientPlayNetworking.registerGlobalReceiver(DummyDamagePayload.TYPE, (payload, context) ->
                context.client().execute(() -> CombatHud.onDummyDamage(
                        payload.entityId(), payload.amount(), payload.crit(), payload.baseDamage())));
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

    /** 面板里的皮肤「应用」：name 为空表示取消皮肤 */
    public static void sendSkin(int entityId, String name) {
        ClientPlayNetworking.send(new SetSkinPayload(entityId, name));
    }

    /** 药水效果界面切换效果：level = 0 表示关闭 */
    public static void sendEffect(int entityId, String effectId, int level) {
        ClientPlayNetworking.send(new SetDummyEffectPayload(entityId, effectId, level));
    }

    /** 面板里的无限血量开关：点击立即生效 */
    public static void sendHealthLock(int entityId, boolean locked) {
        ClientPlayNetworking.send(new SetHealthLockPayload(entityId, locked));
    }
}
