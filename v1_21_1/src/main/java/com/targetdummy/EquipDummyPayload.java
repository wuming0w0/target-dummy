package com.targetdummy;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 面板里装卸装备的请求包（1.21.1 写法，仅客户端 → 服务端）。
 * slotIndex 对应 {@link TargetDummyEntity#PANEL_SLOTS} 的下标；
 * inventorySlot 是玩家背包格子下标，值为 -1 表示「卸下该槽位」而不是装备。
 */
public record EquipDummyPayload(int entityId, int slotIndex, int inventorySlot)
        implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<EquipDummyPayload> TYPE =
            new CustomPacketPayload.Type<>(Compat.id(TargetDummyMod.MOD_ID, "equip_dummy"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EquipDummyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EquipDummyPayload::entityId,
            ByteBufCodecs.VAR_INT, EquipDummyPayload::slotIndex,
            ByteBufCodecs.VAR_INT, EquipDummyPayload::inventorySlot,
            EquipDummyPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
