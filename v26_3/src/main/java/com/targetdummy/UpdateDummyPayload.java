package com.targetdummy;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 假人数值同步包，两个方向共用同一结构：
 * 服务端 → 客户端：打开面板时推送当前数值
 * 客户端 → 服务端：点击「应用」时提交修改
 */
public record UpdateDummyPayload(int entityId, float maxHealth, float regenPerSecond, int respawnTicks)
        implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<UpdateDummyPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TargetDummyMod.MOD_ID, "update_dummy"));

    public static final StreamCodec<ByteBuf, UpdateDummyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UpdateDummyPayload::entityId,
            ByteBufCodecs.FLOAT, UpdateDummyPayload::maxHealth,
            ByteBufCodecs.FLOAT, UpdateDummyPayload::regenPerSecond,
            ByteBufCodecs.INT, UpdateDummyPayload::respawnTicks,
            UpdateDummyPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
