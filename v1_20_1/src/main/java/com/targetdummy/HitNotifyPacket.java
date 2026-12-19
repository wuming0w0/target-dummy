package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 攻击者：命中目标，通知客户端把这次掉血记成自己的命中（1.20.1 写法）。
 * baseDamage 是减免前的原始伤害（0 = 未知）。1.20.1 没有 AFTER_DAMAGE，取 ALLOW_DAMAGE 的原始伤害。
 */
public record HitNotifyPacket(int targetId, boolean crit, float baseDamage) implements FabricPacket {
    public static final PacketType<HitNotifyPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "hit_notify"), HitNotifyPacket::new);

    public HitNotifyPacket(FriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readBoolean(), buf.readFloat());
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.targetId);
        buf.writeBoolean(this.crit);
        buf.writeFloat(this.baseDamage);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
