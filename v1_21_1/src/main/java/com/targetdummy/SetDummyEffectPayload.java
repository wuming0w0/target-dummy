package com.targetdummy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 客户端 → 服务端：从木棍面板给假人设置永久药水效果。
 * effectId: resistance / fire_resistance / regeneration / poison / wither；level = 0 表示关闭。
 */
public record SetDummyEffectPayload(int entityId, String effectId, int level) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<SetDummyEffectPayload> TYPE =
            new CustomPacketPayload.Type<>(Compat.id(TargetDummyMod.MOD_ID, "set_effect"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SetDummyEffectPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, SetDummyEffectPayload::entityId,
                    ByteBufCodecs.STRING_UTF8, SetDummyEffectPayload::effectId,
                    ByteBufCodecs.VAR_INT, SetDummyEffectPayload::level,
                    SetDummyEffectPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
