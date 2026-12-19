package com.targetdummy.client;

import com.targetdummy.TargetDummyEntity;
import com.targetdummy.common.DummyEffectsData;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 假人药水效果设置界面（1.20.1 / 1.21.1 共用）：从木棍面板的「药水效果」按钮进入。
 * 「常用」页是 5 个快捷效果；「全部效果」页动态列出所有已注册的效果（含模组），
 * 每行一个永久效果，下拉切换后立即发包生效（不需要点保存）。
 */
public final class DummyEffectsScreen extends Screen {
    private static final float UI_SCALE = 0.75f;
    private static final int LW = 260;
    private static final int LH = 232;

    private static final int LABEL_X = 24;
    private static final int BUTTON_X = 140;
    private static final int BUTTON_W = 90;
    private static final int TAB_Y = 27;
    private static final int TAB_H = 16;
    private static final int ROW_Y = 47;
    private static final int ROW_STEP = 26;
    private static final int CLEAR_Y = 181;
    private static final int BOTTOM_Y = 205;
    private static final int BOTTOM_H = 18;
    private static final int PAGE_SIZE = 5;

    private static final List<String> OFF_ON = List.of("关", "开");
    private static final List<String> LEVELS = List.of("关", "I", "II", "III", "IV");
    private static final List<String> RESISTANCE_LEVELS = LEVELS;

    private static final EffectRow[] ROWS = {
            new EffectRow("minecraft:resistance", "抗性提升", RESISTANCE_LEVELS,
                    new String[]{"减少假人受到的所有伤害", "每级 -20%，IV 级 -80%"}),
            new EffectRow("minecraft:fire_resistance", "防火", OFF_ON,
                    new String[]{"免疫火焰与岩浆伤害"}),
            new EffectRow("minecraft:regeneration", "生命恢复", OFF_ON,
                    new String[]{"持续恢复生命值"}),
            new EffectRow("minecraft:poison", "中毒", OFF_ON,
                    new String[]{"持续受到伤害，但不会致死"}),
            new EffectRow("minecraft:wither", "凋零", OFF_ON,
                    new String[]{"持续受到伤害，可以把假人打死"})
    };

    private final int entityId;
    private boolean showAll;
    private int page;
    private int clearingTicks;
    private List<EffectEntry> allEntries;
    private int titleWidth;
    private final List<Hint> hints = new ArrayList<>();
    private final List<RowLabel> rowLabels = new ArrayList<>();
    private final List<Renderable> widgets = new ArrayList<>();
    private List<Component> pendingTooltip;

    public DummyEffectsScreen(int entityId) {
        super(Component.literal("假人药水效果"));
        this.entityId = entityId;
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
        Font font = Minecraft.getInstance().font;
        this.titleWidth = font.width(Component.literal("假人药水效果"));
        this.buildWidgets();
    }

    private void buildWidgets() {
        Font font = Minecraft.getInstance().font;
        this.widgets.clear();
        this.clearWidgets();
        this.hints.clear();
        this.rowLabels.clear();
        TargetDummyEntity dummy = this.findDummy();

        this.addAndTrack(Button.builder(this.tabLabel("常用", !this.showAll), button -> this.switchTab(false))
                .bounds(24, TAB_Y, 104, TAB_H).build());
        this.hint(24, TAB_Y, 104, TAB_H, "常用效果：抗性提升、防火、生命恢复、中毒、凋零");
        this.addAndTrack(Button.builder(this.tabLabel("全部效果（含模组）", this.showAll), button -> this.switchTab(true))
                .bounds(132, TAB_Y, 104, TAB_H).build());
        this.hint(132, TAB_Y, 104, TAB_H, "列出游戏里注册的全部状态效果", "包含原版与已装模组，分页显示");

        this.addAndTrack(Button.builder(Component.literal("清除全部效果"), button -> this.clearAllEffects())
                .bounds(LW / 2 - 56, CLEAR_Y, 112, BOTTOM_H).build());
        this.hint(LW / 2 - 56, CLEAR_Y, 112, BOTTOM_H,
                "一键清除假人身上所有状态效果", "包含原版、模组与外部挂上的效果");

        if (!this.showAll) {
            for (int i = 0; i < ROWS.length; i++) {
                EffectRow row = ROWS[i];
                int y = ROW_Y + i * ROW_STEP;
                int level = this.effectLevel(dummy, row.id());
                int initial = Math.max(0, Math.min(level, row.options().size() - 1));
                String id = row.id();
                this.addAndTrack(CycleButton.<String>builder(text -> Component.literal(text))
                        .withValues(row.options())
                        .withInitialValue(row.options().get(initial))
                        .create(BUTTON_X, y, BUTTON_W, 20, Component.literal(row.label()),
                                (button, value) -> this.onEffectChanged(id, row.options().indexOf(value))));
                this.hint(LABEL_X, y, BUTTON_X + BUTTON_W - LABEL_X, 20, row.tooltip());
                this.rowLabels.add(new RowLabel(row.label(), y + 6));
            }
            this.addAndTrack(Button.builder(Component.literal("完成"), button -> this.onClose())
                    .bounds(LW / 2 - 40, BOTTOM_Y, 80, BOTTOM_H).build());
            return;
        }

        List<EffectEntry> entries = this.entries();
        int totalPages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        this.page = Math.max(0, Math.min(this.page, totalPages - 1));
        int start = this.page * PAGE_SIZE;
        for (int i = 0; i < PAGE_SIZE && start + i < entries.size(); i++) {
            EffectEntry entry = entries.get(start + i);
            int y = ROW_Y + i * ROW_STEP;
            int level = this.effectLevel(dummy, entry.id());
            int initial = Math.max(0, Math.min(level, LEVELS.size() - 1));
            String id = entry.id();
            this.addAndTrack(CycleButton.<String>builder(text -> Component.literal(text))
                    .withValues(LEVELS)
                    .withInitialValue(LEVELS.get(initial))
                    .create(BUTTON_X, y, BUTTON_W, 20, Component.literal(""),
                            (button, value) -> this.onEffectChanged(id, LEVELS.indexOf(value))));
            this.hint(LABEL_X, y, BUTTON_X + BUTTON_W - LABEL_X, 20,
                    entry.label(), entry.id() + (entry.id().startsWith("minecraft:") ? "（原版效果）" : "（模组效果）"));
            this.rowLabels.add(new RowLabel(this.trim(font, entry.label(), 112), y + 6));
        }
        this.addAndTrack(Button.builder(Component.literal("上一页"), button -> this.turnPage(-1))
                .bounds(24, BOTTOM_Y, 54, BOTTOM_H).build());
        this.addAndTrack(Button.builder(Component.literal("下一页"), button -> this.turnPage(1))
                .bounds(182, BOTTOM_Y, 54, BOTTOM_H).build());
        this.addAndTrack(Button.builder(Component.literal("完成"), button -> this.onClose())
                .bounds(100, BOTTOM_Y, 60, BOTTOM_H).build());
    }

