package com.targetdummy.client.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 每 tick 对比范围内生物的血量变化：掉血且近期被玩家攻击 → 准心伤害数字（带暴击变色）；
 * 回血 → 敌人头顶的绿色回血数字。暴击在攻击瞬间用原版 canCriticalAttack 的条件预判。
 */
public final class CombatTracker {
    private static final long ATTACK_WINDOW_TICKS = 40;

    private final CombatConfig config;
    private final CrosshairNumbers crosshair;
    private final HealNumbers heals;
    private final DpsTracker dps;
    private final Map<Integer, Float> lastHealth = new HashMap<>();
    private final Map<Integer, Attack> lastAttack = new HashMap<>();
    private final Set<Integer> seen = new HashSet<>();
    private long tickCounter = 0;

    public CombatTracker(CombatConfig config, CrosshairNumbers crosshair, HealNumbers heals, DpsTracker dps) {
        this.config = config;
        this.crosshair = crosshair;
        this.heals = heals;
        this.dps = dps;
    }

    public InteractionResult onAttack(Player player, Level level, InteractionHand hand, Entity target, EntityHitResult hit) {
        if (target instanceof LivingEntity) {
            lastAttack.put(target.getId(), new Attack(tickCounter, isCriticalHit(player, target)));
        }
        return InteractionResult.PASS;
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
        // 三个显示全关时不必遍历实体
        if (!config.showDamage && !config.showHealing && !config.showDps) {
            lastHealth.clear();
            lastAttack.clear();
            return;
        }

        double rangeSq = config.trackRange * config.trackRange;
        seen.clear();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || entity == mc.player) {
                continue;
            }
            if (entity.distanceToSqr(mc.player) > rangeSq) {
                continue;
            }
            int id = entity.getId();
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
                    crosshair.spawn(id, diff, wasCrit(id));
                }
                // DPS 只统计玩家自己造成的伤害
                if (own) {
                    this.dps.recordHit(diff);
                }
            } else if (diff < 0.0f && config.showHealing) {
                heals.spawn(id, headPos(entity), -diff);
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

    private static Vec3 headPos(Entity entity) {
        return new Vec3(entity.getX(), entity.getY() + entity.getBbHeight() + 0.3, entity.getZ());
    }

    private record Attack(long tick, boolean crit) {
    }
}