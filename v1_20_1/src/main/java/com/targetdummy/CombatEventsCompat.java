package com.targetdummy;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;

/**
 * 1.20.1 的 Fabric 还没有 AFTER_DAMAGE 事件，退而用伤害前的 ALLOW_DAMAGE 通知；
 * 致死一击同样靠 AFTER_DEATH 兜底。
 */
final class CombatEventsCompat {
    private CombatEventsCompat() {
    }

    static void register() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (amount > 0.0f) {
                CombatEvents.notifyAttacker(entity, source, amount);
            }
            return true;
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> CombatEvents.notifyAttacker(entity, source, 0.0f));
    }
}
