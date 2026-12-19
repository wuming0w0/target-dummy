package com.targetdummy;

import com.targetdummy.common.DummyEffectsData;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * 1.21.1 的实体同步数据底座：这个版本 defineSynchedData 通过 SynchedEntityData.Builder 注册字段，
 * 假人的自定义皮肤名需要同步给客户端，所以单独放版本胶水里。
 */
public abstract class DummyBase extends Mob {
    private static final EntityDataAccessor<String> DATA_SKIN_NAME =
            SynchedEntityData.defineId(TargetDummyEntity.class, EntityDataSerializers.STRING);
    /**
     * 药水效果等级同步串（如 "minecraft:resistance=2,mymod:blessing=1"）。
     * 原版只把药水数据包发给骑乘者和自己，附近玩家看不到别的实体的药水数据，
     * 所以另用同步数据把假人身上所有生效中的效果（含模组和外部挂的）带给客户端。
     */
    private static final EntityDataAccessor<String> DATA_EFFECTS =
            SynchedEntityData.defineId(TargetDummyEntity.class, EntityDataSerializers.STRING);
    /** 无限血量开关：掉血后短暂保留再立刻回满，客户端也读它来屏蔽锁血回满的绿色回血数字 */
    private static final EntityDataAccessor<Boolean> DATA_HEALTH_LOCKED =
            SynchedEntityData.defineId(TargetDummyEntity.class, EntityDataSerializers.BOOLEAN);

    protected DummyBase(EntityType<? extends TargetDummyEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SKIN_NAME, "");
        builder.define(DATA_EFFECTS, "");
        builder.define(DATA_HEALTH_LOCKED, false);
    }

    public boolean isHealthLocked() {
        return this.entityData.get(DATA_HEALTH_LOCKED);
    }

    public void setHealthLocked(boolean locked) {
        this.entityData.set(DATA_HEALTH_LOCKED, locked);
        if (locked && !this.level().isClientSide()) {
            this.deathTime = 0;
            this.dead = false;
            this.setHealth(this.getMaxHealth());
        }
    }

    public String getSkinName() {
        return this.entityData.get(DATA_SKIN_NAME);
    }

    /** 假人是测试工具：死亡只播倒地动画并原地复活，不触发原版死亡掉落 */
    @Override
    protected void dropAllDeathLoot(net.minecraft.server.level.ServerLevel level,
                                    net.minecraft.world.damagesource.DamageSource source) {
    }

    /** 同上：不给经验球（整合包或模组调高经验/掉落时也不会真正掉东西） */
    @Override
    protected void dropExperience(net.minecraft.world.entity.Entity entity) {
    }

    public void setSkinName(String name) {
        this.entityData.set(DATA_SKIN_NAME, name == null ? "" : name);
    }

    /** 面板里药水效果的下拉选项：效果 id → 当前等级（1 起，0 = 未生效）。读同步数据，客户端也能用 */
    public int getDummyEffectLevel(String id) {
        return DummyEffectsData.parseLevel(this.entityData.get(DATA_EFFECTS), id);
    }

    /** level = 0 表示关闭；任何已注册效果（原版或模组）都能设置，等级上限 IV */
    public void setDummyEffect(String id, int level) {
        if (DummyEffectsData.CLEAR_ALL.equals(id)) {
            this.clearDummyEffects();
            return;
        }
        Holder<MobEffect> effect = resolveEffect(id);
        if (effect == null) {
            return;
        }
        this.removeEffect(effect);
        int clamped = DummyEffectsData.clampLevel(level);
        if (clamped > 0) {
            this.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION,
                    clamped - 1, false, true, true));
        }
        this.syncEffectData();
    }

    /** 一键清空假人身上所有状态效果（含模组与外部挂上的），并立即刷新同步串 */
    public void clearDummyEffects() {
        this.removeAllEffects();
        this.syncEffectData();
    }

    /** 服务端每 tick 把身上所有生效中的效果刷进同步串，外部（含模组）挂的效果也会反映到面板上 */
    private void syncEffectData() {
        Map<String, Integer> levels = new HashMap<>();
        for (MobEffectInstance instance : this.getActiveEffects()) {
            ResourceLocation key = BuiltInRegistries.MOB_EFFECT.getKey(instance.getEffect().value());
            if (key != null) {
                levels.put(key.toString(), instance.getAmplifier() + 1);
            }
        }
        String data = DummyEffectsData.format(levels);
        if (!data.equals(this.entityData.get(DATA_EFFECTS))) {
            this.entityData.set(DATA_EFFECTS, data);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            this.syncEffectData();
        }
    }

    private static Holder<MobEffect> resolveEffect(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        ResourceLocation key = ResourceLocation.tryParse(DummyEffectsData.normalizeId(id));
        if (key == null) {
            return null;
        }
        return BuiltInRegistries.MOB_EFFECT.getHolder(key).orElse(null);
    }

    /** 假人是测试目标：任何原版或模组效果都放行（不受实体类型标签免疫影响） */
    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return true;
    }
}
