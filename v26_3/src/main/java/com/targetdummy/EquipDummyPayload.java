package com.targetdummy;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 面板里装卸装备的请求包（仅客户端 → 服务端）。
 * slotIndex 对应 {@link TargetDummyEntity#PANEL_SLOTS} 的下标；
 * inventorySlot 是玩家背包格子下标，值为 -1 表示「卸下该槽位」而不是装备。
 */
public record EquipDummyPayload(int entityId, int slotIndex, int inventorySlot)
        implements CustomPacketPayload {

    /** inventorySlot 用这个值表示卸下操作 */
    public static final int UNEQUIP = -1;
    /** slotIndex 用这个值表示「自动选槽」（shift 快捷穿戴，由物品自身决定槽位） */
    public static final int AUTO_SLOT = -2;

    public static final CustomPacketPayload.Type<EquipDummyPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(TargetDummyMod.MOD_ID, "equip_dummy"));

    public static final StreamCodec<ByteBuf, EquipDummyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EquipDummyPayload::entityId,
            ByteBufCodecs.VAR_INT, EquipDummyPayload::slotIndex,
            ByteBufCodecs.VAR_INT, EquipDummyPayload::inventorySlot,
            EquipDummyPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
