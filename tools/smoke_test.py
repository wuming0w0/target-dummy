#!/usr/bin/env python3
"""target-dummy 冒烟测试（不需要启动游戏）。

校验每个版本的 jar：
  1. 产物存在、文件名与 gradle.properties 的版本对得上
  2. fabric.mod.json 合法，id / 版本 / 入口类 / 图标 / 依赖（含版本范围）齐备
  3. 关键类都在 jar 里（实体、命令、面板、网络层、战斗数字、皮肤/药水、共用核心）
  4. 不属于该版本的类没有混进来（26.3 与 legacy 的版本专属类互不串门）
  5. 已移除功能（回血数字）的类、字符串与配置字段不再出现在 jar 里
  6. 类文件字节码版本与该版本要求的 Java 一致
  7. 功能字符串与网络通道名确实被编进常量池
  8. 语言文件合法，zh_cn 与 en_us 键集合一致；图标是合法 PNG
  9. 没有重复 entry、没有备份文件/系统垃圾混进 jar
另外校验：
  - CHANGELOG 顶部版本号与 gradle.properties 一致
  - README 不再提到已移除的回血数字功能

用法： python tools/smoke_test.py
退出码 0 = 全部通过；1 = 有失败项。
"""

from __future__ import annotations

import json
import re
import struct
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# 每个版本模块的期望值
EXPECTED = {
    "v1_20_1": {"mc": "1.20.1", "java": 17, "major": 61, "loader": ">=0.15.11", "api": "0.92.x"},
    "v1_21_1": {"mc": "1.21.1", "java": 21, "major": 65, "loader": ">=0.15.11", "api": "0.116.x"},
    "v26_3": {"mc": "26.3", "java": 25, "major": 69, "loader": ">=0.20.1", "api": "0.169.x"},
}

# 三版本都必须带的类：本体 / 面板 / 战斗数字 / 共用纯逻辑
REQUIRED_CLASSES = [
    "com/targetdummy/TargetDummyEntity.class",
    "com/targetdummy/TargetDummyMod.class",
    "com/targetdummy/TargetDummyCommands.class",
    "com/targetdummy/client/TargetDummyClient.class",
    "com/targetdummy/client/TargetDummyScreen.class",
    "com/targetdummy/client/TargetDummyRenderer.class",
    "com/targetdummy/client/DummyEffectsScreen.class",
    "com/targetdummy/client/DummySkins.class",
    "com/targetdummy/client/combat/CombatConfig.class",
    "com/targetdummy/client/combat/CombatConfigScreen.class",
    "com/targetdummy/client/combat/CrosshairNumbers.class",
    "com/targetdummy/client/combat/DpsTracker.class",
    "com/targetdummy/client/combat/DummyHealthHud.class",
    "com/targetdummy/client/combat/CombatTracker.class",
    "com/targetdummy/common/CombatSettings.class",
    "com/targetdummy/common/CrosshairModel.class",
    "com/targetdummy/common/DpsModel.class",
    "com/targetdummy/common/NumFormat.class",
    "com/targetdummy/common/DummyEffectsData.class",
    "com/targetdummy/common/SkinNames.class",
    "com/targetdummy/common/NumberInput.class",
]

# 只在 1.20.1 / 1.21.1（共享 legacy 源码）里出现的类
LEGACY_ONLY_CLASSES = [
    "com/targetdummy/CombatEvents.class",
    "com/targetdummy/DummyBase.class",
    "com/targetdummy/DummyNet.class",
    "com/targetdummy/client/ClientNet.class",
    "com/targetdummy/client/Panel.class",
    "com/targetdummy/client/SkinLookup.class",
    "com/targetdummy/client/Colors.class",
    "com/targetdummy/client/combat/CombatHud.class",
    "com/targetdummy/client/combat/CombatUi.class",
    "com/targetdummy/Net.class",
]

