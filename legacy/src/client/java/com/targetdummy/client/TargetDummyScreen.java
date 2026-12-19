package com.targetdummy.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.targetdummy.Net;
import com.targetdummy.TargetDummyEntity;
import com.targetdummy.client.combat.CombatUi;
import com.targetdummy.common.NumberInput;
import com.targetdummy.common.SkinNames;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 木棍右键假人弹出的配置面板（1.20.1 / 1.21.1 共用），参照原版背包：
 * 左列装备竖排，中列实时 3D 模型，右列数值设置，底部背包。
 * 三种操作：拖拽换装、点选、shift+左键快装快卸；右键卸下。
 *
 * 整个面板按 UI_SCALE 整体缩小：内容用「逻辑坐标」布局（面板 300x322），
 * 渲染时缩放到屏幕中心，鼠标事件逆变换回逻辑坐标以保证点击/拖拽命中正确。
 */
public class TargetDummyScreen extends Screen {
    /** 整体缩放，越小面板越小；0.75 约为原来的四分之三 */
    private static final float UI_SCALE = 0.75f;
    /** 逻辑面板尺寸（未缩放） */
    private static final int LW = 300;
    private static final int LH = 322;

    private static final int SLOT = 18;
    private static final int GRID_Y = 158;
    private static final int INV_LABEL_Y = 147;
    private static final int STATS_X = 164;
    private static final int STATS_HEAD_Y = 20;
    private static final int STATS_Y = 36;
    private static final int STATS_STEP = 22;
    private static final int STATS_BTN_Y = 104;
    /** 分区标题与分隔线 */
    private static final int DIVIDER_TOP_Y = 142;
    private static final int DIVIDER_SKIN_Y = 238;
    private static final int DIVIDER_BOTTOM_Y = 283;
    private static final int SKIN_HEAD_Y = 243;
    /** 皮肤设置行：外观与药水分区 */
    private static final int SKIN_Y = 259;
    private static final int SKIN_BOX_X = 58;
    private static final int SKIN_BOX_W = 110;
    private static final int SKIN_BTN_X = 172;
    private static final int SKIN_BTN_W = 44;
    private static final int EFFECT_BTN_X = 220;
    private static final int EFFECT_BTN_W = 64;
    private static final int MODEL_X1 = 72;
    private static final int MODEL_X2 = 152;
    private static final int MODEL_Y1 = 16;
    private static final int MODEL_Y2 = 96;
    private static final double DRAG_THRESHOLD = 4.0;
    /** 「删除假人」按钮需要连续点两次，两次间隔超过这个时间就自动撤销 */
    private static final long DELETE_CONFIRM_MS = 5000L;

    private static final String[] SLOT_LABELS = {"头", "胸", "腿", "脚", "主手", "副手"};

    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_SECTION = 0xFFE0E0E0;
    private static final int COLOR_LABEL = 0xFFA0A0A0;
    private static final int COLOR_HINT = 0xFF808080;
    private static final int COLOR_SELECTED = 0xFF7CFC7C;
    private static final int COLOR_ERROR = 0xFFFF6060;
    private static final int SELECTED_TINT = 0xC055FF55;

    private final int entityId;
    private final float initialMaxHealth;
    private final float initialRegen;
    private final float initialRespawnSeconds;

    private int selectedInv = -1;

    private int pressInv = -1;
    private int pressSlot = -1;
    private boolean dragging;
    private double pressX;
    private double pressY;

    private EditBox maxHealthBox;
    private EditBox regenBox;
    private EditBox respawnBox;
    private EditBox skinBox;
    private int titleWidth;
    private String selectedText = "未选中物品";
    private int selectedColor = COLOR_HINT;
    private int selectedWidth;
    private final List<Hint> hints = new ArrayList<>();
    /** 自己持有一份可渲染控件列表：不调用 super.render（那会盖一层原版背景） */
    private final List<Renderable> widgets = new ArrayList<>();
    private List<Component> pendingTooltip;
    private Button deleteButton;
    private Button lockButton;
    private boolean healthLocked;
    private long deleteArmedAt;

