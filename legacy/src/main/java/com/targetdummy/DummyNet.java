package com.targetdummy;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * 1.20.1 / 1.21.1 两版网络层共用的「收包后处理」工具。
 *
 * <p>两个版本只有包的编解码方式不同（FabricPacket 与 CustomPacketPayload），
 * 收到包之后的校验、夹取、调用实体逻辑完全一样，所以统一放在这里，
 * 各版本的 {@code Net} 只保留自己的注册与发送代码。
 */
final class DummyNet {
    /** 服务端允许操作假人的最大距离（格），超过就当作无效请求丢弃 */
    private static final double MAX_INTERACT_DISTANCE = 8.0;

    private DummyNet() {
    }

    /**
     * 按实体 ID 找到玩家附近可操作的假人；找不到、类型不对或距离太远都返回 null。
     * 客户端可以伪造实体 ID 和坐标，所以服务端必须自己再校验一次。
     */
    static TargetDummyEntity findDummy(Level level, ServerPlayer player, int entityId) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        Entity entity = serverLevel.getEntity(entityId);
        if (!(entity instanceof TargetDummyEntity dummy)) {
            return null;
        }
        if (dummy.distanceTo(player) > MAX_INTERACT_DISTANCE) {
            return null;
        }
        return dummy;
    }

    /**
     * 改数值 / 删假人这类管理操作要求 OP 权限等级 2（与 /targetdummy 命令一致），
     * 防止靠近假人的普通玩家借面板网络包越权改别人的假人。装备操作不走这个校验。
     */
    static boolean canManage(ServerPlayer player) {
        if (player.hasPermissions(2)) {
            return true;
        }
        player.sendSystemMessage(Component.literal("你没有权限修改训练假人"));
        return false;
    }

    /** 面板提交皮肤：entityId 对应假人 + 正版玩家名（空串 = 取消皮肤） */
    static void handleSetSkin(ServerPlayer player, int entityId, String name) {
        if (!canManage(player)) {
            return;
        }
        TargetDummyEntity dummy = findDummy(player.level(), player, entityId);
        if (dummy == null) {
            return;
        }
        TargetDummyCommands.applySkinFromPanel(player, dummy, name);
    }

    /** 面板切换药水效果：entityId 对应假人 + 效果 id + 等级（0 = 关闭） */
    static void handleSetEffect(ServerPlayer player, int entityId, String effectId, int level) {
        if (!canManage(player)) {
            return;
        }
        TargetDummyEntity dummy = findDummy(player.level(), player, entityId);
        if (dummy == null) {
            return;
        }
        dummy.setDummyEffect(effectId, level);
    }

    /** 面板切换无限血量：entityId 对应假人 + 开关 */
    static void handleSetHealthLock(ServerPlayer player, int entityId, boolean locked) {
        if (!canManage(player)) {
            return;
        }
        TargetDummyEntity dummy = findDummy(player.level(), player, entityId);
        if (dummy == null) {
            return;
        }
        dummy.setHealthLocked(locked);
    }

    /** 夹取 float，顺带把 NaN 收进下界，防止客户端传 NaN 把属性写坏 */
    static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }
}
