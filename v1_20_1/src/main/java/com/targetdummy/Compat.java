package com.targetdummy;

/**
 * 1.20.1 的版本差异点：
 * 1) 这个版本的 ResourceLocation 构造器还是 public；
 * 2) EquipmentSlot 查找是 LivingEntity 的静态方法（1.21.1 改成了实例方法）。
 */
public final class Compat {
    private Compat() {
    }

    public static net.minecraft.resources.ResourceLocation id(String namespace, String path) {
        return new net.minecraft.resources.ResourceLocation(namespace, path);
    }

    public static net.minecraft.resources.ResourceLocation id(String path) {
        return new net.minecraft.resources.ResourceLocation(path);
    }

    public static net.minecraft.world.entity.EquipmentSlot slotForItem(
            net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.item.ItemStack stack) {
        return net.minecraft.world.entity.LivingEntity.getEquipmentSlotForItem(stack);
    }
}
