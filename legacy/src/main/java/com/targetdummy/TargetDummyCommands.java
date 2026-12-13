package com.targetdummy;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/**
 * /targetdummy 系列命令（1.20.1 / 1.21.1 共用），全部作用于「准星正在指向的那个假人」。
 */
public final class TargetDummyCommands {
    private static final Logger LOGGER = LoggerFactory.getLogger("targetdummy");

    private static final EquipmentSlot[] EQUIPMENT_ORDER = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    private TargetDummyCommands() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> {
            dispatcher.register(Commands.literal("targetdummy")
                    .then(Commands.literal("maxhealth")
                            .then(Commands.argument("value", FloatArgumentType.floatArg(1.0f, 1024.0f))
                                    .executes(TargetDummyCommands::setMaxHealth)))
                    .then(Commands.literal("regen")
                            .then(Commands.argument("value", FloatArgumentType.floatArg(0.0f, 1024.0f))
                                    .executes(TargetDummyCommands::setRegen)))
                    .then(Commands.literal("respawn")
                            .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 600))
                                    .executes(TargetDummyCommands::setRespawn)))
                    .then(Commands.literal("info")
                            .executes(TargetDummyCommands::info))
                    .then(Commands.literal("remove")
                            .executes(TargetDummyCommands::remove)));
            // 服务端版 /combat：发包让客户端打开战斗数字设置界面。
            // 客户端自己也有同名命令（Fabric 客户端命令），但那依赖客户端命令拦截，不能保证在所有环境里生效，
            // 所以这里再放一条服务端路径兜底：拦截失效时命令会被送到服务端，照样能开界面。
            dispatcher.register(Commands.literal("combat").executes(TargetDummyCommands::openCombatScreen));
        });
    }

    private static int openCombatScreen(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) {
            ctx.getSource().sendFailure(Component.literal("这个命令只能由玩家在游戏里使用"));
            return 0;
        }
        LOGGER.info("[targetdummy] 服务端执行 /combat，向 {} 发送 open_combat 包", player.getName().getString());
        Net.openCombat(player);
        ctx.getSource().sendSuccess(() -> Component.literal("正在打开战斗数字设置"), false);
        return 1;
    }

    /** 取出玩家准星指向的假人，没对准就给提示并返回 null */
    private static TargetDummyEntity lookAt(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.literal("这个命令只能由玩家在游戏里使用"));
            return null;
        }
        HitResult hit = player.pick(6.0, 0.0f, false);
        if (hit instanceof EntityHitResult entityHit
                && entityHit.getEntity() instanceof TargetDummyEntity dummy) {
            return dummy;
        }
        source.sendFailure(Component.literal("请先用准星对准一个训练假人，再执行命令"));
        return null;
    }

    private static int setMaxHealth(CommandContext<CommandSourceStack> ctx) {
        TargetDummyEntity dummy = lookAt(ctx.getSource());
        if (dummy == null) {
            return 0;
        }
        float value = FloatArgumentType.getFloat(ctx, "value");
        dummy.setMaxHealth(value);
        ctx.getSource().sendSuccess(
                () -> Component.literal("假人血量上限已改为 " + value + "，并已回满"), false);
        return 1;
    }

    private static int setRegen(CommandContext<CommandSourceStack> ctx) {
        TargetDummyEntity dummy = lookAt(ctx.getSource());
        if (dummy == null) {
            return 0;
        }
        float value = FloatArgumentType.getFloat(ctx, "value");
        dummy.setRegenPerSecond(value);
        ctx.getSource().sendSuccess(() -> Component.literal(
                value <= 0.0f ? "假人已关闭自动回血" : "假人回血速度已改为每秒 " + value + " 点"), false);
        return 1;
    }

    private static int setRespawn(CommandContext<CommandSourceStack> ctx) {
        TargetDummyEntity dummy = lookAt(ctx.getSource());
        if (dummy == null) {
            return 0;
        }
        int seconds = IntegerArgumentType.getInteger(ctx, "seconds");
        dummy.setRespawnTicks(seconds * 20);
        ctx.getSource().sendSuccess(
                () -> Component.literal("假人复活时间已改为 " + seconds + " 秒"), false);
        return 1;
    }

    /** 删除准星指向的假人：装备先还给玩家，再移除实体 */
    private static int remove(CommandContext<CommandSourceStack> ctx) {
        ServerPlayer player = ctx.getSource().getPlayer();
        TargetDummyEntity dummy = lookAt(ctx.getSource());
        if (player == null || dummy == null) {
            return 0;
        }
        dummy.removeDummy(player);
        player.inventoryMenu.broadcastChanges();
        ctx.getSource().sendSuccess(() -> Component.literal("训练假人已删除，身上的装备已归还"), false);
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        TargetDummyEntity dummy = lookAt(source);
        if (dummy == null) {
            return 0;
        }
        String stats = String.format(Locale.ROOT,
                "血量 %.1f / %.1f ｜ 回血 %.2f 点/秒 ｜ 复活 %.1f 秒",
                dummy.getHealth(), dummy.getMaxHealth(),
                dummy.getRegenPerSecond(), dummy.getRespawnTicks() / 20.0f);
        source.sendSuccess(() -> Component.literal(stats), false);

        StringBuilder equipment = new StringBuilder("装备：");
        boolean any = false;
        for (EquipmentSlot slot : EQUIPMENT_ORDER) {
            ItemStack stack = dummy.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                any = true;
                equipment.append(slot.getName()).append('=').append(stack.getHoverName().getString()).append(' ');
            }
        }
        if (!any) {
            equipment.append("无");
        }
        source.sendSuccess(() -> Component.literal(equipment.toString()), false);
        return 1;
    }
}