    public TargetDummyScreen(int entityId, float maxHealth, float regenPerSecond, int respawnTicks) {
        super(Component.literal("训练假人设置"));
        this.entityId = entityId;
        this.initialMaxHealth = maxHealth;
        this.initialRegen = regenPerSecond;
        this.initialRespawnSeconds = respawnTicks / 20.0f;
    }

    // 面板在屏幕上居中：锚点 = 屏幕中心 - 缩放后面板的一半
    private double anchorX() {
        return (this.width - LW * UI_SCALE) / 2.0;
    }

    private double anchorY() {
        return (this.height - LH * UI_SCALE) / 2.0;
    }

    private double lx(double screenX) {
        return (screenX - this.anchorX()) / UI_SCALE;
    }

    private double ly(double screenY) {
        return (screenY - this.anchorY()) / UI_SCALE;
    }

    // 以下坐标全部是逻辑坐标（相对面板左上角）
    private int gearX(int i) {
        return i < 4 ? 16 : 92 + (i - 4) * 22;
    }

    private int gearY(int i) {
        return i < 4 ? 22 + i * 19 : 100;
    }

    private int invX(int col) {
        return 69 + col * SLOT;
    }

    private int invY(int row) {
        return GRID_Y + row * SLOT;
    }

    private static int invIndex(int row, int col) {
        return (row == 3 ? 0 : 9 + row * 9) + col;
    }

    @Override
    protected void init() {
        // resize 会重新调用 init()，控件列表必须清空，否则会累积重复控件
        this.widgets.clear();
        Font font = Minecraft.getInstance().font;
        this.titleWidth = font.width(Component.literal("训练假人设置"));
        this.refreshSelected();

        this.maxHealthBox = this.addAndTrack(
                new EditBox(font, STATS_X + 44, STATS_Y, 76, 16, Component.literal("血量上限")));
        this.regenBox = this.addAndTrack(
                new EditBox(font, STATS_X + 44, STATS_Y + STATS_STEP, 76, 16, Component.literal("回血速度")));
        this.respawnBox = this.addAndTrack(
                new EditBox(font, STATS_X + 44, STATS_Y + STATS_STEP * 2, 76, 16, Component.literal("复活时间")));

        for (EditBox box : new EditBox[]{this.maxHealthBox, this.regenBox, this.respawnBox}) {
            box.setMaxLength(8);
        }

        this.maxHealthBox.setValue(String.format(Locale.ROOT, "%.1f", this.initialMaxHealth));
        this.regenBox.setValue(String.format(Locale.ROOT, "%.2f", this.initialRegen));
        this.respawnBox.setValue(String.format(Locale.ROOT, "%.1f", this.initialRespawnSeconds));

        TargetDummyEntity dummy = this.findDummy();
        this.healthLocked = dummy != null && dummy.isHealthLocked();
        this.skinBox = this.addAndTrack(
                new EditBox(font, SKIN_BOX_X, SKIN_Y, SKIN_BOX_W, 16, Component.literal("假人皮肤")));
        this.skinBox.setMaxLength(16);
        this.skinBox.setHint(Component.literal("正版玩家名"));
        this.skinBox.setValue(dummy != null ? dummy.getSkinName() : "");
        this.addAndTrack(Button.builder(Component.literal("应用"), button -> this.applySkin())
                .bounds(SKIN_BTN_X, SKIN_Y - 1, SKIN_BTN_W, 18).build());
        this.addAndTrack(Button.builder(Component.literal("药水效果"), button ->
                        Minecraft.getInstance().setScreen(new DummyEffectsScreen(this.entityId)))
                .bounds(EFFECT_BTN_X, SKIN_Y - 1, EFFECT_BTN_W, 18).build());

        this.hints.clear();
        this.hint(STATS_X, STATS_Y, 120, 20, "假人的最大血量，修改后回满", "范围 1 – 1024 ｜ 回车 = 应用");
        this.hint(STATS_X, STATS_Y + STATS_STEP, 120, 20, "脱战 5 秒后开始自动回血", "范围 0 – 1024，0 = 关闭 ｜ 回车 = 应用");
        this.hint(STATS_X, STATS_Y + STATS_STEP * 2, 120, 20, "倒地后多少秒原地满血复活", "范围 1 – 600 ｜ 回车 = 应用");

        int btnW = 36;
        this.addAndTrack(Button.builder(Component.literal("应用"), button -> this.apply())
                .bounds(STATS_X, STATS_BTN_Y, btnW, 18).build());
        this.addAndTrack(Button.builder(Component.literal("关闭"), button -> this.onClose())
                .bounds(STATS_X + btnW + 3, STATS_BTN_Y, btnW, 18).build());
        this.lockButton = this.addAndTrack(Button.builder(this.lockLabel(), button -> this.toggleHealthLock())
                .bounds(STATS_X + (btnW + 3) * 2, STATS_BTN_Y, 48, 18).build());
        this.hint(STATS_X + (btnW + 3) * 2, STATS_BTN_Y, 48, 18, "无限血量：掉血后短暂显示再立刻回满、打不死", "点击立即生效，无需点应用");

        // 删除假人放在面板右下角的空白区，需要点两次确认，避免误触把假人删掉
        this.deleteArmedAt = 0L;
        this.deleteButton = this.addAndTrack(
                Button.builder(Component.literal("删除假人"), button -> this.confirmDelete())
                        .bounds(LW - 92, LH - 30, 76, 18).build());
        // 战斗数字设置：给 /combat 一个不依赖命令的入口（命令偶尔会被别的模组/版本抢掉）
        this.addAndTrack(Button.builder(Component.literal("战斗数字"), button -> {
            CombatUi.requestOpen();
            this.onClose();
        }).bounds(LW - 162, LH - 30, 64, 18).build());
    }

