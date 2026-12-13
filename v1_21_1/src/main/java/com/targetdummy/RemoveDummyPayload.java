package com.targetdummy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 客户端 → 服务端：删除指定假人（只带实体 id）。
 * 服务端收到后校验距离，先把六个槽位的装备还给玩家，再把实体从世界移除。
 */
public record RemoveDummyPayload(int entityId) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<RemoveDummyPayload> TYPE =
            new CustomPacketPayload.Type<>(Compat.id(TargetDummyMod.MOD_ID, "remove_dummy"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RemoveDummyPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, RemoveDummyPayload::entityId, RemoveDummyPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
