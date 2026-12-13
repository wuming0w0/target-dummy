package com.targetdummy;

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

    /** 夹取 float，顺带把 NaN 收进下界，防止客户端传 NaN 把属性写坏 */
    static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }
}
