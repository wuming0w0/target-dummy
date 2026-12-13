package com.targetdummy.client.combat;

import com.targetdummy.client.Panel;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 战斗数字的游戏内配置界面（/combat 打开）。
 * 左列开关，右列数值与颜色，点「完成」保存。开关与颜色即时生效，数值点完成生效。
 * 整个面板按 UI_SCALE 整体缩小：逻辑坐标布局，渲染缩放，鼠标事件逆变换保证命中。
 */
public final class CombatConfigScreen extends Screen {
    private static final float UI_SCALE = 0.75f;
    private static final int LW = 320;
    private static final int LH = 240;

    private static final List<ColorOption> COLORS = List.of(
            new ColorOption("金", 0xFFE3B0),
            new ColorOption("白", 0xFFFFFFFF),
            new ColorOption("红", 0xFFFF5555),
            new ColorOption("橙", 0xFFFF7A2A),
            new ColorOption("绿", 0xFF55FF55),
            new ColorOption("青", 0xFF55FFFF),
            new ColorOption("紫", 0xFFCC88FF));

    private final CombatConfig config;

    private EditBox scaleBox;
    private EditBox lifetimeBox;
    private EditBox dpsResetBox;
    private EditBox rangeBox;
    private int titleWidth;
    private final List<Hint> hints = new ArrayList<>();
    private final List<Renderable> widgets = new ArrayList<>();

    public CombatConfigScreen(CombatConfig config) {
        super(Component.literal("战斗数字设置"));
        this.config = config;
    }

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

    private <T extends net.minecraft.client.gui.components.events.GuiEventListener
            & Renderable & net.minecraft.client.gui.narration.NarratableEntry> T addAndTrack(T widget) {
        this.widgets.add(widget);
        return this.addRenderableWidget(widget);
    }

    @Override
    protected void init() {
        this.widgets.clear();
        this.titleWidth = Minecraft.getInstance().font.width(Component.literal("战斗数字设置  (/combat)"));
        this.hints.clear();
        // 左列：开关（逻辑坐标，两列行距统一 22，行行对齐）
        int x = 16;
        int y = 38;
        this.toggle(x, y, "伤害数字", this.config.showDamage, v -> this.config.showDamage = v,
                "在准心周围弹出你造成的伤害数字");
        this.toggle(x, y + 22, "回血数字", this.config.showHealing, v -> this.config.showHealing = v,
                "生物回血时在其头顶弹出 +数字");
        this.toggle(x, y + 44, "伤害合并", this.config.mergeDamage, v -> this.config.mergeDamage = v,
                "同一目标短时间内的多次伤害累加成一个数字");
        this.toggle(x, y + 66, "回血合并", this.config.mergeHealing, v -> this.config.mergeHealing = v,
                "同一目标短时间内的多次回血累加成一个数字");
        this.toggle(x, y + 88, "仅自己的攻击", this.config.onlyOwnHits, v -> this.config.onlyOwnHits = v,
                "只统计并显示自己打出的伤害");
        this.toggle(x, y + 110, "DPS 统计", this.config.showDps, v -> this.config.showDps = v,
                "准心下方显示实时 DPS 与打桩统计");
        this.toggle(x, y + 132, "假人血条", this.config.showDummyHealth, v -> this.config.showDummyHealth = v,
                "准心指向假人时显示它的血条");

        // 右列：数值（与左列对称：左右边距各 16）
        int rx = 164;
        this.scaleBox = this.numberBox(rx, y, "缩放", String.format(Locale.ROOT, "%.2f", this.config.scale),
                "数字大小倍数", "范围 0.25 – 4");
        this.lifetimeBox = this.numberBox(rx, y + 22, "存活 tick", String.valueOf(this.config.lifetimeTicks),
                "数字停留时长，20 tick = 1 秒", "范围 5 – 200");
        this.dpsResetBox = this.numberBox(rx, y + 44, "DPS 结算", String.valueOf(this.config.dpsResetTicks),
                "停手多少 tick 后结算并清零一轮统计", "范围 1 – 1200，60 = 3 秒");
        this.rangeBox = this.numberBox(rx, y + 66, "追踪范围", String.format(Locale.ROOT, "%.0f", this.config.trackRange),
                "统计多少格内的生物", "范围 4 – 256");

        // 右列：颜色
        int cy = 138;
        this.colorRow(rx, cy, "普通伤害", this.config.colorNormal, v -> this.config.colorNormal = v);
        this.colorRow(rx, cy + 22, "暴击", this.config.colorCrit, v -> this.config.colorCrit = v);
        this.colorRow(rx, cy + 44, "回血", this.config.colorHeal, v -> this.config.colorHeal = v);

        this.addAndTrack(Button.builder(Component.literal("完成"), b -> this.saveAndClose())
                .bounds(LW / 2 - 50, LH - 32, 100, 20).build());
    }

