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

import java.util.Locale;

/**
 * /targetdummy 系列命令，全部作用于「准星正在指向的那个假人」。
 */
public final class TargetDummyCommands {
    private static final EquipmentSlot[] EQUIPMENT_ORDER = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    private TargetDummyCommands() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) ->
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
                                .executes(TargetDummyCommands::remove))));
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
