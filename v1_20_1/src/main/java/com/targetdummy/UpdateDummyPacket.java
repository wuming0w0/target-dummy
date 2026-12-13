package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 假人数值同步包（1.20.1 写法：FabricPacket + FriendlyByteBuf 手动读写），两个方向共用同一结构。
 */
public record UpdateDummyPacket(int entityId, float maxHealth, float regenPerSecond, int respawnTicks)
        implements FabricPacket {

    public static final PacketType<UpdateDummyPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "update_dummy"), UpdateDummyPacket::new);

    public UpdateDummyPacket(FriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeFloat(this.maxHealth);
        buf.writeFloat(this.regenPerSecond);
        buf.writeVarInt(this.respawnTicks);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