    private void toggle(int x, int y, String label, boolean initial, Consumer<Boolean> setter, String desc) {
        this.addAndTrack(CycleButton.onOffBuilder(initial)
                .create(x, y, 140, 20, Component.literal(label), (button, value) -> setter.accept(value)));
        this.hint(x, y, 140, 20, desc);
    }

    private EditBox numberBox(int x, int y, String label, String value, String desc, String range) {
        Font font = Minecraft.getInstance().font;
        EditBox box = this.addAndTrack(new EditBox(font, x + 80, y, 60, 16, Component.literal(label)));
        box.setMaxLength(8);
        box.setValue(value);
        this.hint(x, y, 140, 20, desc, range);
        return box;
    }

    private void colorRow(int x, int y, String label, int current, Consumer<Integer> setter) {
        ColorOption initial = COLORS.stream().filter(o -> o.rgb() == current).findFirst().orElse(COLORS.get(0));
        this.addAndTrack(CycleButton.<ColorOption>builder(o -> Component.literal(o.name()))
                .withValues(COLORS)
                .withInitialValue(initial)
                .create(x, y, 120, 20, Component.literal(label), (button, option) -> setter.accept(option.rgb())));
        this.hint(x, y, 140, 20, "点击循环切换颜色，右侧色块实时预览");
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

    private void saveAndClose() {
        this.config.scale = parseFloat(this.scaleBox.getValue(), this.config.scale);
        this.config.lifetimeTicks = parseInt(this.lifetimeBox.getValue(), this.config.lifetimeTicks);
        this.config.dpsResetTicks = parseInt(this.dpsResetBox.getValue(), this.config.dpsResetTicks);
        this.config.trackRange = parseFloat(this.rangeBox.getValue(), (float) this.config.trackRange);
        this.config.save();
        this.onClose();
    }

    @Override
    public void onClose() {
        this.config.save();
        super.onClose();
    }

    private static float parseFloat(String text, float fallback) {
        try {
            return Float.parseFloat(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(this.lx(mouseX), this.ly(mouseY), button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(this.lx(mouseX), this.ly(mouseY), button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(this.lx(mouseX), this.ly(mouseY), button, dragX, dragY);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int lmX = (int) this.lx(mouseX);
        int lmY = (int) this.ly(mouseY);

        com.mojang.blaze3d.vertex.PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate((float) this.anchorX(), (float) this.anchorY(), 0.0f);
        pose.scale(UI_SCALE, UI_SCALE, 1.0f);

        Panel.panel(graphics, 0, 0, LW, LH);
        graphics.drawString(font, Component.literal("战斗数字设置  (/combat)"), (LW - this.titleWidth) / 2, 10, 0xFFFFFFFF, false);

        // 分组标题与分隔线
        int rx = 164;
        int y = 38;
        graphics.fill(16, 22, LW - 16, 23, 0x60000000);
        graphics.fill(160, 26, 161, 202, 0x40000000);
        graphics.drawString(font, Component.literal("开关"), 16, 26, 0xFFE0E0E0, false);
        graphics.drawString(font, Component.literal("数值"), rx, 26, 0xFFE0E0E0, false);
        graphics.drawString(font, Component.literal("颜色"), rx, 126, 0xFFE0E0E0, false);

        // 数值框标签（框在右，标签在左，垂直居中）
        graphics.drawString(font, Component.literal("缩放"), rx, y + 4, 0xFFA0A0A0, false);
        graphics.drawString(font, Component.literal("存活 tick"), rx, y + 26, 0xFFA0A0A0, false);
        graphics.drawString(font, Component.literal("DPS 结算"), rx, y + 48, 0xFFA0A0A0, false);
        graphics.drawString(font, Component.literal("追踪范围"), rx, y + 70, 0xFFA0A0A0, false);

        // 颜色按钮右侧的实时色块预览
        this.swatch(graphics, 288, 138, this.config.colorNormal);
        this.swatch(graphics, 288, 160, this.config.colorCrit);
        this.swatch(graphics, 288, 182, this.config.colorHeal);

        // 悬停说明：逻辑坐标判定命中
        List<Component> tooltip = null;
        for (Hint hint : this.hints) {
            if (lmX >= hint.x() && lmX < hint.x() + hint.w() && lmY >= hint.y() && lmY < hint.y() + hint.h()) {
                tooltip = hint.lines();
                break;
            }
        }

        for (Renderable widget : this.widgets) {
            widget.render(graphics, lmX, lmY, partialTick);
        }
        pose.popPose();

        if (tooltip != null) {
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    private void swatch(GuiGraphics graphics, int x, int y, int rgb) {
        graphics.fill(x - 1, y + 1, x + 17, y + 19, 0xFF000000);
        graphics.fill(x, y + 2, x + 16, y + 18, 0xFF000000 | rgb);
    }

    private record ColorOption(String name, int rgb) {
    }

    private record Hint(int x, int y, int w, int h, List<Component> lines) {
    }
}
