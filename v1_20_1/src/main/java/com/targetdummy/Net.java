package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * 1.20.1 的网络层：用 Fabric 的 FabricPacket + PacketType（这个版本还没有 CustomPacketPayload）。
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
        ServerPlayNetworking.registerGlobalReceiver(EquipDummyPacket.TYPE, (packet, player, sender) -> {
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> handleEquip(packet, player));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(UpdateDummyPacket.TYPE, (packet, player, sender) -> {
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> handleUpdate(packet, player));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(RemoveDummyPacket.TYPE, (packet, player, sender) -> {
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> handleRemove(packet, player));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(SetSkinPacket.TYPE, (packet, player, sender) -> {
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> DummyNet.handleSetSkin(player, packet.entityId(), packet.name()));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(SetDummyEffectPacket.TYPE, (packet, player, sender) -> {
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> DummyNet.handleSetEffect(player, packet.entityId(), packet.effectId(), packet.level()));
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(SetHealthLockPacket.TYPE, (packet, player, sender) -> {
            MinecraftServer server = player.getServer();
            if (server != null) {
                server.execute(() -> DummyNet.handleSetHealthLock(player, packet.entityId(), packet.locked()));
            }
        });
    }

    /** 服务端 → 客户端：打开面板时推送当前数值 */
    public static void sendUpdateTo(ServerPlayer player, int entityId,
                                    float maxHealth, float regenPerSecond, int respawnTicks) {
        ServerPlayNetworking.send(player, new UpdateDummyPacket(entityId, maxHealth, regenPerSecond, respawnTicks));
    }

    /** 服务端 → 客户端：命中通知，让客户端把这次掉血记成玩家自己的命中，并附带原始伤害 */
    public static void sendHitNotify(ServerPlayer player, int targetId, boolean crit, float baseDamage) {
        ServerPlayNetworking.send(player, new HitNotifyPacket(targetId, crit, baseDamage));
    }

    /** 服务端 → 客户端：锁血假人受击通知，携带实际伤害直接驱动数字与 DPS */
    public static void sendDummyDamage(ServerPlayer player, int entityId, float amount, boolean crit, float baseDamage) {
        ServerPlayNetworking.send(player, new DummyDamagePacket(entityId, amount, crit, baseDamage));
    }

    /** 服务端 → 客户端：让客户端打开战斗数字设置界面（/combat 的服务端兜底路径） */
    public static void openCombat(ServerPlayer player) {
        ServerPlayNetworking.send(player, new OpenCombatPacket());
    }

    private static void handleEquip(EquipDummyPacket packet, ServerPlayer player) {
        TargetDummyEntity dummy = DummyNet.findDummy(player.level(), player, packet.entityId());
        if (dummy == null) {
            return;
        }
        int index = packet.slotIndex();
        if (index == AUTO_SLOT) {
            // shift 快捷穿戴：由物品自身决定槽位
            dummy.equipAutoSlot(player, packet.inventorySlot());
        } else {
            if (index < 0 || index >= TargetDummyEntity.PANEL_SLOTS.length) {
                return;
            }
            EquipmentSlot slot = TargetDummyEntity.PANEL_SLOTS[index];
            if (packet.inventorySlot() == UNEQUIP) {
                dummy.unequipTo(player, slot);
            } else {
                dummy.equipFromInventory(player, slot, packet.inventorySlot());
            }
        }
        // 操作后立即同步装备与背包，面板即时刷新，不等下一 tick 的原版检测
        dummy.syncEquipment();
        player.inventoryMenu.broadcastChanges();
    }

    private static void handleUpdate(UpdateDummyPacket packet, ServerPlayer player) {
        if (!DummyNet.canManage(player)) {
            return;
        }
        TargetDummyEntity dummy = DummyNet.findDummy(player.level(), player, packet.entityId());
        if (dummy == null) {
            return;
        }
        // 只有血量上限真的变了才回满，避免只改回血/复活时打断正在进行的测试
        float maxHealth = DummyNet.clamp(packet.maxHealth(), 1.0f, 1024.0f);
        if (maxHealth != dummy.getMaxHealth()) {
            dummy.setMaxHealth(maxHealth);
        }
        dummy.setRegenPerSecond(DummyNet.clamp(packet.regenPerSecond(), 0.0f, 1024.0f));
        dummy.setRespawnTicks(Math.max(1, Math.min(packet.respawnTicks(), 600 * 20)));
    }

    /** 删除假人：装备先还给玩家，再把实体移除 */
    private static void handleRemove(RemoveDummyPacket packet, ServerPlayer player) {
        if (!DummyNet.canManage(player)) {
            return;
        }
        TargetDummyEntity dummy = DummyNet.findDummy(player.level(), player, packet.entityId());
        if (dummy == null) {
            return;
        }
        dummy.removeDummy(player);
        player.inventoryMenu.broadcastChanges();
    }
}
