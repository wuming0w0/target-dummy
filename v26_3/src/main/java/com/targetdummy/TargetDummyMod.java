package com.targetdummy;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.TypedEntityData;

public class TargetDummyMod implements ModInitializer {
    public static final String MOD_ID = "targetdummy";

    public static final ResourceKey<EntityType<?>> DUMMY_KEY = ResourceKey.create(
            Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "target_dummy"));

    public static final EntityType<TargetDummyEntity> TARGET_DUMMY = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            DUMMY_KEY,
            EntityType.Builder.of(TargetDummyEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .clientTrackingRange(10)
                    .build(DUMMY_KEY));

    public static final ResourceKey<Item> SPAWN_EGG_KEY = ResourceKey.create(
            Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, "target_dummy_spawn_egg"));

    public static final Item TARGET_DUMMY_SPAWN_EGG = Registry.register(
            BuiltInRegistries.ITEM,
            SPAWN_EGG_KEY,
            new SpawnEggItem(new Item.Properties()
                    .setId(SPAWN_EGG_KEY)
                    // 26.3 的生成蛋不再通过构造函数传实体类型，而是放在物品数据组件里
                    .component(DataComponents.ENTITY_DATA, TypedEntityData.of(TARGET_DUMMY, new CompoundTag()))));

    public static final ResourceKey<CreativeModeTab> SPAWN_EGGS_TAB = ResourceKey.create(
            Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("spawn_eggs"));

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(TARGET_DUMMY, TargetDummyEntity.createAttributes());
        CreativeModeTabEvents.modifyOutputEvent(SPAWN_EGGS_TAB)
                .register(output -> output.accept(TARGET_DUMMY_SPAWN_EGG));
        TargetDummyCommands.register();
        TargetDummyNetworking.register();
        DummyCombatEvents.register();
    }
}
