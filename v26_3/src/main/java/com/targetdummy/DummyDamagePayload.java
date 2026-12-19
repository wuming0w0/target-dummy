package com.targetdummy;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 服务端 → 攻击者：锁血（无限血）假人受击。
 * 假人血量保持不变，本包携带本次实际伤害、暴击标记与减免前原始伤害，
 * 客户端直接按它飘伤害数字并计入 DPS（不能靠血量差，因为血量没有变化）。
 * baseDamage 为 0 表示没有减免或未知。
 */
public record DummyDamagePayload(int entityId, float amount, boolean crit, float baseDamage)
        implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<DummyDamagePayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TargetDummyMod.MOD_ID, "dummy_damage"));

    public static final StreamCodec<ByteBuf, DummyDamagePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DummyDamagePayload::entityId,
            ByteBufCodecs.FLOAT, DummyDamagePayload::amount,
            ByteBufCodecs.BOOL, DummyDamagePayload::crit,
            ByteBufCodecs.FLOAT, DummyDamagePayload::baseDamage,
            DummyDamagePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
