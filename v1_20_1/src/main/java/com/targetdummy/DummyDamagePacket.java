package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 攻击者：锁血（无限血）假人受击（1.20.1 写法）。
 * 假人血量保持不变，本包携带本次实际伤害、暴击标记与减免前原始伤害，
 * 客户端直接按它飘伤害数字并计入 DPS（不能靠血量差，因为血量没有变化）。
 * baseDamage 为 0 表示没有减免或未知。
 */
public record DummyDamagePacket(int entityId, float amount, boolean crit, float baseDamage)
        implements FabricPacket {

    public static final PacketType<DummyDamagePacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "dummy_damage"), DummyDamagePacket::new);

    public DummyDamagePacket(FriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readFloat(), buf.readBoolean(), buf.readFloat());
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeFloat(this.amount);
        buf.writeBoolean(this.crit);
        buf.writeFloat(this.baseDamage);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
