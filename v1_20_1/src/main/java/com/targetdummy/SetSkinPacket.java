package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端：从木棍面板设置假人皮肤。
 * name 为空表示取消皮肤；否则为正版玩家名，服务端异步查档案后套用。
 */
public record SetSkinPacket(int entityId, String name) implements FabricPacket {
    public static final PacketType<SetSkinPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "set_skin"),
            buf -> new SetSkinPacket(buf.readVarInt(), buf.readUtf(64)));

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeUtf(this.name, 64);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
