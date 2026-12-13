package com.targetdummy;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * 服务端 → 客户端：让客户端打开「战斗数字设置」界面（空包，不带数据）。
 * 走这条路的目的是让 /combat 不依赖 Fabric 的客户端命令拦截：
 * 服务端执行 /combat 后发包，客户端收到就开界面，只要网络通就一定有效。
 */
public record OpenCombatPayload() implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<OpenCombatPayload> TYPE =
            new CustomPacketPayload.Type<>(Compat.id(TargetDummyMod.MOD_ID, "open_combat"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenCombatPayload> CODEC =
            StreamCodec.unit(new OpenCombatPayload());

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
