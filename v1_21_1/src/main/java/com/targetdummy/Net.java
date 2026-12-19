package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * 1.21.1 的网络层：CustomPacketPayload + StreamCodec（和 26.3 同代 API，只是注册入口叫 playC2S/playS2C）。
 * 服务端接收客户端请求并校验距离，客户端发送的入口在同包的 client.ClientNet。
 */
public final class Net {
    /** inventorySlot 用这个值表示卸下操作 */
    public static final int UNEQUIP = -1;
    /** slotIndex 用这个值表示「自动选槽」（shift 快捷穿戴，由物品自身决定槽位） */
    public static final int AUTO_SLOT = -2;

    private Net() {
    }

    public static void initCommon() {
        PayloadTypeRegistry.playC2S().register(UpdateDummyPayload.TYPE, UpdateDummyPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(UpdateDummyPayload.TYPE, UpdateDummyPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(EquipDummyPayload.TYPE, EquipDummyPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RemoveDummyPayload.TYPE, RemoveDummyPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SetSkinPayload.TYPE, SetSkinPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SetDummyEffectPayload.TYPE, SetDummyEffectPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SetHealthLockPayload.TYPE, SetHealthLockPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(OpenCombatPayload.TYPE, OpenCombatPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(HitNotifyPayload.TYPE, HitNotifyPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(DummyDamagePayload.TYPE, DummyDamagePayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(EquipDummyPayload.TYPE,
                (payload, context) -> handleEquip(payload, context.player()));
        ServerPlayNetworking.registerGlobalReceiver(UpdateDummyPayload.TYPE,
                (payload, context) -> handleUpdate(payload, context.player()));
        ServerPlayNetworking.registerGlobalReceiver(RemoveDummyPayload.TYPE,
                (payload, context) -> handleRemove(payload, context.player()));
        ServerPlayNetworking.registerGlobalReceiver(SetSkinPayload.TYPE,
                (payload, context) -> DummyNet.handleSetSkin(context.player(), payload.entityId(), payload.name()));
        ServerPlayNetworking.registerGlobalReceiver(SetDummyEffectPayload.TYPE,
                (payload, context) -> DummyNet.handleSetEffect(context.player(), payload.entityId(), payload.effectId(), payload.level()));
        ServerPlayNetworking.registerGlobalReceiver(SetHealthLockPayload.TYPE,
                (payload, context) -> DummyNet.handleSetHealthLock(context.player(), payload.entityId(), payload.locked()));
    }

    /** 服务端 → 客户端：打开面板时推送当前数值 */
    public static void sendUpdateTo(ServerPlayer player, int entityId,
                                    float maxHealth, float regenPerSecond, int respawnTicks) {
        ServerPlayNetworking.send(player, new UpdateDummyPayload(entityId, maxHealth, regenPerSecond, respawnTicks));
    }

    /** 服务端 → 客户端：命中通知，让客户端把这次掉血记成玩家自己的命中，并附带原始伤害 */
    public static void sendHitNotify(ServerPlayer player, int targetId, boolean crit, float baseDamage) {
        ServerPlayNetworking.send(player, new HitNotifyPayload(targetId, crit, baseDamage));
    }

    /** 服务端 → 客户端：锁血假人受击通知，携带实际伤害直接驱动数字与 DPS */
    public static void sendDummyDamage(ServerPlayer player, int entityId, float amount, boolean crit, float baseDamage) {
        ServerPlayNetworking.send(player, new DummyDamagePayload(entityId, amount, crit, baseDamage));
    }

    /** 服务端 → 客户端：让客户端打开战斗数字设置界面（/combat 的服务端兜底路径） */
    public static void openCombat(ServerPlayer player) {
        ServerPlayNetworking.send(player, new OpenCombatPayload());
    }

    private static void handleEquip(EquipDummyPayload payload, ServerPlayer player) {
        TargetDummyEntity dummy = DummyNet.findDummy(player.level(), player, payload.entityId());
        if (dummy == null) {
            return;
        }
        int index = payload.slotIndex();
        if (index == AUTO_SLOT) {
            // shift 快捷穿戴：由物品自身决定槽位
            dummy.equipAutoSlot(player, payload.inventorySlot());
        } else {
            if (index < 0 || index >= TargetDummyEntity.PANEL_SLOTS.length) {
                return;
            }
            EquipmentSlot slot = TargetDummyEntity.PANEL_SLOTS[index];
            if (payload.inventorySlot() == UNEQUIP) {
                dummy.unequipTo(player, slot);
            } else {
                dummy.equipFromInventory(player, slot, payload.inventorySlot());
            }
        }
        // 操作后立即同步装备与背包，面板即时刷新，不等下一 tick 的原版检测
        dummy.syncEquipment();
        player.inventoryMenu.broadcastChanges();
    }

    private static void handleUpdate(UpdateDummyPayload payload, ServerPlayer player) {
        if (!DummyNet.canManage(player)) {
            return;
        }
        TargetDummyEntity dummy = DummyNet.findDummy(player.level(), player, payload.entityId());
        if (dummy == null) {
            return;
        }
        // 只有血量上限真的变了才回满，避免只改回血/复活时打断正在进行的测试
        float maxHealth = DummyNet.clamp(payload.maxHealth(), 1.0f, 1024.0f);
        if (maxHealth != dummy.getMaxHealth()) {
            dummy.setMaxHealth(maxHealth);
        }
        dummy.setRegenPerSecond(DummyNet.clamp(payload.regenPerSecond(), 0.0f, 1024.0f));
        dummy.setRespawnTicks(Math.max(1, Math.min(payload.respawnTicks(), 600 * 20)));
    }

    /** 删除假人：装备先还给玩家，再把实体移除 */
    private static void handleRemove(RemoveDummyPayload payload, ServerPlayer player) {
        if (!DummyNet.canManage(player)) {
            return;
        }
        TargetDummyEntity dummy = DummyNet.findDummy(player.level(), player, payload.entityId());
        if (dummy == null) {
            return;
        }
        dummy.removeDummy(player);
        player.inventoryMenu.broadcastChanges();
    }
}
