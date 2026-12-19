package com.targetdummy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 服务端 → 攻击者：命中了一个目标，告诉客户端把它记成自己的命中。
 * baseDamage 是护甲/附魔/抗性减免之前的原始伤害（0 表示未知，例如致死一击的兜底通知），
 * 客户端用它和实际掉血量一起显示伤害明细。
 */
public record HitNotifyPayload(int targetId, boolean crit, float baseDamage) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HitNotifyPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TargetDummyMod.MOD_ID, "hit_notify"));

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