    /** 第一次点只是「上膛」，5 秒内再点一次才真的删除 */
    private void confirmDelete() {
        long now = System.currentTimeMillis();
        if (this.deleteArmedAt == 0L || now - this.deleteArmedAt > DELETE_CONFIRM_MS) {
            this.deleteArmedAt = now;
            this.deleteButton.setMessage(Component.literal("确认删除?").withStyle(ChatFormatting.RED));
            return;
        }
        this.disarmDelete();
        ClientNet.sendRemove(this.entityId);
        Minecraft.getInstance().gui.setOverlayMessage(Component.literal("训练假人已删除，装备已归还"), false);
        this.onClose();
    }

    private void disarmDelete() {
        this.deleteArmedAt = 0L;
        if (this.deleteButton != null) {
            this.deleteButton.setMessage(Component.literal("删除假人"));
        }
    }

    private <T extends net.minecraft.client.gui.components.events.GuiEventListener
            & Renderable & net.minecraft.client.gui.narration.NarratableEntry> T addAndTrack(T widget) {
        this.widgets.add(widget);
        return this.addRenderableWidget(widget);
    }

    @Override
    public void tick() {
        super.tick();
        this.refreshSelected();
        // 「确认删除?」状态超时就撤销，恢复成「删除假人」
        if (this.deleteArmedAt != 0L && System.currentTimeMillis() - this.deleteArmedAt > DELETE_CONFIRM_MS) {
            this.disarmDelete();
        }
        // 服务端只接受 8 格内的操作，走远后面板静默失效，不如直接关掉并提示
        Minecraft mc = Minecraft.getInstance();
        LivingEntity dummy = this.findDummy();
        if (mc.player != null && (dummy == null || mc.player.distanceTo(dummy) > 8.0)) {
            mc.gui.setOverlayMessage(Component.literal("离假人太远，面板已关闭"), false);
            this.onClose();
        }
    }