# 每个版本自己的网络层 / 版本胶水类
MODULE_CLASSES = {
    "v1_20_1": [
        "com/targetdummy/CombatEventsCompat.class",
        "com/targetdummy/Compat.class",
        "com/targetdummy/EquipDummyPacket.class",
        "com/targetdummy/HitNotifyPacket.class",
        "com/targetdummy/OpenCombatPacket.class",
        "com/targetdummy/RemoveDummyPacket.class",
        "com/targetdummy/SetDummyEffectPacket.class",
        "com/targetdummy/SetHealthLockPacket.class",
        "com/targetdummy/SetSkinPacket.class",
        "com/targetdummy/UpdateDummyPacket.class",
    ],
    "v1_21_1": [
        "com/targetdummy/CombatEventsCompat.class",
        "com/targetdummy/Compat.class",
        "com/targetdummy/EquipDummyPayload.class",
        "com/targetdummy/HitNotifyPayload.class",
        "com/targetdummy/OpenCombatPayload.class",
        "com/targetdummy/RemoveDummyPayload.class",
        "com/targetdummy/SetDummyEffectPayload.class",
        "com/targetdummy/SetHealthLockPayload.class",
        "com/targetdummy/SetSkinPayload.class",
        "com/targetdummy/UpdateDummyPayload.class",
    ],
    "v26_3": [
        "com/targetdummy/DummyCombatEvents.class",
        "com/targetdummy/TargetDummyNetworking.class",
        "com/targetdummy/EquipDummyPayload.class",
        "com/targetdummy/HitNotifyPayload.class",
        "com/targetdummy/RemoveDummyPayload.class",
        "com/targetdummy/SetDummyEffectPayload.class",
        "com/targetdummy/SetHealthLockPayload.class",
        "com/targetdummy/SetSkinPayload.class",
        "com/targetdummy/UpdateDummyPayload.class",
        "com/targetdummy/client/DummyPlayerModel.class",
        "com/targetdummy/client/DummyState.class",
    ],
}

# 不允许出现在该版本 jar 里的类（防止整理工程时把别的版本源码串进来）
MODULE_FORBIDDEN = {
    "v1_20_1": ["com/targetdummy/DummyCombatEvents.class", "com/targetdummy/TargetDummyNetworking.class",
                "com/targetdummy/client/DummyPlayerModel.class", "com/targetdummy/client/DummyState.class",
                "com/targetdummy/SetSkinPayload.class", "com/targetdummy/OpenCombatPayload.class"],
    "v1_21_1": ["com/targetdummy/DummyCombatEvents.class", "com/targetdummy/TargetDummyNetworking.class",
                "com/targetdummy/client/DummyPlayerModel.class", "com/targetdummy/client/DummyState.class",
                "com/targetdummy/SetSkinPacket.class", "com/targetdummy/OpenCombatPacket.class"],
    "v26_3": LEGACY_ONLY_CLASSES + ["com/targetdummy/OpenCombatPayload.class",
                                     "com/targetdummy/SetDummyEffectPacket.class"],
}

# 已移除功能（回血数字）：不该再出现在任何版本 jar 里
REMOVED_CLASSES = [
    "com/targetdummy/client/combat/HealNumbers.class",
]
REMOVED_STRINGS = [
    "HealNumbers", "showHealing", "mergeHealing", "colorHeal", "回血数字", "回血合并",
]

# 战斗数字配置应保留的字段（CombatSettings.class 的字段表）
EXPECTED_SETTINGS_FIELDS = {
    "lifetimeTicks", "onlyOwnHits", "showDamage", "showDamageDetail", "mergeDamage",
    "showDps", "showDummyHealth", "dpsResetTicks", "scale", "maxNumbers",
    "trackRange", "colorNormal", "colorCrit",
}
REMOVED_SETTINGS_FIELDS = {"showHealing", "mergeHealing", "colorHeal"}

