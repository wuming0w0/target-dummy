package com.targetdummy;

import com.mojang.datafixers.util.Pair;
import com.targetdummy.common.SkinNames;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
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

import java.util.ArrayList;
import java.util.List;

/**
 * 训练假人（1.20.1 / 1.21.1 共用）：血量默认 20，被打死后原地复活，脱战一段时间自动回血。
 * 血量上限、回血速度、复活时间可用 /targetdummy 命令或在面板里调整；
 * 手持装备右键穿戴，潜行 + 空手右键逐件脱下。
 */
public class TargetDummyEntity extends DummyBase {
    /** 默认复活等待：60 tick = 3 秒 */
    public static final int DEFAULT_RESPAWN_TICKS = 60;
    /** 距上次受击超过多少 tick 开始回血，100 tick = 5 秒 */
    public static final int REGEN_DELAY_TICKS = 100;
    /** 默认每秒回血量 */
    public static final float DEFAULT_REGEN_PER_SECOND = 1.0f;
    /** 锁血时掉血保留的 tick 数，保证客户端收到一次掉血飘出伤害数字后再回满 */
    private static final int HEALTH_LOCK_HOLD_TICKS = 2;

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

    private int respawnTicks = DEFAULT_RESPAWN_TICKS;
    private float regenPerSecond = DEFAULT_REGEN_PER_SECOND;
    private int lastHurtTick = -REGEN_DELAY_TICKS;
    /** 本次 hurting 的护甲/附魔减免前原始伤害，只给锁血模式生成伤害明细用，无需存档与同步 */
    private float lastRawHurt;

    public TargetDummyEntity(EntityType<? extends TargetDummyEntity> type, Level level) {
        super(type, level);
        this.setNoAi(true);            // 没有 AI：不移动、不找目标、不反击
        this.setPersistenceRequired(); // 不会因为离玩家太远而被刷掉
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setDropChance(slot, 0.0f); // 装备死亡不掉落
        }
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

    /** 原版怪物只在准星指着时才显示名牌，这里让有名字的假人始终显示头顶名字 */
    @Override
    public void setCustomName(Component name) {
        super.setCustomName(name);
        this.setCustomNameVisible(name != null);
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        this.lastRawHurt = amount;
        boolean hurt = super.hurt(source, amount);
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
    protected void actuallyHurt(DamageSource source, float amount) {
        if (this.isHealthLocked() && !this.level().isClientSide()) {
            float damage = this.getDamageAfterMagicAbsorb(source, this.getDamageAfterArmorAbsorb(source, amount));
            if (damage <= 0.0f) {
                return;
            }
            float absorbed = Math.min(this.getAbsorptionAmount(), damage);
            if (absorbed > 0.0f) {
                this.setAbsorptionAmount(this.getAbsorptionAmount() - absorbed);
            }
            this.lastHurtTick = this.tickCount;
            CombatEvents.notifyLockedHit(this, source, damage, this.lastRawHurt);
            return;
        }
        super.actuallyHurt(source, amount);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            // 服务端复活后只同步血量，不会同步 deathTime / dead。
            // 客户端如果血量已经回满却还卡在死亡标记上，直接清掉，否则会一直停在倒地状态。
            if (this.getHealth() > 0.0f && (this.dead || this.deathTime > 0)) {
                this.dead = false;
                this.deathTime = 0;
            }
            return;
        }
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
    public boolean isPushable() {
        return false;
    }

    /**
     * 假人不可被指令击杀：/kill 走 Entity#kill（LivingEntity 默认转成致伤），这里整个拦掉，
     * 既不移除也不进入死亡/复活流程，六格装备原样保留。
     * 删除只能走面板、潜行+木棍右键或 /targetdummy remove（removeDummy）。
     */
    @Override
    public void kill() {
        // 故意不调用 super：/kill 以及模组直接调用 kill() 都不能杀死假人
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
            return InteractionResult.SUCCESS;
        }

        // 木棍 = 配置工具：服务端把当前数值推给客户端，客户端收到后打开面板
        if (held.is(Items.STICK)) {
            if (!this.level().isClientSide() && player instanceof ServerPlayer serverPlayer) {
                Net.sendUpdateTo(serverPlayer, this.getId(),
                        this.getMaxHealth(), this.regenPerSecond, this.respawnTicks);
            }
            return InteractionResult.SUCCESS;
        }

        // 潜行 + 空手：按顺序脱下一件装备还给玩家
        if (player.isSecondaryUseActive()) {
            if (held.isEmpty()) {
                if (!this.level().isClientSide()) {
                    this.unequipOne(player);
                }
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }

        // 手持盔甲/鞘翅右键：自动穿戴到对应槽位。
        // 其余物品（弓/弩/三叉戟/盾牌/食物/方块等）右键有自己的用途，必须放行让原版处理，
        // 否则对着假人拉弓、蓄力、投掷、举盾都会被当成「装备」而吞掉右键
        if (!held.isEmpty()) {
            EquipmentSlot slot = Compat.slotForItem(this, held);
            if (slot == null || !slot.isArmor()) {
                return InteractionResult.PASS;
            }
            if (!this.level().isClientSide()) {
                this.equipFromHand(player, slot, held);
            }
            return InteractionResult.SUCCESS;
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

    /** 物品是否适合装进指定槽位：主手/副手接受任意物品（模组武器、工具、盾牌等），护甲槽按原版装备槽位匹配 */
    public boolean canEquipTo(ItemStack stack, EquipmentSlot slot) {
        if (stack.isEmpty()) {
            return false;
        }
        if (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND) {
            return true;
        }
        return Compat.slotForItem(this, stack) == slot;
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
        EquipmentSlot slot = Compat.slotForItem(this, source);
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
        serverLevel.getChunkSource().broadcast(this, new ClientboundSetEquipmentPacket(this.getId(), items));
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
                } else {
                    this.spawnAtLocation(stack);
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
        if (!player.addItem(stack)) {
            this.spawnAtLocation(stack);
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
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("RespawnTicks", this.respawnTicks);
        tag.putFloat("RegenPerSecond", this.regenPerSecond);
        tag.putString("SkinName", this.getSkinName());
        tag.putBoolean("HealthLocked", this.isHealthLocked());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // 存档可能来自旧版本或被手改：读档时统一夹回合法范围，避免 0 / 负数 / NaN 写进逻辑
        int respawn = tag.contains("RespawnTicks") ? tag.getInt("RespawnTicks") : DEFAULT_RESPAWN_TICKS;
        this.respawnTicks = Math.max(1, Math.min(respawn, 600 * 20));
        float regen = tag.contains("RegenPerSecond") ? tag.getFloat("RegenPerSecond") : DEFAULT_REGEN_PER_SECOND;
        this.regenPerSecond = Float.isFinite(regen)
                ? Math.max(0.0f, Math.min(regen, 1024.0f)) : DEFAULT_REGEN_PER_SECOND;
        String skin = tag.contains("SkinName") ? tag.getString("SkinName") : "";
        this.setSkinName(SkinNames.isValid(skin) ? skin : "");
        this.setHealthLocked(tag.contains("HealthLocked") && tag.getBoolean("HealthLocked"));
        // 存档时如果正躺在地上，读档后直接满血站起来，
        // 避免「死亡后立刻下线，再上线假人一直倒地」的情况。
        this.deathTime = 0;
        if (this.getHealth() <= 0.0f) {
            this.dead = false;
            this.setHealth(this.getMaxHealth());
        }
    }
}