    private void refreshSelected() {
        Font font = Minecraft.getInstance().font;
        Inventory inventory = this.playerInventory();
        String text = "未选中物品";
        int color = COLOR_HINT;
        if (this.selectedInv >= 0 && inventory != null && this.selectedInv < inventory.getContainerSize()) {
            ItemStack stack = inventory.getItem(this.selectedInv);
            if (!stack.isEmpty()) {
                text = "已选中：" + font.plainSubstrByWidth(stack.getHoverName().getString(), 100);
                color = COLOR_SELECTED;
            } else {
                // 选中的物品被装光后清掉选中，避免再点槽位发送空装备请求
                this.selectedInv = -1;
            }
        }
        this.selectedText = text;
        this.selectedColor = color;
        this.selectedWidth = font.width(text);
    }

    private void hint(int x, int y, int w, int h, String... lines) {
        List<Component> components = new ArrayList<>(lines.length);
        for (int i = 0; i < lines.length; i++) {
            components.add(i == 0
                    ? Component.literal(lines[i])
                    : Component.literal(lines[i]).withStyle(ChatFormatting.GRAY));
        }
        this.hints.add(new Hint(x, y, w, h, components));
    }

    private record Hint(int x, int y, int w, int h, List<Component> lines) {
    }

    private void apply() {
        // 与命令 / 服务端网络层同一套范围：面板输入超范围时直接夹回来，避免显示值与实际生效值不一致
        float maxHealth = NumberInput.clamp(
                NumberInput.parseFloat(this.maxHealthBox.getValue(), this.initialMaxHealth), 1.0f, 1024.0f);
        float regen = NumberInput.clamp(
                NumberInput.parseFloat(this.regenBox.getValue(), this.initialRegen), 0.0f, 1024.0f);
        float respawnSeconds = NumberInput.clamp(
                NumberInput.parseFloat(this.respawnBox.getValue(), this.initialRespawnSeconds), 1.0f, 600.0f);
        ClientNet.sendUpdate(this.entityId, maxHealth, regen, Math.round(respawnSeconds * 20.0f));
        this.onClose();
    }

    /** 无限血量按钮文案：开启时绿色高亮 */
    private Component lockLabel() {
        return this.healthLocked
                ? Component.literal("无限血:开").withStyle(ChatFormatting.GREEN)
                : Component.literal("无限血:关");
    }

    private void toggleHealthLock() {
        this.healthLocked = !this.healthLocked;
        if (this.lockButton != null) {
            this.lockButton.setMessage(this.lockLabel());
        }
        ClientNet.sendHealthLock(this.entityId, this.healthLocked);
    }

    /** 皮肤「应用」：输入框留空表示取消皮肤，提交后不关面板，等皮肤下载完自动刷新模型 */
    private void applySkin() {
        if (this.skinBox == null) {
            return;
        }
        String name = this.skinBox.getValue().trim();
        if (!name.isEmpty() && !SkinNames.isValid(name)) {
            Minecraft.getInstance().gui.setOverlayMessage(
                    Component.literal("不是有效的正版玩家名：" + name).withStyle(ChatFormatting.RED), false);
            return;
        }
        ClientNet.sendSkin(this.entityId, name);
        Minecraft.getInstance().gui.setOverlayMessage(Component.literal(
                name.isEmpty() ? "正在取消假人皮肤" : "正在查询正版玩家 " + name + " ..."), false);
    }

