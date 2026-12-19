package com.targetdummy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 客户端 → 服务端：从木棍面板设置假人皮肤。
 * name 为空表示取消皮肤；否则为正版玩家名，服务端异步查档案后套用。
 */
public record SetSkinPayload(int entityId, String name) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SetSkinPayload> TYPE =
            new CustomPacketPayload.Type<>(Compat.id(TargetDummyMod.MOD_ID, "set_skin"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetSkinPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, SetSkinPayload::entityId,
                    ByteBufCodecs.STRING_UTF8, SetSkinPayload::name,
                    SetSkinPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