# 必须能被编进 jar 的功能字符串与网络通道名（出现在任意 class 的常量池里即可）
REQUIRED_STRINGS = [
    "targetdummy", "combat", "删除假人", "战斗数字", "伤害明细",
    "无限血", "假人皮肤", "药水效果", "全部效果", "清除全部效果", "外观与药水", "数值与状态",
    "minecraft:resistance", "set_effect", "set_health_lock", "set_skin",
    "hit_notify", "equip_dummy", "remove_dummy", "update_dummy",
]

# 仅某个版本必需额外出现的字符串
MODULE_STRINGS = {
    "v1_20_1": ["open_combat", "不是有效的正版玩家名"],
    "v1_21_1": ["open_combat", "不是有效的正版玩家名"],
    "v26_3": ["不是有效的正版玩家名"],
}

failures: list[str] = []
failed_by_module: dict[str, list[str]] = {}
passes = 0
passed_by_module: dict[str, int] = {}
current_module = ""


def ok(msg: str) -> None:
    global passes
    passes += 1
    passed_by_module[current_module] = passed_by_module.get(current_module, 0) + 1
    print(f"  [ OK ] {msg}")


def bad(msg: str) -> None:
    failures.append(msg)
    failed_by_module.setdefault(current_module, []).append(msg)
    print(f"  [FAIL] {msg}")


def check(condition: bool, msg: str) -> bool:
    ok(msg) if condition else bad(msg)
    return condition


def read_version() -> str:
    text = (ROOT / "gradle.properties").read_text(encoding="utf-8")
    match = re.search(r"^version\s*=\s*(.+)$", text, flags=re.M)
    return match.group(1).strip() if match else "?"


def class_major(data: bytes) -> int:
    return struct.unpack(">H", data[6:8])[0]


def class_fields(data: bytes) -> set[str]:
    """Minimal Java class-file parser: return declared field names."""
    pos = 8
    cp_count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    utf8: dict[int, str] = {}
    i = 1
    while i < cp_count:
        tag = data[pos]
        pos += 1
        if tag == 1:
            length = struct.unpack_from(">H", data, pos)[0]
            pos += 2
            utf8[i] = data[pos:pos + length].decode("utf-8", errors="replace")
            pos += length
        elif tag in (3, 4):
            pos += 4
        elif tag in (5, 6):
            pos += 8
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            pos += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            pos += 4
        elif tag == 15:
            pos += 3
        else:
            raise ValueError(f"unknown constant pool tag {tag}")
        i += 1
    pos += 6  # access_flags, this_class, super_class
    interfaces = struct.unpack_from(">H", data, pos)[0]
    pos += 2 + interfaces * 2
    fields = set()
    count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    for _ in range(count):
        _access, name_idx, _desc_idx, attr_count = struct.unpack_from(">HHHH", data, pos)
        fields.add(utf8.get(name_idx, ""))
        pos += 8
        for _ in range(attr_count):
            _attr_name, attr_len = struct.unpack_from(">HI", data, pos)
            pos += 6 + attr_len
    return fields


def test_docs(mod_version: str) -> None:
    global current_module
    current_module = "文档"
    print("\n--- 文档一致性")
    changelog = ROOT / "CHANGELOG.md"
    if check(changelog.exists(), "CHANGELOG.md 存在"):
        text = changelog.read_text(encoding="utf-8")
        match = re.search(r"^##\s+([0-9][^\s]*)", text, flags=re.M)
        found = match.group(1) if match else "?"
        check(found == mod_version, f"CHANGELOG 顶部版本 {found} 与 gradle.properties 一致（{mod_version}）")
    readme = ROOT / "README.md"
    if check(readme.exists(), "README.md 存在"):
        text = readme.read_text(encoding="utf-8")
        stale = [word for word in ("回血数字", "回血飘字", "回血合并") if word in text]
        check(not stale, f"README 不含已移除功能的描述{'' if not stale else '：' + str(stale)}")


