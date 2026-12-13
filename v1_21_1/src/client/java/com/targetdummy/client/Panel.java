package com.targetdummy.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/**
 * 面板外观（1.21.1 版）：直接借用原版 GUI 图集里的贴图，材质包可以覆盖。
 * 1.21.1 还没有 container/slot/* 那些空槽图标，所以空槽只画底框。
 */
public final class Panel {
    private static final ResourceLocation PANEL_SPRITE = ResourceLocation.withDefaultNamespace("popup/background");
    private static final ResourceLocation SLOT_SPRITE = ResourceLocation.withDefaultNamespace("container/slot");

    private Panel() {
    }

    /** 面板底：原版 popup/background（九宫格拉伸） */
    public static void panel(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.blitSprite(PANEL_SPRITE, x, y, w, h);
    }

    /** 一个物品格：原版 container/slot（18×18） */
    public static void slot(GuiGraphics graphics, int x, int y, int size) {
        graphics.blitSprite(SLOT_SPRITE, x, y, size, size);
    }

    /** 在面板里画假人的 3D 预览（跟随鼠标转头，沿用原版背包的绘制逻辑） */
    public static void entityPreview(GuiGraphics graphics, int x1, int y1, int x2, int y2, int scale,
                                     float mouseX, float mouseY, LivingEntity entity) {
        InventoryScreen.renderEntityInInventoryFollowsMouse(
                graphics, x1, y1, x2, y2, scale, 0.0625f, mouseX, mouseY, entity);
    }
}
