package com.targetdummy;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;

/**
 * 1.21.1 有 AFTER_DAMAGE 事件，能拿到实际造成的伤害，还不会误报被格挡的攻击。
 */
final class CombatEventsCompat {
    private CombatEventsCompat() {
    }

    static void register() {
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
            if (!blocked && damageTaken > 0.0f) {
                CombatEvents.notifyAttacker(entity, source, baseDamageTaken);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> CombatEvents.notifyAttacker(entity, source, 0.0f));
    }
}
