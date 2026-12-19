package com.targetdummy;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;

/**
 * 服务端伤害监听：玩家用弓、弩、三叉戟、长矛以及模组武器/法术命中生物时，
 * 告诉该玩家客户端「这个目标是我打的、是否暴击」，让伤害数字和 DPS 把这些伤害也算进去。
 */
public final class DummyCombatEvents {
    private DummyCombatEvents() {
    }

    public static void register() {
        // 非致死伤害走 AFTER_DAMAGE；致死一击 Fabric 会跳过 AFTER_DAMAGE，由 AFTER_DEATH 补上
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
            if (!blocked && damageTaken > 0.0f) {
                notifyAttacker(entity, source, baseDamageTaken);
            }
        });
        // 致死一击没有 AFTER_DAMAGE，原始伤害未知传 0
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> notifyAttacker(entity, source, 0.0f));
    }

    private static void notifyAttacker(LivingEntity victim, DamageSource source, float baseDamage) {
        ServerPlayer player = attackerOf(source);
        if (player != null && player != victim) {
            boolean crit = source.getDirectEntity() instanceof AbstractArrow arrow && arrow.isCritArrow();
            ServerPlayNetworking.send(player, new HitNotifyPayload(victim.getId(), crit, baseDamage));
        }
    }

    /** 锁血假人受击：血量不变，直接把本次实际伤害发给攻击玩家，用于飘数字与计入 DPS */
    static void notifyLockedHit(LivingEntity victim, DamageSource source, float damage, float rawDamage) {
        ServerPlayer player = attackerOf(source);
        if (player != null && player != victim) {
            boolean crit = source.getDirectEntity() instanceof AbstractArrow arrow && arrow.isCritArrow();
            ServerPlayNetworking.send(player,
                    new DummyDamagePayload(victim.getId(), damage, crit, rawDamage > damage ? rawDamage : 0.0f));
        }
    }

    /** 沿伤害来源（含投射物 / 效果云 / 宠物的所有者链）找施害玩家，找不到返回 null */
    private static ServerPlayer attackerOf(DamageSource source) {
        ServerPlayer player = resolvePlayer(source.getEntity(), 0);
        if (player == null) {
            player = resolvePlayer(source.getDirectEntity(), 0);
        }
        return player;
    }

    /** 沿投射物 / 效果云 / 宠物的所有者链找施害玩家，兼容模组武器、法术与召唤物 */
    private static ServerPlayer resolvePlayer(Entity entity, int depth) {
        if (entity == null || depth > 4) {
            return null;
        }
        if (entity instanceof ServerPlayer player) {
            return player;
        }
        Entity owner = null;
        if (entity instanceof TraceableEntity traceable) {
            owner = traceable.getOwner();
        }
        if (owner == null && entity instanceof OwnableEntity ownable) {
            owner = ownable.getOwner();
        }
        if (owner == null || owner == entity) {
            return null;
        }
        return resolvePlayer(owner, depth + 1);
    }
}
