package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;

/**
 * 网络包注册与服务端接收处理。
 */
public final class TargetDummyNetworking {
    private TargetDummyNetworking() {
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(UpdateDummyPayload.TYPE, UpdateDummyPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(UpdateDummyPayload.TYPE, UpdateDummyPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EquipDummyPayload.TYPE, EquipDummyPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(RemoveDummyPayload.TYPE, RemoveDummyPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetSkinPayload.TYPE, SetSkinPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetDummyEffectPayload.TYPE, SetDummyEffectPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SetHealthLockPayload.TYPE, SetHealthLockPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(HitNotifyPayload.TYPE, HitNotifyPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DummyDamagePayload.TYPE, DummyDamagePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SetHealthLockPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (!canManage(player) || !(player.level() instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = serverLevel.getEntity(payload.entityId());
            if (!(entity instanceof TargetDummyEntity dummy)) {
                return;
            }
            if (dummy.distanceTo(player) > 8.0) {
                return;
            }
            dummy.setHealthLocked(payload.locked());
        });
        ServerPlayNetworking.registerGlobalReceiver(SetDummyEffectPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (!canManage(player) || !(player.level() instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = serverLevel.getEntity(payload.entityId());
            if (!(entity instanceof TargetDummyEntity dummy)) {
                return;
            }
            // 只允许操作自己身边的假人，防止跨距离改数据
            if (dummy.distanceTo(player) > 8.0) {
                return;
            }
            dummy.setDummyEffect(payload.effectId(), payload.level());
        });
        ServerPlayNetworking.registerGlobalReceiver(SetSkinPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (!canManage(player) || !(player.level() instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = serverLevel.getEntity(payload.entityId());
            if (!(entity instanceof TargetDummyEntity dummy)) {
                return;
            }
            // 只允许操作自己身边的假人，防止跨距离改数据
            if (dummy.distanceTo(player) > 8.0) {
                return;
            }
            TargetDummyCommands.applySkinFromPanel(player, dummy, payload.name());
        });
        ServerPlayNetworking.registerGlobalReceiver(RemoveDummyPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (!canManage(player) || !(player.level() instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = serverLevel.getEntity(payload.entityId());
            if (!(entity instanceof TargetDummyEntity dummy)) {
                return;
            }
            // 只允许删除自己身边的假人，防止误删远处的
            if (dummy.distanceTo(player) > 8.0) {
                return;
            }
            dummy.removeDummy(player);
            player.inventoryMenu.broadcastChanges();
        });
        ServerPlayNetworking.registerGlobalReceiver(EquipDummyPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            Level level = player.level();
            if (!(level instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = serverLevel.getEntity(payload.entityId());
            if (!(entity instanceof TargetDummyEntity dummy)) {
                return;
            }
            // 只允许操作自己身边的假人，防止跨距离改数据
            if (dummy.distanceTo(player) > 8.0) {
                return;
            }
            int index = payload.slotIndex();
            if (index == EquipDummyPayload.AUTO_SLOT) {
                // shift 快捷穿戴：由物品自身决定槽位
                dummy.equipAutoSlot(player, payload.inventorySlot());
            } else {
                if (index < 0 || index >= TargetDummyEntity.PANEL_SLOTS.length) {
                    return;
                }
                EquipmentSlot slot = TargetDummyEntity.PANEL_SLOTS[index];
                if (payload.inventorySlot() == EquipDummyPayload.UNEQUIP) {
                    dummy.unequipTo(player, slot);
                } else {
                    dummy.equipFromInventory(player, slot, payload.inventorySlot());
                }
            }
            // 操作后立即同步装备与背包，面板即时刷新，不等下一 tick 的原版检测
            dummy.syncEquipment();
            player.inventoryMenu.broadcastChanges();
        });

        ServerPlayNetworking.registerGlobalReceiver(UpdateDummyPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (!canManage(player)) {
                return;
            }
            Level level = player.level();
            if (!(level instanceof ServerLevel serverLevel)) {
                return;
            }
            Entity entity = serverLevel.getEntity(payload.entityId());
            if (!(entity instanceof TargetDummyEntity dummy)) {
                return;
            }
            // 只允许修改自己身边的假人，防止跨距离改数据
            if (dummy.distanceTo(player) > 8.0) {
                return;
            }
            // 只有血量上限真的变了才回满，避免只改回血/复活时打断正在进行的测试
            float maxHealth = clamp(payload.maxHealth(), 1.0f, 1024.0f);
            if (maxHealth != dummy.getMaxHealth()) {
                dummy.setMaxHealth(maxHealth);
            }
            dummy.setRegenPerSecond(clamp(payload.regenPerSecond(), 0.0f, 1024.0f));
            dummy.setRespawnTicks(Math.max(1, Math.min(payload.respawnTicks(), 600 * 20)));
        });
    }

    /**
     * 改数值 / 删假人这类管理操作要求 OP 权限（与 /targetdummy 命令同一档），
     * 防止靠近假人的普通玩家借面板网络包越权。装备操作不走这个校验。
     */
    private static boolean canManage(ServerPlayer player) {
        if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        player.sendSystemMessage(Component.literal("你没有权限修改训练假人"));
        return false;
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }
}
