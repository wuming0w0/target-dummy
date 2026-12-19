package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端：从木棍面板给假人设置永久药水效果。
 * effectId: resistance / fire_resistance / regeneration / poison / wither；level = 0 表示关闭。
 */
public record SetDummyEffectPacket(int entityId, String effectId, int level) implements FabricPacket {
    public static final PacketType<SetDummyEffectPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "set_effect"),
            buf -> new SetDummyEffectPacket(buf.readVarInt(), buf.readUtf(32), buf.readVarInt()));

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeUtf(this.effectId, 32);
        buf.writeVarInt(this.level);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
