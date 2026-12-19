package com.targetdummy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 服务端 → 攻击者：命中目标，通知客户端把这次掉血记成自己的命中。
 * baseDamage 是减免前的原始伤害（0 = 未知）。
 */
public record HitNotifyPayload(int targetId, boolean crit, float baseDamage) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HitNotifyPayload> TYPE =
            new CustomPacketPayload.Type<>(Compat.id(TargetDummyMod.MOD_ID, "hit_notify"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HitNotifyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HitNotifyPayload::targetId,
            ByteBufCodecs.BOOL, HitNotifyPayload::crit,
            ByteBufCodecs.FLOAT, HitNotifyPayload::baseDamage,
            HitNotifyPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