def test_module(module: str, expected: dict, mod_version: str) -> None:
    global current_module
    current_module = module
    libs = sorted((ROOT / module / "build" / "libs").glob("target-dummy-*.jar"))
    libs = [j for j in libs if "sources" not in j.name]
    current = [j for j in libs if f"-{mod_version}+" in j.name]
    stale = [j.name for j in libs if j not in current]
    print(f"\n--- {module}（目标 Minecraft {expected['mc']}，Java {expected['java']}）")
    if stale:
        print(f"  [INFO] build/libs 下有旧版本产物（不影响判定）：{stale}")

    if not check(len(current) == 1, f"当前版本产物唯一：{[j.name for j in current]}"):
        return
    jar_path = current[0]
    wanted = f"target-dummy-{mod_version}+{expected['mc']}.jar"
    check(jar_path.name == wanted, f"文件名 {jar_path.name}（期望 {wanted}）")

    with zipfile.ZipFile(jar_path) as jar:
        names = jar.namelist()
        dupes = {n for n in names if names.count(n) > 1}
        check(not dupes, f"无重复 entry（{len(names)} 个文件）")
        junk = [n for n in names if n.endswith((".old", ".bak", ".DS_Store", ".iml")) or "build/" in n]
        check(not junk, f"无备份/垃圾文件混入{'' if not junk else '：' + str(junk[:5])}")

        # 1) fabric.mod.json
        if not check("fabric.mod.json" in names, "含 fabric.mod.json"):
            return
        try:
            meta = json.loads(jar.read("fabric.mod.json"))
            ok("fabric.mod.json 是合法 JSON")
        except Exception as exc:  # noqa: BLE001
            bad(f"fabric.mod.json 解析失败：{exc}")
            return

        check(meta.get("id") == "targetdummy", f"modid = {meta.get('id')}")
        want_meta_version = f"{mod_version}+{expected['mc']}"
        check(meta.get("version") == want_meta_version,
              f"mod 版本 {meta.get('version')}（期望 {want_meta_version}）")
        check(meta.get("icon") in names, f"图标已打包：{meta.get('icon')}")
        deps = meta.get("depends", {})
        check("minecraft" in deps and "java" in deps and "fabric-api" in deps,
              f"依赖声明完整：{deps}")
        check(deps.get("fabricloader") == expected["loader"],
              f"Fabric Loader 要求 {deps.get('fabricloader')}（期望 {expected['loader']}）")
        check(deps.get("minecraft") == f"~{expected['mc']}",
              f"Minecraft 版本要求 {deps.get('minecraft')}（期望 ~{expected['mc']}）")
        check(expected["java"] == int(str(deps.get("java", ">=0")).lstrip(">=")), "Java 版本与模块要求一致")

        entrypoints = meta.get("entrypoints", {})
        for kind in ("main", "client"):
            classes = entrypoints.get(kind, [])
            check(bool(classes), f"声明了 {kind} 入口")
            for value in classes:
                cls = value.get("value") if isinstance(value, dict) else value
                path = cls.replace(".", "/") + ".class"
                check(path in names, f"{kind} 入口类存在：{cls}")

        # 2) 关键类
        missing = [c for c in REQUIRED_CLASSES if c not in names]
        check(not missing, f"关键类齐全（{len(REQUIRED_CLASSES)} 个）{'' if not missing else '缺：' + str(missing)}")
        if module in ("v1_20_1", "v1_21_1"):
            missing_legacy = [c for c in LEGACY_ONLY_CLASSES if c not in names]
            check(not missing_legacy, f"两版共用类齐全{'' if not missing_legacy else '缺：' + str(missing_legacy)}")
        module_classes = MODULE_CLASSES[module]
        missing_module = [c for c in module_classes if c not in names]
        check(not missing_module,
              f"{module} 专属类齐全（{len(module_classes)} 个）{'' if not missing_module else '缺：' + str(missing_module)}")
        forbidden = [c for c in MODULE_FORBIDDEN[module] if c in names]
        check(not forbidden,
              f"没有混入其他版本的类{'' if not forbidden else '：' + str(forbidden)}")

        # 3) 已移除功能（回血数字）反向校验
        present_removed = [c for c in REMOVED_CLASSES if c in names]
        check(not present_removed,
              f"已移除的回血数字类不存在{'' if not present_removed else '：' + str(present_removed)}")

        # 4) 字节码版本（取入口类）
        entry_class = entrypoints["main"][0]
        entry_class = entry_class.get("value") if isinstance(entry_class, dict) else entry_class
        data = jar.read(entry_class.replace(".", "/") + ".class")
        major = class_major(data)
        check(major == expected["major"], f"字节码 major {major}（期望 {expected['major']} / Java {expected['java']}）")

        # 5) 功能字符串与网络通道名是否编进常量池
        blob = b""
        for name in names:
            if name.endswith(".class"):
                blob += jar.read(name)
        wanted_strings = REQUIRED_STRINGS + MODULE_STRINGS[module]
        missing_str = [s for s in wanted_strings if s.encode("utf-8") not in blob]
        check(not missing_str,
              f"功能字符串与通道名已编入（{len(wanted_strings)} 项）{'' if not missing_str else '缺：' + str(missing_str)}")
        leftover_str = [s for s in REMOVED_STRINGS if s.encode("utf-8") in blob]
        check(not leftover_str,
              f"已移除的回血数字字符串不再出现{'' if not leftover_str else '：' + str(leftover_str)}")

        # 6) CombatSettings 字段表
        settings_class = "com/targetdummy/common/CombatSettings.class"
        if check(settings_class in names, "含 CombatSettings.class"):
            fields = class_fields(jar.read(settings_class))
            missing_fields = sorted(EXPECTED_SETTINGS_FIELDS - fields)
            check(not missing_fields,
                  f"CombatSettings 保留全部配置字段（{len(EXPECTED_SETTINGS_FIELDS)} 个）"
                  f"{'' if not missing_fields else '缺：' + str(missing_fields)}")
            removed_fields = sorted(REMOVED_SETTINGS_FIELDS & fields)
            check(not removed_fields,
                  f"CombatSettings 不再包含回血配置字段{'' if not removed_fields else '：' + str(removed_fields)}")

        # 7) 语言文件
        lang_dir = "assets/targetdummy/lang/"
        zh_name, en_name = lang_dir + "zh_cn.json", lang_dir + "en_us.json"
        if check(zh_name in names and en_name in names, "中英文语言文件都在"):
            zh = json.loads(jar.read(zh_name))
            en = json.loads(jar.read(en_name))
            ok(f"语言文件合法（zh {len(zh)} 键 / en {len(en)} 键）")
            check(set(zh) == set(en), f"中英键集合一致{'' if set(zh) == set(en) else '：差异 ' + str(set(zh) ^ set(en))}")

        # 8) 图标是合法 PNG
        icon_name = meta.get("icon")
        if icon_name and icon_name in names:
            check(jar.read(icon_name)[:8] == b"\x89PNG\r\n\x1a\n", "图标是合法 PNG")


def main() -> int:
    global current_module
    current_module = "总览"
    mod_version = read_version()
    print("=" * 68)
    print(f"target-dummy 冒烟测试  ·  mod 版本 {mod_version}")
    print("=" * 68)
    check(mod_version != "?", f"读到 gradle.properties 版本号：{mod_version}")

    for module, expected in EXPECTED.items():
        test_module(module, expected, mod_version)
    test_docs(mod_version)

    print("\n" + "=" * 68)
    print("分组统计：")
    for name, passed_count in passed_by_module.items():
        failed_count = len(failed_by_module.get(name, []))
        print(f"  {name}：{passed_count} 通过，{failed_count} 失败")
    for name, items in failed_by_module.items():
        if name not in passed_by_module:
            print(f"  {name}：0 通过，{len(items)} 失败")
    if failures:
        print(f"\n结果：{passes} 项通过，{len(failures)} 项失败")
        for item in failures:
            print(f"  - {item}")
        return 1
    print(f"\n结果：全部 {passes} 项检查通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