    private Component tabLabel(String text, boolean active) {
        return active ? Component.literal(text).withStyle(ChatFormatting.GREEN) : Component.literal(text);
    }

    private void switchTab(boolean all) {
        if (this.showAll == all) {
            return;
        }
        this.showAll = all;
        this.page = 0;
        this.buildWidgets();
    }

    private void turnPage(int delta) {
        List<EffectEntry> entries = this.entries();
        int totalPages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        this.page = (this.page + delta + totalPages) % totalPages;
        this.buildWidgets();
    }

    private List<EffectEntry> entries() {
        if (this.allEntries == null) {
            List<EffectEntry> list = new ArrayList<>();
            for (Map.Entry<ResourceKey<MobEffect>, MobEffect> entry : BuiltInRegistries.MOB_EFFECT.entrySet()) {
                String id = entry.getKey().location().toString();
                list.add(new EffectEntry(id, entry.getValue().getDisplayName().getString()));
            }
            list.sort(Comparator.comparing(EffectEntry::label, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(EffectEntry::id));
            this.allEntries = list;
        }
        return this.allEntries;
    }

    private String trim(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String cut = text;
        while (cut.length() > 1 && font.width(cut + "…") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "…";
    }

    private void onEffectChanged(String effectId, int level) {
        ClientNet.sendEffect(this.entityId, effectId, Math.max(0, level));
    }

    private void clearAllEffects() {
        this.clearingTicks = 10;
        ClientNet.sendEffect(this.entityId, DummyEffectsData.CLEAR_ALL, 0);
        this.buildWidgets();
    }

    private int effectLevel(TargetDummyEntity dummy, String id) {
        return this.clearingTicks > 0 || dummy == null ? 0 : dummy.getDummyEffectLevel(id);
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

    private TargetDummyEntity findDummy() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return null;
        }
        Entity entity = client.level.getEntity(this.entityId);
        return entity instanceof TargetDummyEntity dummy ? dummy : null;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.clearingTicks > 0) {
            this.clearingTicks--;
        }
        Minecraft mc = Minecraft.getInstance();
        LivingEntity dummy = this.findDummy();
        if (mc.player != null && (dummy == null || mc.player.distanceTo(dummy) > 8.0)) {
            mc.gui.setOverlayMessage(Component.literal("离假人太远，面板已关闭"), false);
            this.onClose();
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
        this.pendingTooltip = null;

        com.mojang.blaze3d.vertex.PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate((float) this.anchorX(), (float) this.anchorY(), 0.0f);
        pose.scale(UI_SCALE, UI_SCALE, 1.0f);

        Panel.panel(graphics, 0, 0, LW, LH);
        graphics.drawString(font, Component.literal("假人药水效果"), (LW - this.titleWidth) / 2, 10, 0xFFFFFFFF, false);
        if (this.showAll) {
            List<EffectEntry> entries = this.entries();
            int totalPages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            Component pageText = Component.literal((this.page + 1) + "/" + totalPages);
            graphics.drawString(font, pageText, LW - 24 - font.width(pageText), 10, 0xFFB0B0B0, false);
        }
        graphics.fill(LABEL_X, 24, LW - LABEL_X, 25, 0x60000000);

        for (RowLabel label : this.rowLabels) {
            graphics.drawString(font, Component.literal(label.text()), LABEL_X, label.y(), 0xFFE0E0E0, false);
        }

        for (Hint hint : this.hints) {
            if (lmX >= hint.x() && lmX < hint.x() + hint.w() && lmY >= hint.y() && lmY < hint.y() + hint.h()) {
                this.pendingTooltip = hint.lines();
                break;
            }
        }

        for (Renderable widget : this.widgets) {
            widget.render(graphics, lmX, lmY, partialTick);
        }
        pose.popPose();

        if (this.pendingTooltip != null) {
            graphics.renderComponentTooltip(font, this.pendingTooltip, mouseX, mouseY);
        }
    }

    private record EffectRow(String id, String label, List<String> options, String[] tooltip) {
    }

    private record EffectEntry(String id, String label) {
    }

    private record RowLabel(String text, int y) {
    }

    private record Hint(int x, int y, int w, int h, List<Component> lines) {
    }
}
