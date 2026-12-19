package com.targetdummy;

import com.targetdummy.common.DummyEffectsData;
import com.targetdummy.common.SkinNames;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 训练假人：血量默认和玩家一致（20），被打死后原地复活，一段时间没挨打就自动回血。
 * 血量上限、回血速度、复活时间可在游戏内用 /targetdummy 命令调整，
 * 手持装备右键穿戴，潜行 + 空手右键逐件脱下。
 */
public class TargetDummyEntity extends Mob {
    /** 默认复活等待：60 tick = 3 秒 */
    public static final int DEFAULT_RESPAWN_TICKS = 60;
    /** 距上次受击超过多少 tick 开始回血，100 tick = 5 秒 */
    public static final int REGEN_DELAY_TICKS = 100;
    /** 默认每秒回血量 */
    public static final float DEFAULT_REGEN_PER_SECOND = 1.0f;

    /** 潜行空手右键时的脱装备顺序 */
    private static final EquipmentSlot[] UNEQUIP_ORDER = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.OFFHAND, EquipmentSlot.MAINHAND
    };

    /** 配置面板里可操作的槽位，下标与面板布局（两列各三行）一一对应 */
    public static final EquipmentSlot[] PANEL_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
    };

    /** 自定义皮肤对应的正版玩家名（空串 = 用默认僵尸外观） */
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
    /** 锁血时掉血保留的 tick 数，保证客户端收到一次掉血飘出伤害数字后再回满 */
    private static final int HEALTH_LOCK_HOLD_TICKS = 2;

    private int respawnTicks = DEFAULT_RESPAWN_TICKS;
    private float regenPerSecond = DEFAULT_REGEN_PER_SECOND;
    private int lastHurtTick = -REGEN_DELAY_TICKS;
    /** 本次受伤的护甲/附魔减免前原始伤害，只给锁血模式生成伤害明细用，无需存档与同步 */
    private float lastRawHurt;

    public TargetDummyEntity(EntityType<? extends TargetDummyEntity> type, Level level) {
        super(type, level);
        this.setNoAi(true);            // 没有 AI：不移动、不找目标、不反击
        this.setPersistenceRequired(); // 不会因为离玩家太远而被刷掉
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setDropChance(slot, 0.0f); // 装备死亡不掉落
        }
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
            MobEffect effect = instance.getEffect().value();
            Identifier key = BuiltInRegistries.MOB_EFFECT.getKey(effect);
            if (key != null) {
                levels.put(key.toString(), instance.getAmplifier() + 1);
            }
        }
        String data = DummyEffectsData.format(levels);
        if (!data.equals(this.entityData.get(DATA_EFFECTS))) {
            this.entityData.set(DATA_EFFECTS, data);
        }
    }

    private static Holder<MobEffect> resolveEffect(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        Identifier key = Identifier.tryParse(DummyEffectsData.normalizeId(id));
        if (key == null) {
            return null;
        }
        MobEffect effect = BuiltInRegistries.MOB_EFFECT.getValue(key);
        return effect == null ? null : BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
    }

    /** 假人是测试目标：任何原版或模组效果都放行（不受实体类型标签免疫影响） */
    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return true;
    }

    /** 原版怪物只在准星指着时才显示名牌，这里让有名字的假人始终显示头顶名字 */
    @Override
    public void setCustomName(Component name) {
        super.setCustomName(name);
        this.setCustomNameVisible(name != null);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0); // 抗击退，方便站桩输出
    }

    public int getRespawnTicks() {
        return this.respawnTicks;
    }

    public void setRespawnTicks(int ticks) {
        this.respawnTicks = Math.max(1, ticks);
    }

    public float getRegenPerSecond() {
        return this.regenPerSecond;
    }

    public void setRegenPerSecond(float value) {
        this.regenPerSecond = Math.max(0.0f, value);
    }

    /** 调整血量上限并直接回满，方便重新开始一轮测试；入口自身再夹取一次，不依赖调用方 */
    public void setMaxHealth(float value) {
        float clamped = Float.isFinite(value) ? Math.max(1.0f, Math.min(value, 1024.0f)) : 20.0f;
        AttributeInstance attribute = this.getAttribute(Attributes.MAX_HEALTH);
        if (attribute != null) {
            attribute.setBaseValue(clamped);
        }
        this.setHealth(clamped);
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        this.lastRawHurt = amount;
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt) {
            this.lastHurtTick = this.tickCount;
        }
        return hurt;
    }

    /**
     * 无限血量：护甲/附魔/抗性照常参与计算、伤害吸收盾照常消耗，但血量保持不动、不会进入死亡流程。
     * 这样血量不会掉到 0.01 后出现「后续打不动」的问题，每次受击都能稳定触发数字与 DPS；
     * 客户端数字与 DPS 由服务端的锁血受击通知直接驱动（血量没变，不能靠客户端血量差）。
     */
    @Override
    protected void actuallyHurt(ServerLevel level, DamageSource source, float amount) {
        if (this.isHealthLocked()) {
            float damage = this.getDamageAfterMagicAbsorb(source, this.getDamageAfterArmorAbsorb(source, amount));
            if (damage <= 0.0f) {
                return;
            }
            float absorbed = Math.min(this.getAbsorptionAmount(), damage);
            if (absorbed > 0.0f) {
                this.setAbsorptionAmount(this.getAbsorptionAmount() - absorbed);
            }
            this.lastHurtTick = this.tickCount;
            DummyCombatEvents.notifyLockedHit(this, source, damage, this.lastRawHurt);
            return;
        }
        super.actuallyHurt(level, source, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            // 服务端复活后只同步血量，不会同步 deathTime / dead。
            // 26.3 的 isDeadOrDying() 还会检查 dead 标记：客户端收到死亡事件时会把它置 true，
            // 所以必须按血量判断复活并主动清 dead，否则血量回满后仍永远判定为死亡、一直倒地。
            if (this.getHealth() > 0.0f && (this.dead || this.deathTime > 0)) {
                this.dead = false;
                this.deathTime = 0;
            }
            return;
        }
        this.syncEffectData();
        if (this.isHealthLocked()) {
            if (this.getHealth() < this.getMaxHealth()
                    && this.tickCount - this.lastHurtTick >= HEALTH_LOCK_HOLD_TICKS) {
                this.setHealth(this.getMaxHealth());
            }
            return;
        }
        if (this.isAlive()
                && this.regenPerSecond > 0.0f
                && this.tickCount - this.lastHurtTick > REGEN_DELAY_TICKS
                && this.getHealth() < this.getMaxHealth()) {
            this.heal(this.regenPerSecond / 20.0f);
        }
    }

    @Override
    protected void tickDeath() {
        // 故意不调用 super.tickDeath()：原版在 deathTime >= 20 时会把实体从世界移除，
        // 我们要的是「倒地动画播完后原地满血站起来」，所以自己接管整个死亡计时。
        // 客户端只推进倒地动画：复活时机由服务端决定（respawnTicks 不参与同步），
        // 客户端等血量同步回来后在 tick() 里清 deathTime，否则调大复活时间时客户端会在 3 秒提前站起来。
        if (this.level().isClientSide()) {
            this.deathTime++;
            return;
        }
        this.deathTime++;
        if (this.deathTime >= this.respawnTicks) {
            this.deathTime = 0;
            this.dead = false;
            this.setHealth(this.getMaxHealth());
            this.setDeltaMovement(0.0, 0.0, 0.0);
            this.lastHurtTick = this.tickCount;
        }
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        // 假人是测试工具：不掉经验、不掉装备，复活后原样继续用
    }

    @Override
    protected void dropExperience(ServerLevel level, Entity entity) {
        // 同上：死亡不给经验球
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    /**
     * 假人不可被指令击杀：26.3 的 /kill 走 Entity#kill(ServerLevel)（LivingEntity 默认转成致伤），
     * 这里整个拦掉，既不移除也不进入死亡/复活流程，六格装备原样保留。
     * 删除只能走面板、潜行+木棍右键或 /targetdummy remove（removeDummy）。
     */
    @Override
    public void kill(ServerLevel level) {
        // 故意不调用 super：/kill 以及模组直接调用 kill(level) 都不能杀死假人
    }

    /**
     * 兜底拦截以 KILLED 原因的移除（/kill 或模组直接 remove(KILLED)）；
     * 正常删除走 discard()（DISCARDED）、区块卸载走 UNLOADED_*，不受影响。
     */
    @Override
    public void remove(Entity.RemovalReason reason) {
        if (reason == Entity.RemovalReason.KILLED && !this.level().isClientSide()) {
            return;
        }
        super.remove(reason);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);

        // 潜行 + 木棍右键 = 删除这个假人（身上的装备先还给你，背包满了掉脚边）
        if (held.is(Items.STICK) && player.isSecondaryUseActive()) {
            if (!this.level().isClientSide()) {
                this.removeDummy(player);
            }
            return InteractionResult.SUCCESS_SERVER;
        }

        // 木棍 = 配置工具：服务端把当前数值推给客户端，客户端收到后打开面板
        if (held.is(Items.STICK)) {
            if (!this.level().isClientSide() && player instanceof ServerPlayer serverPlayer) {
                ServerPlayNetworking.send(serverPlayer, new UpdateDummyPayload(
                        this.getId(), this.getMaxHealth(), this.regenPerSecond, this.respawnTicks));
            }
            return InteractionResult.SUCCESS_SERVER;
        }

        // 潜行 + 空手：按顺序脱下一件装备还给玩家
        if (player.isSecondaryUseActive()) {
            if (held.isEmpty()) {
                if (!this.level().isClientSide()) {
                    this.unequipOne(player);
                }
                return InteractionResult.SUCCESS_SERVER;
            }
            return InteractionResult.PASS;
        }

        // 手持盔甲/鞘翅右键：自动穿戴到对应槽位。
        // 其余物品（弓/弩/三叉戟/盾牌/食物/方块等）右键有自己的用途，必须放行让原版处理，
        // 否则对着假人拉弓、蓄力、投掷、举盾都会被当成「装备」而吞掉右键
        if (!held.isEmpty()) {
            EquipmentSlot slot = this.getEquipmentSlotForItem(held);
            if (slot == null || !slot.isArmor()) {
                return InteractionResult.PASS;
            }
            if (!this.level().isClientSide()) {
                this.equipFromHand(player, slot, held);
            }
            return InteractionResult.SUCCESS_SERVER;
        }

        return super.mobInteract(player, hand);
    }

    /** 把玩家手里的一个物品装到指定槽位 */
    public void equipFromHand(Player player, EquipmentSlot slot, ItemStack held) {
        if (held.isEmpty()) {
            return;
        }
        this.putStack(player, slot, held.copyWithCount(1));
        if (!player.getAbilities().instabuild) {
            // 创造模式下手持物品不消耗，所以换下来的旧装备直接丢弃，
            // 否则每次右键都会凭空多出一个物品。想拿回用潜行 + 空手右键脱下。
            held.shrink(1);
        }
    }

    /** 从玩家背包的指定格子取一个物品装到假人槽位（面板里点背包再点槽位） */
    public void equipFromInventory(Player player, EquipmentSlot slot, int invIndex) {
        Inventory inventory = player.getInventory();
        if (invIndex < 0 || invIndex >= inventory.getContainerSize()) {
            return;
        }
        ItemStack source = inventory.getItem(invIndex);
        if (source.isEmpty() || !this.canEquipTo(source, slot)) {
            return;
        }
        this.putStack(player, slot, source.copyWithCount(1));
        if (!player.getAbilities().instabuild) {
            inventory.removeItem(invIndex, 1);
        }
    }

    /** 物品是否适合装进指定槽位：主手/副手接受任意物品（模组武器、工具、盾牌等），护甲槽按原版装备组件匹配 */
    public boolean canEquipTo(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) {
            return false;
        }
        if (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) {
            return true;
        }
        return this.getEquipmentSlotForItem(stack) == slot;
    }

    /** shift 快捷穿戴：不问目标槽位，用物品自身的适配槽位自动装上 */
    public void equipAutoSlot(Player player, int invIndex) {
        Inventory inventory = player.getInventory();
        if (invIndex < 0 || invIndex >= inventory.getContainerSize()) {
            return;
        }
        ItemStack source = inventory.getItem(invIndex);
        if (source.isEmpty()) {
            return;
        }
        EquipmentSlot slot = this.getEquipmentSlotForItem(source);
        if (slot != null) {
            this.equipFromInventory(player, slot, invIndex);
        }
    }

    /** 装卸后立即把六个面板槽位的当前装备广播给跟踪玩家，不等下一 tick 的原版检测 */
    public void syncEquipment() {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        List<Pair<EquipmentSlot, ItemStack>> items = new ArrayList<>();
        for (EquipmentSlot slot : PANEL_SLOTS) {
            items.add(Pair.of(slot, this.getItemBySlot(slot).copy()));
        }
        serverLevel.getChunkSource().sendToTrackingPlayers(
                this, new ClientboundSetEquipmentPacket(this.getId(), items));
    }

    /** 把指定槽位的装备卸下来还给玩家，背包满了就掉在脚边 */
    public void unequipTo(Player player, EquipmentSlot slot) {
        ItemStack stack = this.getItemBySlot(slot);
        if (stack.isEmpty()) {
            return;
        }
        this.setItemSlot(slot, ItemStack.EMPTY);
        this.giveBack(player, stack);
    }

    /**
     * 删除假人：六个槽位的装备先还给玩家（背包满了掉在脚边），然后把自己从世界移除。
     * 只在服务端调用；面板按钮、潜行+木棍右键、/targetdummy remove 三条路最终都走到这里。
     */
    public void removeDummy(Player player) {
        if (this.level().isClientSide()) {
            return;
        }
        for (EquipmentSlot slot : PANEL_SLOTS) {
            ItemStack stack = this.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                this.setItemSlot(slot, ItemStack.EMPTY);
                if (player != null) {
                    this.giveBack(player, stack);
                } else if (this.level() instanceof ServerLevel serverLevel) {
                    this.spawnAtLocation(serverLevel, stack);
                }
            }
        }
        this.discard();
    }

    /** 装上装备并处理被换下来的那一件：生存模式还回背包，创造模式直接丢弃 */
    private void putStack(Player player, EquipmentSlot slot, ItemStack stack) {
        ItemStack previous = this.getItemBySlot(slot).copy();
        this.setItemSlot(slot, stack);
        if (!previous.isEmpty() && !player.getAbilities().instabuild) {
            this.giveBack(player, previous);
        }
    }

    private void giveBack(Player player, ItemStack stack) {
        if (!player.addItem(stack) && this.level() instanceof ServerLevel serverLevel) {
            this.spawnAtLocation(serverLevel, stack);
        }
    }

    private void unequipOne(Player player) {
        for (EquipmentSlot slot : UNEQUIP_ORDER) {
            ItemStack stack = this.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                this.unequipTo(player, slot);
                return;
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("RespawnTicks", this.respawnTicks);
        output.putFloat("RegenPerSecond", this.regenPerSecond);
        output.putString("SkinName", this.getSkinName());
        output.putBoolean("HealthLocked", this.isHealthLocked());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        // 存档可能来自旧版本或被手改：读档时统一夹回合法范围，避免 0 / 负数 / NaN 写进逻辑
        int respawn = input.getIntOr("RespawnTicks", DEFAULT_RESPAWN_TICKS);
        this.respawnTicks = Math.max(1, Math.min(respawn, 600 * 20));
        float regen = input.getFloatOr("RegenPerSecond", DEFAULT_REGEN_PER_SECOND);
        this.regenPerSecond = Float.isFinite(regen)
                ? Math.max(0.0f, Math.min(regen, 1024.0f)) : DEFAULT_REGEN_PER_SECOND;
        String skin = input.getStringOr("SkinName", "");
        this.setSkinName(SkinNames.isValid(skin) ? skin : "");
        this.setHealthLocked(input.getBooleanOr("HealthLocked", false));
        // 存档时如果正躺在地上，读档后直接满血站起来，
        // 避免「死亡后立刻下线，再上线假人一直倒地」的情况。
        this.deathTime = 0;
        if (this.getHealth() <= 0.0f) {
            this.dead = false;
            this.setHealth(this.getMaxHealth());
        }
    }
}
