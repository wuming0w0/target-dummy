package com.targetdummy.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 无第三方测试框架的纯 Java 自测入口：由 Gradle 任务 :common:selfTest 运行，离线可用。 */
public final class SelfTest {
    private static int passed;
    private static int failed;
    private static String currentSection = "";
    private static final Map<String, int[]> sectionStats = new LinkedHashMap<>();
    private static final List<String> failedNames = new ArrayList<>();

    private SelfTest() {
    }

    public static void main(String[] args) throws IOException {
        testDpsModel();
        testNumFormat();
        testNumberInput();
        testCrosshairModel();
        testCombatSettings();
        testDummyEffectsData();
        testSkinNames();

        System.out.println();
        System.out.println("分组统计：");
        for (Map.Entry<String, int[]> entry : sectionStats.entrySet()) {
            System.out.println("  " + entry.getKey() + "：" + entry.getValue()[0] + " 通过，" + entry.getValue()[1] + " 失败");
        }
        if (!failedNames.isEmpty()) {
            System.out.println("失败项：");
            for (String name : failedNames) {
                System.out.println("  - " + name);
            }
        }
        System.out.println("结果：" + passed + " 项通过，" + failed + " 项失败");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void testDpsModel() {
        section("DpsModel 3 秒滑动窗口");
        DpsModel m = new DpsModel();
        m.recordHit(10.0f);
        DpsModel.Snapshot first = m.sample();
        near("首击除数下限 0.5 秒：10 伤害 = 20 DPS", first.dps(), 20.0f);
        near("首击总伤", first.total(), 10.0f);
        check("首击次数 1", first.hits() == 1);
        near("首击平均", first.average(), 10.0f);

        for (int i = 0; i < 20; i++) {
            m.tick(true, 200);
        }
        DpsModel.Snapshot at1s = m.sample();
        near("1 秒后 10 伤害 = 10 DPS", at1s.dps(), 10.0f);
        near("峰值保留首击的 20", at1s.peak(), 20.0f);
        near("经过 1 秒", at1s.elapsed(), 1.0f);

        // 窗口滑动：t=0 与 t=30 各打 10
        DpsModel roll = new DpsModel();
        roll.recordHit(10.0f);
        for (int i = 0; i < 30; i++) {
            roll.tick(true, 200);
        }
        roll.recordHit(10.0f);
        DpsModel.Snapshot both = roll.sample();
        near("两次命中都还在窗口：20 / 1.5s", both.dps(), 20.0f / 1.5f);
        near("累计总伤 20", both.total(), 20.0f);
        check("累计命中 2 次", both.hits() == 2);

        for (int i = 0; i < 31; i++) {
            roll.tick(true, 200);
        }
        DpsModel.Snapshot slid = roll.sample();
        near("t=61 第一击滑出窗口：10 / 3s", slid.dps(), 10.0f / 3.0f);
        near("滑出窗口不影响累计总伤", slid.total(), 20.0f);
        check("滑出窗口仍保持会话", roll.hasData());
        near("峰值不回退", slid.peak(), 20.0f / 1.5f);

        for (int i = 0; i < 30; i++) {
            roll.tick(true, 200);
        }
        DpsModel.Snapshot empty = roll.sample();
        near("两击都滑出窗口后 DPS 归零", empty.dps(), 0.0f);

        // 停手超时隐藏
        DpsModel idle = new DpsModel();
        idle.recordHit(5.0f);
        for (int i = 0; i < 60; i++) {
            idle.tick(true, 60);
        }
        check("停手 60 tick（刚好等于阈值）仍显示", idle.hasData());
        idle.tick(true, 60);
        check("停手 61 tick 超时后隐藏", !idle.hasData());
        idle.recordHit(7.0f);
        DpsModel.Snapshot restarted = idle.sample();
        check("超时后重新命中开始新会话", restarted.hits() == 1);
        near("新会话总伤重新累计", restarted.total(), 7.0f);
        near("新会话峰值重新计算（7 伤害 / 0.5s）", restarted.peak(), 14.0f);

        // 世界退出清空
        DpsModel gone = new DpsModel();
        gone.recordHit(4.0f);
        gone.tick(false, 200);
        check("世界不存在时清空数据", !gone.hasData());
        for (int i = 0; i < 10; i++) {
            gone.tick(true, 200);
        }
        check("世界恢复后不凭空恢复旧数据", !gone.hasData());
    }

    private static void testNumFormat() {
        section("NumFormat 数字格式化");
        eq("整数不带小数", NumFormat.trim(10.0f), "10");
        eq("0 输出 0", NumFormat.trim(0.0f), "0");
        eq("负数整数", NumFormat.trim(-3.0f), "-3");
        eq("一位小数", NumFormat.trim(12.34f), "12.3");
        eq("四舍五入", NumFormat.trim(1.26f), "1.3");
        eq("血条文本", NumFormat.health(19.5f, 20.0f), "19.5 / 20.0");
        eq("血条整数也保留一位小数", NumFormat.health(20.0f, 20.0f), "20.0 / 20.0");
    }

    private static void testCrosshairModel() {
        section("CrosshairModel 准心数字模型");
        CrosshairModel m = new CrosshairModel();
        m.spawn(7, 10.0f, false, 12.0f, true, 40, true);
        check("首次命中弹出一条", m.entries().size() == 1);
        CrosshairModel.Entry first = m.entries().get(0);
        eq("伤害文本", first.amountText, "10");
        eq("明细文本（原始 12 减免 2）", first.detailText, "原始 12 · 减免 2");
        check("随机偏移在横向范围内", first.offsetX >= -28.0f && first.offsetX <= 28.0f);
        check("随机偏移在纵向范围内", first.offsetY >= -4.0f && first.offsetY <= 12.0f);
        check("新条目需要量宽", first.dirty);

        m.spawn(7, 5.0f, true, 0.0f, true, 40, true);
        check("合并模式同一目标仍是一条", m.entries().size() == 1);
        near("合并后伤害累加", first.amount, 15.0f);
        check("合并后暴击保留", first.crit);
        check("合并后年龄重置", first.age == 0);
        check("缺少原始伤害时明细清空", first.detailText == null);

        m.spawn(8, 7.0f, false, 7.0f, true, 40, true);
        check("不同目标新弹一条", m.entries().size() == 2);
        eq("无减免时只显示原始", m.entries().get(1).detailText, "原始 7");

        CrosshairModel single = new CrosshairModel();
        single.spawn(1, 4.0f, false, 4.0f, false, 40, false);
        single.spawn(1, 6.0f, false, 6.0f, false, 40, false);
        check("关闭合并时同目标各弹一条", single.entries().size() == 2);
        check("关闭明细时不生成明细文本", single.entries().get(0).detailText == null);

        CrosshairModel capped = new CrosshairModel();
        for (int i = 0; i < 5; i++) {
            capped.spawn(i, 1.0f + i, false, 0.0f, false, 3, true);
        }
        check("超过上限时挤掉最旧的", capped.entries().size() == 3 && capped.entries().get(0).entityId == 2);

        CrosshairModel life = new CrosshairModel();
        life.spawn(3, 8.0f, false, 0.0f, false, 40, true);
        for (int i = 0; i < 23; i++) {
            life.tick(24);
        }
        check("寿命未到仍保留", life.entries().size() == 1);
        life.tick(24);
        check("到寿命后移除", life.entries().isEmpty());

        near("进度过半", CrosshairModel.progress(first, 12.0f, 24), 0.5f);
        near("进度封顶 1", CrosshairModel.progress(first, 99.0f, 24), 1.0f);
        near("弹出起点 0.5", CrosshairModel.pop(0.0f), 0.5f);
        near("弹出峰值 1.1", CrosshairModel.pop(0.15f), 1.1f);
        near("过峰值回落 1.0", CrosshairModel.pop(0.3f), 1.0f);
        near("上飘 16", CrosshairModel.rise(1.0f), 16.0f);
        near("前半段不透明", CrosshairModel.alpha(0.5f), 1.0f);
        near("末尾淡出到 0", CrosshairModel.alpha(1.0f), 0.0f);
        near("普通伤害尺寸", CrosshairModel.size(0.5f, false, 1.0f), 1.0f);
        near("暴击 1.5 倍", CrosshairModel.size(0.5f, true, 2.0f), 3.0f);
        near("明细尺寸 0.75 倍", CrosshairModel.detailSize(0.5f, 2.0f), 1.5f);
        near("明细在主数字下方", CrosshairModel.detailY(100.0f, 2.0f), 120.0f);
        near("进度起点 0", CrosshairModel.progress(first, 0.0f, 24), 0.0f);
        near("淡出起点 0.6 仍不透明", CrosshairModel.alpha(0.6f), 1.0f);
        near("上飘起点 0", CrosshairModel.rise(0.0f), 0.0f);

        CrosshairModel rawLess = new CrosshairModel();
        rawLess.spawn(1, 8.0f, false, 5.0f, false, 40, true);
        check("原始伤害小于实际伤害时不生成明细", rawLess.entries().get(0).detailText == null);
        rawLess.spawn(2, 8.0f, false, 0.0f, false, 40, true);
        check("没有原始伤害时不生成明细", rawLess.entries().get(1).detailText == null);

        CrosshairModel shortLife = new CrosshairModel();
        shortLife.spawn(1, 1.0f, false, 0.0f, false, 40, true);
        shortLife.tick(1);
        check("寿命 1 tick 时下一 tick 即移除", shortLife.entries().isEmpty());

        CrosshairModel defaultThreshold = new CrosshairModel();
        defaultThreshold.spawn(1, 10.0f, false, 10.0f, false, 40, true);
        eq("减免不足 0.05 时不写减免", defaultThreshold.entries().get(0).detailText, "原始 10");
    }

    private static void testNumberInput() {
        section("NumberInput 输入解析");
        near("带空格小数", NumberInput.parseFloat(" 12.5 ", -1.0f), 12.5f);
        near("空串回退", NumberInput.parseFloat("", 3.0f), 3.0f);
        near("乱输回退", NumberInput.parseFloat("abc", 3.0f), 3.0f);
        near("null 回退", NumberInput.parseFloat(null, 3.0f), 3.0f);
        near("NaN 回退默认值", NumberInput.parseFloat("NaN", 3.0f), 3.0f);
        near("Infinity 回退默认值", NumberInput.parseFloat("Infinity", 3.0f), 3.0f);
        near("负 Infinity 回退默认值", NumberInput.parseFloat("-Infinity", 3.0f), 3.0f);
        near("科学计数法仍可用", NumberInput.parseFloat("1.5e2", 3.0f), 150.0f);
        near("clamp 普通值不变", NumberInput.clamp(50.0f, 1.0f, 1024.0f), 50.0f);
        near("clamp 低于下限取下限", NumberInput.clamp(-5.0f, 1.0f, 1024.0f), 1.0f);
        near("clamp 高于上限取上限", NumberInput.clamp(9999.0f, 1.0f, 1024.0f), 1024.0f);
        near("clamp NaN 取下限", NumberInput.clamp(Float.NaN, 1.0f, 1024.0f), 1.0f);
        check("整数带空格", NumberInput.parseInt(" 42 ", 0) == 42);
        check("小数按整数解析失败回退", NumberInput.parseInt("3.5", 9) == 9);
        check("null 整数回退", NumberInput.parseInt(null, 9) == 9);
    }

    private static void testCombatSettings() throws IOException {
        section("CombatSettings 配置读写与夹取");
        CombatSettings defaults = new CombatSettings();
        check("默认 lifetimeTicks = 24", defaults.lifetimeTicks == 24);
        check("默认开关全部开启",
                defaults.onlyOwnHits && defaults.showDamage && defaults.showDamageDetail && defaults.mergeDamage
                        && defaults.showDps && defaults.showDummyHealth);
        check("默认 dpsResetTicks = 60", defaults.dpsResetTicks == 60);
        check("默认 maxNumbers = 40", defaults.maxNumbers == 40);
        near("默认 scale = 1.0", defaults.scale, 1.0f);
        near("默认 trackRange = 48", defaults.trackRange, 48.0);
        check("默认普通伤害颜色", defaults.colorNormal == 0xFFE3B0);
        check("默认暴击颜色", defaults.colorCrit == 0xFF7A2A);

        CombatSettings cfg = new CombatSettings();
        cfg.lifetimeTicks = -5;
        cfg.dpsResetTicks = 99999;
        cfg.maxNumbers = 0;
        cfg.scale = 0.05f;
        cfg.trackRange = 1000.0;
        cfg.sanitize();
        check("lifetimeTicks 下限 5", cfg.lifetimeTicks == 5);
        check("dpsResetTicks 上限 1200", cfg.dpsResetTicks == 1200);
        check("maxNumbers 下限 1", cfg.maxNumbers == 1);
        near("scale 下限 0.25", cfg.scale, 0.25f);
        near("trackRange 上限 256", cfg.trackRange, 256.0f);

        CombatSettings nan = new CombatSettings();
        nan.scale = Float.NaN;
        nan.trackRange = Double.NaN;
        nan.sanitize();
        near("scale NaN 收到下界", nan.scale, 0.25f);
        near("trackRange NaN 收到下界", nan.trackRange, 4.0);

        CombatSettings hi = new CombatSettings();
        hi.lifetimeTicks = 999;
        hi.dpsResetTicks = 0;
        hi.maxNumbers = 9999;
        hi.scale = 9.0f;
        hi.trackRange = 0.0;
        hi.sanitize();
        check("lifetimeTicks 上限 200", hi.lifetimeTicks == 200);
        check("dpsResetTicks 下限 1", hi.dpsResetTicks == 1);
        check("maxNumbers 上限 200", hi.maxNumbers == 200);
        near("scale 上限 4.0", hi.scale, 4.0f);
        near("trackRange 下限 4.0", hi.trackRange, 4.0);
        near("Infinity scale 收到上限", clampScale(Float.POSITIVE_INFINITY), 4.0f);

        Path dir = Files.createTempDirectory("targetdummy-selftest");
        try {
            Path file = dir.resolve("damage-numbers.json");
            CombatSettings saved = new CombatSettings();
            saved.lifetimeTicks = 42;
            saved.onlyOwnHits = false;
            saved.scale = 1.5f;
            saved.colorCrit = 0xFF112233;
            saved.save(file);
            check("原子保存不残留临时文件", !Files.exists(dir.resolve("damage-numbers.json.tmp")));
            CombatSettings loaded = CombatSettings.load(file);
            check("读写往返 lifetimeTicks", loaded.lifetimeTicks == 42);
            check("读写往返 onlyOwnHits", !loaded.onlyOwnHits);
            near("读写往返 scale", loaded.scale, 1.5f);
            check("读写往返颜色", loaded.colorCrit == 0xFF112233);

            Path nested = dir.resolve("a").resolve("b").resolve("nested.json");
            saved.save(nested);
            check("保存时自动创建上级目录", Files.exists(nested));
            CombatSettings nestedLoaded = CombatSettings.load(nested);
            check("嵌套路径读写往返", nestedLoaded.lifetimeTicks == 42 && nestedLoaded.maxNumbers == 40);

            Path clampFile = dir.resolve("clamp.json");
            CombatSettings dirty = new CombatSettings();
            dirty.maxNumbers = 0;
            dirty.scale = 99.0f;
            dirty.save(clampFile);
            CombatSettings clampedBack = CombatSettings.load(clampFile);
            check("保存前先夹取再落盘（maxNumbers=1）", clampedBack.maxNumbers == 1);
            near("保存前先夹取再落盘（scale=4.0）", clampedBack.scale, 4.0f);

            Path broken = dir.resolve("broken.json");
            Files.writeString(broken, "{ not valid json");
            CombatSettings fallback = CombatSettings.load(broken);
            check("坏配置回落默认值", fallback.lifetimeTicks == 24);
            check("坏配置备份为 .broken", Files.exists(dir.resolve("broken.json.broken")));
            check("坏配置被默认配置覆盖保存", Files.exists(broken) && Files.size(broken) > 0);

            // 旧版本配置文件里已删除的回血字段应被忽略，其余字段照常读取
            Path legacy = dir.resolve("legacy.json");
            Files.writeString(legacy,
                    "{\"lifetimeTicks\":30,\"showHealing\":false,\"mergeHealing\":false,"
                            + "\"colorHeal\":5635925,\"showDps\":false}");
            CombatSettings old = CombatSettings.load(legacy);
            check("旧配置忽略已删除字段并保留其他值", old.lifetimeTicks == 30 && !old.showDps);
            check("旧配置缺省字段落默认值", old.showDamage && old.maxNumbers == 40);

            Path empty = dir.resolve("empty.json");
            Files.writeString(empty, "");
            CombatSettings blank = CombatSettings.load(empty);
            check("空配置文件回落默认值", blank.lifetimeTicks == 24 && blank.trackRange == 48.0);

            // 覆盖已有配置后不留 .tmp，内容完整可再次解析
            saved.lifetimeTicks = 77;
            saved.save(file);
            check("二次保存无 .tmp 残留", !Files.exists(dir.resolve("damage-numbers.json.tmp")));
            check("二次保存内容为最新值", CombatSettings.load(file).lifetimeTicks == 77);

            // Path 没有父目录（裸文件名）时也不应抛异常
            CombatSettings bare = new CombatSettings();
            boolean bareSaved = true;
            try {
                bare.save(Path.of("targetdummy-selftest-bare.json"));
            } catch (RuntimeException e) {
                bareSaved = false;
            } finally {
                Files.deleteIfExists(Path.of("targetdummy-selftest-bare.json"));
                Files.deleteIfExists(Path.of("targetdummy-selftest-bare.json.tmp"));
            }
            check("无父目录路径保存不抛异常", bareSaved);
        } finally {
            try (var stream = Files.walk(dir)) {
                stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                });
            }
        }
    }

    private static void testDummyEffectsData() {
        section("DummyEffectsData 同步串");
        eq("补 minecraft: 前缀", DummyEffectsData.normalizeId("resistance"), "minecraft:resistance");
        eq("已有命名空间不变", DummyEffectsData.normalizeId("mymod:blessing"), "mymod:blessing");
        eq("null 归一化为空串", DummyEffectsData.normalizeId(null), "");
        check("等级下限 0", DummyEffectsData.clampLevel(-2) == 0);
        check("等级上限 4", DummyEffectsData.clampLevel(99) == 4);
        check("等级中间值不变", DummyEffectsData.clampLevel(3) == 3);

        Map<String, Integer> levels = new LinkedHashMap<>();
        levels.put("mymod:blessing", 1);
        levels.put("minecraft:resistance", 2);
        levels.put("minecraft:fire_resistance", 1);
        String data = DummyEffectsData.format(levels);
        eq("按 id 字典序格式化", data,
                "minecraft:fire_resistance=1,minecraft:resistance=2,mymod:blessing=1");
        check("读已有效果等级（完整 id）", DummyEffectsData.parseLevel(data, "minecraft:resistance") == 2);
        check("读已有效果等级（省略命名空间）", DummyEffectsData.parseLevel(data, "resistance") == 2);
        check("读模组效果等级", DummyEffectsData.parseLevel(data, "mymod:blessing") == 1);
        check("未生效效果返回 0", DummyEffectsData.parseLevel(data, "minecraft:poison") == 0);
        check("空串返回 0", DummyEffectsData.parseLevel("", "resistance") == 0);
        check("null 数据返回 0", DummyEffectsData.parseLevel(null, "resistance") == 0);
        check("坏等级数字返回 0", DummyEffectsData.parseLevel("minecraft:resistance=x", "resistance") == 0);
        eq("空表格式化空串", DummyEffectsData.format(Map.of()), "");
        eq("null 表格式化空串", DummyEffectsData.format(null), "");
        check("清空标记不会读到同步串里的效果", DummyEffectsData.parseLevel(data, DummyEffectsData.CLEAR_ALL) == 0);
    }

    private static void testSkinNames() {
        section("SkinNames 皮肤名校验");
        check("普通名字合法", SkinNames.isValid("Steve"));
        check("单字符合法", SkinNames.isValid("a"));
        check("下划线与数字合法", SkinNames.isValid("Player_123456789"));
        check("16 字符上限合法", SkinNames.isValid("Player_1234567890".substring(0, 16)));
        check("空串非法", !SkinNames.isValid(""));
        check("17 字符非法", !SkinNames.isValid("12345678901234567"));
        check("空格非法", !SkinNames.isValid("a b"));
        check("中文非法", !SkinNames.isValid("玩家"));
        check("连字符非法", !SkinNames.isValid("a-b"));
        check("null 非法", !SkinNames.isValid(null));
    }

    private static float clampScale(float value) {
        CombatSettings c = new CombatSettings();
        c.scale = value;
        c.sanitize();
        return c.scale;
    }

    private static void section(String name) {
        System.out.println("-- " + name);
        currentSection = name;
        sectionStats.computeIfAbsent(name, key -> new int[2]);
    }

    private static void check(String name, boolean condition) {
        int[] stats = sectionStats.computeIfAbsent(currentSection, key -> new int[2]);
        if (condition) {
            passed++;
            stats[0]++;
            System.out.println("  [ OK ] " + name);
        } else {
            failed++;
            stats[1]++;
            failedNames.add(currentSection + " / " + name);
            System.out.println("  [FAIL] " + name);
        }
    }

    private static void near(String name, float actual, float expected) {
        check(name + "（实际 " + actual + "，期望 " + expected + "）", Math.abs(actual - expected) < 1.0e-3f);
    }

    private static void near(String name, double actual, double expected) {
        check(name + "（实际 " + actual + "，期望 " + expected + "）", Math.abs(actual - expected) < 1.0e-6);
    }

    private static void eq(String name, String actual, String expected) {
        check(name + (actual.equals(expected) ? "" : "（实际 " + actual + "，期望 " + expected + "）"),
                actual.equals(expected));
    }
}