    private static boolean isEnter(int keyCode) {
        return keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (isEnter(keyCode) && this.skinBox != null) {
            if (this.skinBox.isFocused()) {
                this.applySkin();
                return true;
            }
            // 三个数值框也支持回车直接提交，不必再挪鼠标点「应用」
            if (this.maxHealthBox.isFocused() || this.regenBox.isFocused() || this.respawnBox.isFocused()) {
                this.apply();
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void send(int slotIndex, int inventorySlot) {
        ClientNet.sendEquip(this.entityId, slotIndex, inventorySlot);
    }

    // ---------------- 鼠标：屏幕坐标 → 逻辑坐标 ----------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = this.lx(mouseX);
        double my = this.ly(mouseY);
        boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        boolean right = button == InputConstants.MOUSE_BUTTON_RIGHT;
        boolean shift = hasShiftDown();
        int slot = this.gearSlotAt(mx, my);
        int inv = this.invSlotAt(mx, my);

        if (shift && left) {
            if (inv >= 0) {
                this.send(Net.AUTO_SLOT, inv);
                return true;
            }
            if (slot >= 0) {
                this.send(slot, Net.UNEQUIP);
                return true;
            }
        }

        if (right && slot >= 0) {
            this.send(slot, Net.UNEQUIP);
            return true;
        }

        if (left && (inv >= 0 || slot >= 0)) {
            this.pressInv = inv;
            this.pressSlot = slot;
            this.pressX = mx;
            this.pressY = my;
            this.dragging = false;
            return true;
        }

        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double mx = this.lx(mouseX);
        double my = this.ly(mouseY);
        if (this.pressInv >= 0 || this.pressSlot >= 0) {
            if (!this.dragging && Math.abs(mx - this.pressX) + Math.abs(my - this.pressY) > DRAG_THRESHOLD) {
                this.dragging = true;
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double mx = this.lx(mouseX);
        double my = this.ly(mouseY);
        if (this.pressInv < 0 && this.pressSlot < 0) {
            return super.mouseReleased(mx, my, button);
        }
        int slot = this.gearSlotAt(mx, my);
        int inv = this.invSlotAt(mx, my);

        if (this.dragging) {
            if (this.pressInv >= 0) {
                if (slot >= 0) {
                    this.send(slot, this.pressInv);
                }
            } else if (this.pressSlot >= 0 && slot != this.pressSlot) {
                this.send(this.pressSlot, Net.UNEQUIP);
            }
        } else {
            if (this.pressInv >= 0 && this.pressInv == inv) {
                this.selectedInv = this.selectedInv == this.pressInv ? -1 : this.pressInv;
            } else if (this.pressSlot >= 0 && this.pressSlot == slot && this.selectedInv >= 0) {
                this.send(this.pressSlot, this.selectedInv);
            }
        }
        this.clearPress();
        return true;
    }

    private void clearPress() {
        this.pressInv = -1;
        this.pressSlot = -1;
        this.dragging = false;
    }

    private int gearSlotAt(double mx, double my) {
        for (int i = 0; i < TargetDummyEntity.PANEL_SLOTS.length; i++) {
            int x = this.gearX(i);
            int y = this.gearY(i);
            int w = i < 4 ? 44 : SLOT;
            if (mx >= x && mx < x + w && my >= y && my < y + SLOT) {
                return i;
            }
        }
        return -1;
    }

    private int invSlotAt(double mx, double my) {
        double gx = this.invX(0);
        double gy = this.invY(0);
        if (my >= gy && my < gy + 4 * SLOT && mx >= gx && mx < gx + 9 * SLOT) {
            int col = (int) ((mx - gx) / SLOT);
            int row = (int) ((my - gy) / SLOT);
            return invIndex(row, col);
        }
        return -1;
    }

    private TargetDummyEntity findDummy() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return null;
        }
        Entity entity = client.level.getEntity(this.entityId);
        return entity instanceof TargetDummyEntity dummy ? dummy : null;
    }

    private Inventory playerInventory() {
        Minecraft client = Minecraft.getInstance();
        return client.player != null ? client.player.getInventory() : null;
    }

    // ---------------- 渲染 ----------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int lmX = (int) this.lx(mouseX);
        int lmY = (int) this.ly(mouseY);
        this.pendingTooltip = null;

        com.mojang.blaze3d.vertex.PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate((float) this.anchorX(), (float) this.anchorY(), 0.0f);
        pose.scale(UI_SCALE, UI_SCALE, 1.0f);

        Panel.panel(graphics, 0, 0, LW, LH);
        graphics.drawString(font, Component.literal("训练假人设置"), (LW - this.titleWidth) / 2, 6, COLOR_TEXT, false);

        // 模型展示区：深色内嵌底 + 细亮边，参照原版背包的实体展示区
        graphics.fill(MODEL_X1 - 1, MODEL_Y1 - 1, MODEL_X2 + 1, MODEL_Y2 + 1, 0x40FFFFFF);
        graphics.fill(MODEL_X1, MODEL_Y1, MODEL_X2, MODEL_Y2, 0xFF000000);

        this.renderGear(graphics, font, lmX, lmY);
        this.renderInventory(graphics, font, lmX, lmY);

        graphics.drawString(font, Component.literal("数值与状态"), STATS_X, STATS_HEAD_Y, COLOR_SECTION, false);
        graphics.drawString(font, Component.literal("血量上限"), STATS_X, STATS_Y + 4, COLOR_LABEL, false);
        graphics.drawString(font, Component.literal("回血 / 秒"), STATS_X, STATS_Y + STATS_STEP + 4, COLOR_LABEL, false);
        graphics.drawString(font, Component.literal("复活 / 秒"), STATS_X, STATS_Y + STATS_STEP * 2 + 4, COLOR_LABEL, false);
        graphics.drawString(font, Component.literal("拖拽/点选/shift/右键 换装"), 16, 132, COLOR_HINT, false);

        // 分区：数值区、背包区、外观与药水区、底部操作区
        graphics.fill(16, DIVIDER_TOP_Y, LW - 16, DIVIDER_TOP_Y + 1, 0x60000000);
        graphics.fill(16, DIVIDER_SKIN_Y, LW - 16, DIVIDER_SKIN_Y + 1, 0x60000000);
        graphics.fill(16, DIVIDER_BOTTOM_Y, LW - 16, DIVIDER_BOTTOM_Y + 1, 0x60000000);

        // 皮肤设置行：标签 + 输入框 + 应用（输入框和按钮由控件循环渲染，留空应用 = 取消皮肤）
        graphics.drawString(font, Component.literal("外观与药水"), 16, SKIN_HEAD_Y, COLOR_SECTION, false);
        graphics.drawString(font, Component.literal("假人皮肤"), 16, SKIN_Y + 4, COLOR_LABEL, false);

        // 底部空白区：左边提示删除方式，右边是「删除假人」按钮（按钮在下面的控件循环里画）
        graphics.drawString(font, Component.literal("潜行 + 木棍右键 = 删除假人"), 16, LH - 24, COLOR_HINT, false);

        // 数值区悬停说明：逻辑坐标判定命中
        for (Hint hint : this.hints) {
            if (lmX >= hint.x() && lmX < hint.x() + hint.w() && lmY >= hint.y() && lmY < hint.y() + hint.h()) {
                this.pendingTooltip = hint.lines();
                break;
            }
        }

        // 输入框 / 按钮在缩放坐标系里画，跟着面板一起缩小
        for (Renderable widget : this.widgets) {
            widget.render(graphics, lmX, lmY, partialTick);
        }

        if (this.dragging) {
            this.renderDragged(graphics, font, lmX, lmY);
        }

        pose.popPose();

        // 实体预览与 tooltip 用屏幕绝对坐标，画在缩放块之外
        this.renderModel(graphics, mouseX, mouseY);
        if (this.pendingTooltip != null) {
            graphics.renderComponentTooltip(font, this.pendingTooltip, mouseX, mouseY);
        }
    }

    private void renderModel(GuiGraphics graphics, int mouseX, int mouseY) {
        LivingEntity dummy = this.findDummy();
        int x1 = (int) Math.round(this.anchorX() + MODEL_X1 * UI_SCALE);
        int y1 = (int) Math.round(this.anchorY() + MODEL_Y1 * UI_SCALE);
        int x2 = (int) Math.round(this.anchorX() + MODEL_X2 * UI_SCALE);
        int y2 = (int) Math.round(this.anchorY() + MODEL_Y2 * UI_SCALE);
        if (dummy == null) {
            graphics.drawString(Minecraft.getInstance().font, Component.literal("找不到假人"),
                    (x1 + x2) / 2 - 20, (y1 + y2) / 2, COLOR_ERROR, false);
            return;
        }
        int scale = Math.max(1, Math.round(26 * UI_SCALE));
        Panel.entityPreview(graphics, x1, y1, x2, y2, scale, mouseX, mouseY, dummy);
    }

    private void renderGear(GuiGraphics graphics, Font font, int lmX, int lmY) {
        LivingEntity dummy = this.findDummy();

        for (int i = 0; i < TargetDummyEntity.PANEL_SLOTS.length; i++) {
            int x = this.gearX(i);
            int y = this.gearY(i);
            ItemStack stack = dummy != null
                    ? dummy.getItemBySlot(TargetDummyEntity.PANEL_SLOTS[i]) : ItemStack.EMPTY;
            boolean hovered = this.gearSlotAt(lmX, lmY) == i;

            Panel.slot(graphics, x, y, SLOT);
            if (hovered) {
                graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x30FFFFFF);
            }

            if (i < 4) {
                graphics.drawString(font, Component.literal(SLOT_LABELS[i]), x + 22, y + 5, COLOR_LABEL, false);
            } else {
                graphics.drawString(font, Component.literal(SLOT_LABELS[i]), x - 2, y + 20, COLOR_LABEL, false);
            }

            if (!stack.isEmpty()) {
                graphics.renderItem(stack, x + 1, y + 1);
                graphics.renderItemDecorations(font, stack, x + 1, y + 1);
            }

            if (hovered && !this.dragging && this.pendingTooltip == null) {
                this.pendingTooltip = stack.isEmpty()
                        ? List.of(Component.literal(SLOT_LABELS[i] + "：空"))
                        : List.of(stack.getHoverName(),
                        Component.literal(SLOT_LABELS[i] + "（右键 / shift+左键卸下）"));
            }
        }
    }

