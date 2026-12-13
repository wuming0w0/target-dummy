package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 面板里装卸装备的请求包（1.20.1 写法，仅客户端 → 服务端）。
 * slotIndex 对应 {@link TargetDummyEntity#PANEL_SLOTS} 的下标；
 * inventorySlot 是玩家背包格子下标，值为 -1 表示「卸下该槽位」而不是装备。
 */
public record EquipDummyPacket(int entityId, int slotIndex, int inventorySlot) implements FabricPacket {

    public static final PacketType<EquipDummyPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "equip_dummy"), EquipDummyPacket::new);

    public EquipDummyPacket(FriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.entityId);
        buf.writeVarInt(this.slotIndex);
        buf.writeVarInt(this.inventorySlot);
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
