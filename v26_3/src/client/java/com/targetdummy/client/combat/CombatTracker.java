package com.targetdummy.client.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 每 tick 对比范围内生物的血量变化：掉血且近期被玩家攻击 → 准心伤害数字（带暴击变色）。
 * 暴击在攻击瞬间用原版 canCriticalAttack 的条件预判。
 */
public final class CombatTracker {
    private static final long ATTACK_WINDOW_TICKS = 40;

    private final CombatConfig config;
    private final CrosshairNumbers crosshair;
    private final DpsTracker dps;
    private final Map<Integer, Float> lastHealth = new HashMap<>();
    private final Map<Integer, Attack> lastAttack = new HashMap<>();
    private final Set<Integer> seen = new HashSet<>();
    private long tickCounter = 0;

    public CombatTracker(CombatConfig config, CrosshairNumbers crosshair, DpsTracker dps) {
        this.config = config;
        this.crosshair = crosshair;
        this.dps = dps;
    }

    public InteractionResult onAttack(Player player, Level level, InteractionHand hand, Entity target, EntityHitResult hit) {
        if (target instanceof LivingEntity) {
            lastAttack.put(target.getId(), new Attack(tickCounter, isCriticalHit(player, target), 0.0f));
        }
        return InteractionResult.PASS;
    }

    /** 服务端通知：玩家命中了一个目标（弓、弩、三叉戟、长矛、近战等），记为一次自己的命中，附带原始伤害 */
    public void onServerHit(int entityId, boolean crit, float baseDamage) {
        Attack old = lastAttack.get(entityId);
        boolean recent = old != null && tickCounter - old.tick() <= 20;
        boolean keepCrit = recent && old.crit();
        float keepRaw = recent ? old.baseDamage() : 0.0f;
        lastAttack.put(entityId, new Attack(tickCounter, crit || keepCrit, baseDamage > 0.0f ? baseDamage : keepRaw));
    }

    // 复刻原版 Player.canCriticalAttack 的条件，在攻击瞬间客户端预判暴击
    private static boolean isCriticalHit(Player player, Entity target) {
        return player.fallDistance > 0.0
                && !player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.isMobilityRestricted()
                && !player.isPassenger()
                && target instanceof LivingEntity
                && !player.isSprinting();
    }

    public void tick(Minecraft mc) {
        tickCounter++;
        if (mc.level == null || mc.player == null) {
            lastHealth.clear();
            lastAttack.clear();
            return;
        }
        // 伤害和 DPS 都关时不必遍历实体
        if (!config.showDamage && !config.showDps) {
            lastHealth.clear();
            lastAttack.clear();
            return;
        }

        double rangeSq = config.trackRange * config.trackRange;
        seen.clear();

        // 走区块实体索引的空间查询并按 LivingEntity 过滤，不再遍历全世界的实体再逐个类型判断，
        // trackRange 调大或场景里实体很多时更省 CPU
        double range = config.trackRange;
        AABB box = new AABB(
                mc.player.getX() - range, mc.player.getY() - range, mc.player.getZ() - range,
                mc.player.getX() + range, mc.player.getY() + range, mc.player.getZ() + range);
        for (LivingEntity living : mc.level.getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate != mc.player && candidate.distanceToSqr(mc.player) <= rangeSq)) {
            int id = living.getId();
            seen.add(id);
            float health = living.getHealth();
            Float prev = lastHealth.put(id, health);
            if (prev == null) {
                continue;
            }
            float diff = prev - health;
            if (diff > 0.0f) {
                boolean own = wasRecentlyAttacked(id);
                if (config.showDamage && (!config.onlyOwnHits || own)) {
                    crosshair.spawn(id, diff, wasCrit(id), own ? takeBaseDamage(id) : 0.0f);
                }
                // DPS 只统计玩家自己造成的伤害
                if (own) {
                    this.dps.recordHit(diff);
                }
            }
        }

        lastHealth.keySet().retainAll(seen);
        lastAttack.entrySet().removeIf(e -> tickCounter - e.getValue().tick() > ATTACK_WINDOW_TICKS || !seen.contains(e.getKey()));
    }

    private boolean wasRecentlyAttacked(int id) {
        Attack a = lastAttack.get(id);
        return a != null && tickCounter - a.tick() <= ATTACK_WINDOW_TICKS;
    }

    private boolean wasCrit(int id) {
        Attack a = lastAttack.get(id);
        return a != null && a.crit() && tickCounter - a.tick() <= ATTACK_WINDOW_TICKS;
    }

    // 原始伤害只给这次掉血用一次，避免下一次没有服务端通知的掉血误用旧值
    private float takeBaseDamage(int id) {
        Attack a = lastAttack.get(id);
        if (a == null || a.baseDamage() <= 0.0f || tickCounter - a.tick() > ATTACK_WINDOW_TICKS) {
            return 0.0f;
        }
        lastAttack.put(id, new Attack(a.tick(), a.crit(), 0.0f));
        return a.baseDamage();
    }

    private record Attack(long tick, boolean crit, float baseDamage) {
    }
}