    private void renderInventory(GuiGraphics graphics, Font font, int lmX, int lmY) {
        // 「背包」左对齐网格左缘，选中状态右对齐网格右缘，同一行两头分开
        graphics.drawString(font, Component.literal("背包"), this.invX(0), INV_LABEL_Y, COLOR_TEXT, false);
        graphics.drawString(font, Component.literal(this.selectedText),
                this.invX(8) + SLOT - this.selectedWidth, INV_LABEL_Y, this.selectedColor, false);

        Inventory inventory = this.playerInventory();
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                int x = this.invX(col);
                int y = this.invY(row);
                int index = invIndex(row, col);
                ItemStack stack = inventory != null && index < inventory.getContainerSize()
                        ? inventory.getItem(index) : ItemStack.EMPTY;
                boolean hovered = lmX >= x && lmX < x + SLOT && lmY >= y && lmY < y + SLOT;

                Panel.slot(graphics, x, y, SLOT);
                if (index == this.selectedInv) {
                    graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, SELECTED_TINT);
                } else if (hovered) {
                    graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x30FFFFFF);
                }

                if (!stack.isEmpty()) {
                    graphics.renderItem(stack, x + 1, y + 1);
                    graphics.renderItemDecorations(font, stack, x + 1, y + 1);
                    if (hovered && !this.dragging && this.pendingTooltip == null) {
                        this.pendingTooltip = List.of(stack.getHoverName());
                    }
                }
            }
        }
    }

    private void renderDragged(GuiGraphics graphics, Font font, int lmX, int lmY) {
        ItemStack stack = this.draggedStack();
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, lmX - 8, lmY - 8);
            graphics.renderItemDecorations(font, stack, lmX - 8, lmY - 8);
        }
    }

    private ItemStack draggedStack() {
        if (this.pressInv >= 0) {
            Inventory inv = this.playerInventory();
            return inv != null && this.pressInv < inv.getContainerSize()
                    ? inv.getItem(this.pressInv) : ItemStack.EMPTY;
        }
        if (this.pressSlot >= 0) {
            LivingEntity dummy = this.findDummy();
            return dummy != null ? dummy.getItemBySlot(TargetDummyEntity.PANEL_SLOTS[this.pressSlot]) : ItemStack.EMPTY;
        }
        return ItemStack.EMPTY;
    }
}
