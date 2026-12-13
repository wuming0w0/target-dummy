package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端：删除指定假人（只带实体 id）。
 * 服务端收到后校验距离，先把六个槽位的装备还给玩家，再把实体从世界移除。
 */
public record RemoveDummyPacket(int entityId) implements FabricPacket {
    public static final PacketType<RemoveDummyPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "remove_dummy"),
            buf -> new RemoveDummyPacket(buf.readVarInt()));

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
