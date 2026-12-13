package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.FabricPacket;
import net.fabricmc.fabric.api.networking.v1.PacketType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 客户端：让客户端打开「战斗数字设置」界面（空包，不带数据）。
 * 走这条路的目的是让 /combat 不依赖 Fabric 的客户端命令拦截：
 * 服务端执行 /combat 后发包，客户端收到就开界面，只要网络通就一定有效。
 */
public record OpenCombatPacket() implements FabricPacket {
    public static final PacketType<OpenCombatPacket> TYPE = PacketType.create(
            new ResourceLocation(TargetDummyMod.MOD_ID, "open_combat"), buf -> new OpenCombatPacket());

    @Override
    public void write(FriendlyByteBuf buf) {
        // 空包体
    }

    @Override
    public PacketType<?> getType() {
        return TYPE;
    }
}
