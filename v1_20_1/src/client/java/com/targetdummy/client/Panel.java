package com.targetdummy.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;

/**
 * 面板外观（1.20.1 版）。1.20.1 的 GuiGraphics 还没有 blitSprite，
 * 也不保证 popup/background 这类图集贴图存在，所以改用纯色矩形拼出深色面板 + 浅灰描边 + 内凹格子。
 */
public final class Panel {
    private static final int PANEL_BG = 0xF0101010;
    private static final int PANEL_BORDER = 0xFF3A3A3A;
    private static final int SLOT_BG = 0xFF373737;
    private static final int SLOT_BORDER = 0xFF8B8B8B;

    private Panel() {
    }

    /** 面板底：深色半透明 + 1px 浅灰描边 */
    public static void panel(GuiGraphics graphics, int x, int y, int w, int h) {
        graphics.fill(x, y, x + w, y + h, PANEL_BG);
        graphics.fill(x, y, x + w, y + 1, PANEL_BORDER);
        graphics.fill(x, y + h - 1, x + w, y + h, PANEL_BORDER);
        graphics.fill(x, y + 1, x + 1, y + h - 1, PANEL_BORDER);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, PANEL_BORDER);
    }

    /** 一个物品格：浅灰外框 + 内凹深色底（原版格子是 18×18） */
    public static void slot(GuiGraphics graphics, int x, int y, int size) {
        graphics.fill(x, y, x + size, y + size, SLOT_BORDER);
        graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, SLOT_BG);
    }

    /**
     * 在面板里画假人的 3D 预览（跟随鼠标转头，沿用原版背包的绘制逻辑）。
     * 注意 1.20.1 的接口锚点就是「脚底」：模型从锚点向正上方生长，
     * 所以要让模型视觉居中，锚点必须放在框中心**下方**约半个身高的位置。
     *
     * 旋转这里有两处坑（都会表现成「模型像陀螺一样乱转」）：
     * 1) 这个方法收的是「鼠标相对模型锚点」的偏移（内部再 /40 求 atan），
     *    传屏幕绝对坐标会让 atan 直接饱和 → 模型被死死拧到极限角度；
     * 2) 它只改 yBodyRot / yHeadRot / xRot 这些「目标值」，而渲染插值用的是
     *    对应的 *O（上一帧）字段 —— 起点仍是假人在地图里的真实朝向，
     *    于是每帧都在「真实朝向 → 目标朝向」之间插值，看着就是一直在抽着转。
     *    所以进渲染前把起点也设成同一组目标值，渲染后复原。
     */
    public static void entityPreview(GuiGraphics graphics, int x1, int y1, int x2, int y2, int scale,
                                     float mouseX, float mouseY, LivingEntity entity) {
        int cx = (x1 + x2) / 2;
        int center = (y1 + y2) / 2;
        // 1.95（假人碰撞箱高）× 20（scale）≈ 39 像素高的模型。
        // 0.55 是实测值：1.20.1 只认脚底锚点，而头盔顶面在等距视角下还会往上多画十几个像素，
        // 所以取 0.55（而不是几何上的 0.5）才能让上下留白一致。0.5 → 偏下，0.73 → 贴底。
        int modelPx = Math.round(entity.getBbHeight() * scale);
        int feetY = center + Math.round(modelPx * 0.55f);
        // 模型再高也不让脚踩出框底
        feetY = Math.min(feetY, y2 - 2);

        // 鼠标偏移（相对模型中心），原版背包就是这么算的
        float mx = cx - mouseX;
        float my = (feetY - entity.getBbHeight() * scale * 0.5f) - mouseY;

        // 这组公式与原版 renderEntityInInventoryFollowsMouse 内部完全一致，用来提前算出目标朝向
        float f = (float) Math.atan(mx / 40.0f);
        float g = (float) Math.atan(my / 40.0f);
        float bodyYaw = 180.0f + f * 20.0f;
        float headYaw = 180.0f + f * 40.0f;
        float pitch = -g * 20.0f;

        float oldBodyRotO = entity.yBodyRotO;
        float oldXRotO = entity.xRotO;
        entity.yBodyRotO = bodyYaw;
        entity.yHeadRotO = headYaw;
        entity.xRotO = pitch;

        InventoryScreen.renderEntityInInventoryFollowsMouse(
                graphics, cx, feetY, scale, mx, my, entity);

        // 原版方法只复原了 yBodyRot / yRot / xRot / yHeadRot(O)，这两个是我们自己动的，得自己还回去
        entity.yBodyRotO = oldBodyRotO;
        entity.xRotO = oldXRotO;
    }
}
