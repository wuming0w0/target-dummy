package com.targetdummy;

/**
 * 1.21.1 的版本差异点。两个文件件：
 * 1) 1.21.1 的 ResourceLocation 构造器是 private，只能走静态工厂；
 * 2) EquipmentSlot 查找从静态方法变成了实例方法。
 */
public final class Compat {
    private Compat() {
    }

    /** 造一个带命名空间的资源 id（1.21.1 之后不能 new ResourceLocation 了） */
    public static net.minecraft.resources.ResourceLocation id(String namespace, String path) {
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    /** 造一个 minecraft 命名空间的资源 id */
    public static net.minecraft.resources.ResourceLocation id(String path) {
        return net.minecraft.resources.ResourceLocation.withDefaultNamespace(path);
    }

    public static net.minecraft.world.entity.EquipmentSlot slotForItem(
            net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.item.ItemStack stack) {
        return entity.getEquipmentSlotForItem(stack);
    }
}
