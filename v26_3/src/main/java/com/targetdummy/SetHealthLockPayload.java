package com.targetdummy;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 客户端 → 服务端：木棍面板里的无限血量开关，点击立即生效。
 */
public record SetHealthLockPayload(int entityId, boolean locked) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SetHealthLockPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TargetDummyMod.MOD_ID, "set_health_lock"));

    public static final StreamCodec<ByteBuf, SetHealthLockPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SetHealthLockPayload::entityId,
            ByteBufCodecs.BOOL, SetHealthLockPayload::locked,
            SetHealthLockPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
