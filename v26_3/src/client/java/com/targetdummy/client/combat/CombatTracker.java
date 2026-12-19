package com.targetdummy.client.combat;

import com.targetdummy.TargetDummyEntity;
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
 * 每 tick 对比范围内生物的血量池（血量 + 伤害吸收）变化：掉血且近期被玩家攻击 → 准心伤害数字（带暴击变色）。
 * 暴击在攻击瞬间用原版 canCriticalAttack 的条件预判。
 *
 * <p>归属规则：一次玩家攻击只认领下一次实际掉血（pending 标志消费掉），窗口收紧到 0.6 秒，
 * 避免打完目标后火焰 / 中毒等持续伤害被误算成玩家伤害。
 * 锁血（无限血）假人血量不变，由服务端的受击包直接驱动数字与 DPS，本类跳过它们的血量对比。
 */
public final class CombatTracker {
    /** 攻击 / 命中通知到实际掉血包到达的容错窗口（12 tick = 0.6 秒） */
    private static final long ATTACK_WINDOW_TICKS = 12;

    private final CombatConfig config;
    private final CrosshairNumbers crosshair;
    private final DpsTracker dps;
    /** 上次记录的血量池：血量 + 伤害吸收（吸收盾先掉血，只看血量会漏计吸收盾期间的伤害） */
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
            lastAttack.put(target.getId(), new Attack(tickCounter, isCriticalHit(player, target), 0.0f, true));
        }
        return InteractionResult.PASS;
    }

    /** 服务端通知：玩家命中了一个目标（弓、弩、三叉戟、长矛、近战等），记为一次自己的命中，附带原始伤害 */
    public void onServerHit(int entityId, boolean crit, float baseDamage) {
        Attack old = lastAttack.get(entityId);
        boolean recent = old != null && tickCounter - old.tick() <= ATTACK_WINDOW_TICKS;
        boolean keepCrit = recent && old.crit();
        float keepRaw = recent ? old.baseDamage() : 0.0f;
        // 近战在 onAttack 里已经登记过待结算；弓 / 弩 / 三叉戟 / 长矛等客户端没触发 onAttack 的由这里开启一次待结算
        boolean pending = recent ? old.pending() : true;
        lastAttack.put(entityId, new Attack(tickCounter, crit || keepCrit,
                baseDamage > 0.0f ? baseDamage : keepRaw, pending));
    }

    /** 服务端通知：锁血（无限血）假人受击，血量没变，直接用服务端算好的实际伤害飘数字并计入 DPS */
    public void onDummyDamage(int entityId, float amount, boolean crit, float baseDamage) {
        if (amount <= 0.0f || (!config.showDamage && !config.showDps)) {
            return;
        }
        Attack old = lastAttack.get(entityId);
        boolean isCrit = crit || wasCrit(entityId);
        if (old != null) {
            // 这次受击由本包结算，清掉待命中标记与原始伤害，避免后续被误认成玩家伤害
            lastAttack.put(entityId, new Attack(old.tick(), old.crit(), 0.0f, false));
        }
        if (config.showDamage) {
            crosshair.spawn(entityId, amount, isCrit, baseDamage > amount ? baseDamage : 0.0f);
        }
        this.dps.recordHit(amount);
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
            // 血量池 = 血量 + 伤害吸收：吸收盾期间的伤害先扣吸收，只看血量会完全漏计
            float pool = living.getHealth() + living.getAbsorptionAmount();
            Float prev = lastHealth.put(id, pool);
            if (prev == null) {
                continue;
            }
            // 锁血假人的血量被服务端锁住不变化，数字与 DPS 由 DummyDamage 包驱动，不走血量差
            if (living instanceof TargetDummyEntity dummy && dummy.isHealthLocked()) {
                continue;
            }
            float diff = prev - pool;
            if (diff > 0.0f) {
                Attack attack = lastAttack.get(id);
                boolean own = attack != null && attack.pending()
                        && tickCounter - attack.tick() <= ATTACK_WINDOW_TICKS;
                if (own) {
                    // 一次命中只认领一次掉血，随后的持续伤害不会被继续当成玩家伤害
                    lastAttack.put(id, new Attack(attack.tick(), attack.crit(), attack.baseDamage(), false));
                }
                if (config.showDamage && (own || !config.onlyOwnHits)) {
                    crosshair.spawn(id, diff, own && attack.crit(), own ? takeBaseDamage(id) : 0.0f);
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
        lastAttack.put(id, new Attack(a.tick(), a.crit(), 0.0f, a.pending()));
        return a.baseDamage();
    }

    private record Attack(long tick, boolean crit, float baseDamage, boolean pending) {
    }
}
