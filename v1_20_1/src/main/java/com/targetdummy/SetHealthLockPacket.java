package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端：木棍面板里的无限血量开关，点击立即生效。
 */
public record SetHealthLockPacket(int entityId, boolean locked) implements FabricPacket {
    public static final PacketType<SetHealthLockPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "set_health_lock"),
            buf -> new SetHealthLockPacket(buf.readVarInt(), buf.readBoolean()));

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeBoolean(this.locked);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
