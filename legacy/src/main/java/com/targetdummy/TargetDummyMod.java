package com.targetdummy;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

/**
 * 1.20.1 / 1.21.1 共用的模组入口：注册实体类型、生成蛋，并把生成蛋塞进创造模式「生成蛋」栏。
 * 两个版本这部分 API 完全一致，所以只有这一份。
 */
public class TargetDummyMod implements ModInitializer {
    public static final String MOD_ID = "targetdummy";

    private static final ResourceLocation DUMMY_ID = Compat.id(MOD_ID, "target_dummy");
    private static final ResourceLocation SPAWN_EGG_ID = Compat.id(MOD_ID, "target_dummy_spawn_egg");

    public static final EntityType<TargetDummyEntity> TARGET_DUMMY = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            DUMMY_ID,
            EntityType.Builder.of(TargetDummyEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .clientTrackingRange(10)
                    .build(MOD_ID + ":target_dummy"));

    /** 生成蛋颜色：深灰蛋壳 + 浅灰斑点 */
    public static final Item TARGET_DUMMY_SPAWN_EGG = Registry.register(
            BuiltInRegistries.ITEM,
            SPAWN_EGG_ID,
            new SpawnEggItem(TARGET_DUMMY, 0x6E6E6E, 0x2F2F2F, new Item.Properties()));

    /** 原版「生成蛋」创造栏（1.20.1 / 1.21.1 里 CreativeModeTabs.SPAWN_EGGS 是 private，只能按 id 造 key） */
    private static final ResourceKey<CreativeModeTab> SPAWN_EGGS_TAB =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, Compat.id("spawn_eggs"));

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(TARGET_DUMMY, TargetDummyEntity.createAttributes());
        ItemGroupEvents.modifyEntriesEvent(SPAWN_EGGS_TAB).register(entries -> entries.accept(TARGET_DUMMY_SPAWN_EGG));
        TargetDummyCommands.register();
        Net.initCommon();
        CombatEvents.register();
    }
}
