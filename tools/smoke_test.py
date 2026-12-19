#!/usr/bin/env python3
"""target-dummy 冒烟测试（不需要启动游戏、离线可跑）。

对每个版本模块的 jar 做静态校验：
  1. 产物唯一、文件名与 gradle.properties 的版本 / 游戏版本对得上
  2. 源码里的每个类都在 jar 里（自动从 srcDir 推导，新增/删除类不用改脚本），
     且 jar 里没有来源不明的类（已移除功能的残留类会被抓出来）
  3. 工程师自己标注的核心功能类、版本专属类存在，且没有混入其他版本的专属类
  4. 网络层：每个通道名写在对应包的常量池里、注册类引用了这个包、
     包实现的接口随版本正确（1.20.1 FabricPacket / 1.21.1 与 26.3 CustomPacketPayload）
  5. jar 内全部 class 的字节码版本（major）都与该模块的 Java 目标一致
  6. fabric.mod.json 合法，id / 版本 / 入口 / 依赖范围（minecraft / java / loader）齐备，
     元数据字段完整，描述里不含已移除功能的字样
  7. CombatSettings 的字段表保留应有字段、没有已删除的字段
  8. 语言文件合法、中英键集合一致、必需键存在、源码里 translatable 用到的键都在；
     生成蛋模型资源存在且合法；图标是 128×128 的合法 PNG
  9. 已移除功能（回血数字）的类 / 字符串 / 配置字段不再出现在 jar 里
 10. 文档一致：CHANGELOG 顶部版本 = gradle.properties；README 不描述已移除功能、
     且列出 gradle.properties 里的全部 minecraft / API 版本；FEATURES.md 存在且带当前版本号

用法：python tools/smoke_test.py
退出码 0 = 全部通过；1 = 有失败项。
"""

from __future__ import annotations

import json
import re
import struct
import sys
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# 每个版本模块的源码目录（与各模块 build.gradle 的 srcDir 一致）
SRC_DIRS = {
    "v1_20_1": ["v1_20_1/src/main/java", "v1_20_1/src/client/java",
                "legacy/src/main/java", "legacy/src/client/java", "common/src/main/java"],
    "v1_21_1": ["v1_21_1/src/main/java", "v1_21_1/src/client/java",
                "legacy/src/main/java", "legacy/src/client/java", "common/src/main/java"],
    "v26_3": ["v26_3/src/main/java", "v26_3/src/client/java", "common/src/main/java"],
}

# fabric.mod.json 里声明的 Fabric Loader 最低版本（gradle.properties 里的是构建/测试用的 loader 版本）
MIN_LOADER = {
    "v1_20_1": ">=0.15.11",
    "v1_21_1": ">=0.15.11",
    "v26_3": ">=0.20.1",
}

# 网络通道名 → 该版本承载它的类（简单类名）
CHANNELS = {
    "v1_20_1": {
        "dummy_damage": "DummyDamagePacket",
        "equip_dummy": "EquipDummyPacket", "hit_notify": "HitNotifyPacket",
        "open_combat": "OpenCombatPacket", "remove_dummy": "RemoveDummyPacket",
        "set_effect": "SetDummyEffectPacket", "set_health_lock": "SetHealthLockPacket",
        "set_skin": "SetSkinPacket", "update_dummy": "UpdateDummyPacket",
    },
    "v1_21_1": {
        "dummy_damage": "DummyDamagePayload",
        "equip_dummy": "EquipDummyPayload", "hit_notify": "HitNotifyPayload",
        "open_combat": "OpenCombatPayload", "remove_dummy": "RemoveDummyPayload",
        "set_effect": "SetDummyEffectPayload", "set_health_lock": "SetHealthLockPayload",
        "set_skin": "SetSkinPayload", "update_dummy": "UpdateDummyPayload",
    },
    "v26_3": {
        "dummy_damage": "DummyDamagePayload",
        "equip_dummy": "EquipDummyPayload", "hit_notify": "HitNotifyPayload",
        "remove_dummy": "RemoveDummyPayload", "set_effect": "SetDummyEffectPayload",
        "set_health_lock": "SetHealthLockPayload", "set_skin": "SetSkinPayload",
        "update_dummy": "UpdateDummyPayload",
    },
}

# 每个版本网络包必须实现的接口（1.21.1 的 Minecraft 类在 jar 里是 intermediary 名）
NETWORK_INTERFACES = {
    "v1_20_1": {"net/fabricmc/fabric/api/networking/v1/FabricPacket"},
    "v1_21_1": {"net/minecraft/class_8710",
                "net/minecraft/network/protocol/common/custom/CustomPacketPayload"},
    "v26_3": {"net/minecraft/network/protocol/common/custom/CustomPacketPayload"},
}

# 注册网络包的服务端类（简单类名）
NET_REGISTRY_CLASS = {
    "v1_20_1": "Net",
    "v1_21_1": "Net",
    "v26_3": "TargetDummyNetworking",
}

# 三版本都必须带的核心功能类（防止整块源码被误删；其余类由 SRC_DIRS 自动推导）
CORE_CLASSES = [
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
    "com/targetdummy/client/combat/CombatUi.class",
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
    "com/targetdummy/Net.class",
]

# 不允许出现在该版本 jar 里的类（防止整理工程时把别的版本源码串进来）
MODULE_FORBIDDEN = {
    "v1_20_1": ["com/targetdummy/DummyCombatEvents.class",
                "com/targetdummy/TargetDummyNetworking.class",
                "com/targetdummy/client/DummyPlayerModel.class",
                "com/targetdummy/client/DummyState.class",
                "com/targetdummy/SetSkinPayload.class",
                "com/targetdummy/OpenCombatPayload.class"],
    "v1_21_1": ["com/targetdummy/DummyCombatEvents.class",
                "com/targetdummy/TargetDummyNetworking.class",
                "com/targetdummy/client/DummyPlayerModel.class",
                "com/targetdummy/client/DummyState.class",
                "com/targetdummy/SetSkinPacket.class",
                "com/targetdummy/OpenCombatPacket.class"],
    "v26_3": LEGACY_ONLY_CLASSES + ["com/targetdummy/OpenCombatPayload.class",
                                     "com/targetdummy/OpenCombatPacket.class",
                                     "com/targetdummy/SetDummyEffectPacket.class"],
}

# 已移除功能（回血数字）：不该再出现在任何版本 jar 里
REMOVED_CLASSES = [
    "com/targetdummy/client/combat/HealNumbers.class",
]
REMOVED_STRINGS = [
    "HealNumbers", "showHealing", "mergeHealing", "colorHeal", "回血数字", "回血合并",
]
REMOVED_DESCRIPTION_WORDS = ["healing numbers", "回血数字", "回血飘字", "HealNumbers"]

# 战斗数字配置应保留的字段（CombatSettings.class 的字段表）
EXPECTED_SETTINGS_FIELDS = {
    "lifetimeTicks", "onlyOwnHits", "showDamage", "showDamageDetail", "mergeDamage",
    "showDps", "showDummyHealth", "dpsResetTicks", "scale", "maxNumbers",
    "trackRange", "colorNormal", "colorCrit",
}
REMOVED_SETTINGS_FIELDS = {"showHealing", "mergeHealing", "colorHeal"}

# 语言文件必备键
REQUIRED_LANG_KEYS = {
    "entity.targetdummy.target_dummy",
    "item.targetdummy.target_dummy_spawn_egg",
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


def read_properties() -> dict[str, str]:
    props: dict[str, str] = {}
    for line in (ROOT / "gradle.properties").read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            props[key.strip()] = value.strip()
    return props


def module_expect(module: str, props: dict[str, str]) -> dict:
    suffix = module[1:]  # "v1_20_1" -> "1_20_1"
    java = int(props[f"java_{suffix}"])
    return {
        "mc": props[f"mc_{suffix}"],
        "java": java,
        "major": java + 44,  # Java 17 -> 61, 21 -> 65, 25 -> 69
        "api": props[f"api_{suffix}"],
        "loader": props[f"loader_{suffix}"],
    }


def class_major(data: bytes) -> int:
    return struct.unpack(">H", data[6:8])[0]


def parse_class(data: bytes) -> dict:
    """Minimal Java class-file parser: major, name, super name, interfaces, field names."""
    pos = 8
    cp_count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    utf8: dict[int, str] = {}
    class_names: dict[int, int] = {}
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
        elif tag == 7:
            class_names[i] = struct.unpack_from(">H", data, pos)[0]
            pos += 2
        elif tag in (8, 16, 19, 20):
            pos += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            pos += 4
        elif tag == 15:
            pos += 3
        else:
            raise ValueError(f"unknown constant pool tag {tag}")
        i += 1

    def class_label(index: int) -> str | None:
        if index == 0:
            return None
        return utf8.get(class_names.get(index, -1), f"#{index}")

    pos += 2  # access_flags
    this_name = class_label(struct.unpack_from(">H", data, pos)[0])
    pos += 2
    super_name = class_label(struct.unpack_from(">H", data, pos)[0])
    pos += 2
    interfaces_count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    interfaces = []
    for _ in range(interfaces_count):
        interfaces.append(class_label(struct.unpack_from(">H", data, pos)[0]))
        pos += 2
    fields: set[str] = set()
    field_count = struct.unpack_from(">H", data, pos)[0]
    pos += 2
    for _ in range(field_count):
        _access, name_idx, _desc_idx, attr_count = struct.unpack_from(">HHHH", data, pos)
        fields.add(utf8.get(name_idx, ""))
        pos += 8
        for _ in range(attr_count):
            _attr_name, attr_len = struct.unpack_from(">HI", data, pos)
            pos += 6 + attr_len
    return {
        "major": class_major(data),
        "name": this_name,
        "super": super_name,
        "interfaces": interfaces,
        "fields": fields,
    }


def classes_from_sources(module: str) -> set[str]:
    """源码目录里每个 .java 文件对应的顶层 class 路径。"""
    result: set[str] = set()
    for rel_dir in SRC_DIRS[module]:
        base = ROOT / rel_dir
        if not base.is_dir():
            continue
        for path in base.rglob("*.java"):
            rel = path.relative_to(base).with_suffix(".class")
            result.add(rel.as_posix())
    return result


def source_texts(module: str) -> str:
    chunks = []
    for rel_dir in SRC_DIRS[module]:
        base = ROOT / rel_dir
        if base.is_dir():
            for path in base.rglob("*.java"):
                chunks.append(path.read_text(encoding="utf-8", errors="replace"))
    return "\n".join(chunks)


def java_method_body(text: str, signature: str) -> str | None:
    """按签名找到 Java 方法并用花括号配对截出方法体。"""
    start = text.find(signature)
    if start < 0:
        return None
    open_idx = text.find("{", start + len(signature))
    if open_idx < 0:
        return None
    depth = 0
    for i in range(open_idx, len(text)):
        if text[i] == "{":
            depth += 1
        elif text[i] == "}":
            depth -= 1
            if depth == 0:
                return text[open_idx + 1:i]
    return None


def png_size(data: bytes) -> tuple[int, int] | None:
    if data[:8] != b"\x89PNG\r\n\x1a\n" or data[12:16] != b"IHDR":
        return None
    return struct.unpack(">II", data[16:24])


def test_docs(mod_version: str, props: dict[str, str], expect: dict[str, dict]) -> None:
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
        missing_versions = [e["mc"] for e in expect.values() if e["mc"] not in text]
        check(not missing_versions,
              f"README 列出全部 Minecraft 版本{'' if not missing_versions else '：缺 ' + str(missing_versions)}")
        missing_apis = [e["api"] for e in expect.values() if e["api"] not in text]
        check(not missing_apis,
              f"README 的 Fabric API 版本与 gradle.properties 一致{'' if not missing_apis else '：缺 ' + str(missing_apis)}")
        check("FEATURES.md" in text, "README 链接了功能清单 FEATURES.md")

    features = ROOT / "FEATURES.md"
    if check(features.exists(), "FEATURES.md 存在"):
        text = features.read_text(encoding="utf-8")
        check(f"v{mod_version}" in text, f"FEATURES.md 标注当前版本 v{mod_version}")
        missing_mc = [e["mc"] for e in expect.values() if e["mc"] not in text]
        check(not missing_mc, f"FEATURES.md 覆盖全部 Minecraft 版本{'' if not missing_mc else '：缺 ' + str(missing_mc)}")
        # 配置字段表与代码里的字段表保持同步
        missing_fields = [f for f in sorted(EXPECTED_SETTINGS_FIELDS) if f not in text]
        check(not missing_fields,
              f"FEATURES.md 列出全部战斗数字配置字段{'' if not missing_fields else '：缺 ' + str(missing_fields)}")


def test_module(module: str, expected: dict, mod_version: str) -> None:
    global current_module
    current_module = module
    libs = sorted((ROOT / module / "build" / "libs").glob("target-dummy-*.jar"))
    libs = [j for j in libs if "sources" not in j.name]
    current = [j for j in libs if f"-{mod_version}+" in j.name]
    stale_jars = [j.name for j in libs if j not in current]
    print(f"\n--- {module}（目标 Minecraft {expected['mc']}，Java {expected['java']}，API {expected['api']}）")
    if stale_jars:
        print(f"  [INFO] build/libs 下有旧版本产物（不影响判定，共 {len(stale_jars)} 个）")

    if not check(len(current) == 1, f"当前版本产物唯一：{[j.name for j in current]}"):
        return
    jar_path = current[0]
    wanted = f"target-dummy-{mod_version}+{expected['mc']}.jar"
    check(jar_path.name == wanted, f"文件名 {jar_path.name}（期望 {wanted}）")

    with zipfile.ZipFile(jar_path) as jar:
        names = jar.namelist()
        name_set = set(names)
        dupes = {n for n in names if names.count(n) > 1}
        check(not dupes, f"无重复 entry（{len(names)} 个条目）")
        junk = [n for n in names if n.endswith((".old", ".bak", ".DS_Store", ".iml", ".java", ".py"))
                or "build/" in n]
        check(not junk, f"无备份/源码/垃圾文件混入{'' if not junk else '：' + str(junk[:5])}")

        # 1) fabric.mod.json
        if not check("fabric.mod.json" in name_set, "含 fabric.mod.json"):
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
        meta_missing = [k for k in ("name", "description", "authors", "license", "environment", "contact")
                        if not meta.get(k)]
        check(not meta_missing, f"元数据字段完整{'' if not meta_missing else '：缺 ' + str(meta_missing)}")
        desc = str(meta.get("description", "")).lower()
        stale_desc = [w for w in REMOVED_DESCRIPTION_WORDS if w.lower() in desc]
        check(not stale_desc,
              f"描述不提及已移除功能{'' if not stale_desc else '：' + str(stale_desc)}")

        check(meta.get("icon") in name_set, f"图标已打包：{meta.get('icon')}")
        deps = meta.get("depends", {})
        check("minecraft" in deps and "java" in deps and "fabric-api" in deps,
              f"依赖声明完整：{deps}")
        check(deps.get("fabricloader") == MIN_LOADER[module],
              f"Fabric Loader 要求 {deps.get('fabricloader')}（期望 {MIN_LOADER[module]}）")
        check(deps.get("minecraft") == f"~{expected['mc']}",
              f"Minecraft 版本要求 {deps.get('minecraft')}（期望 ~{expected['mc']}）")
        check(deps.get("java") == f">={expected['java']}",
              f"Java 版本要求 {deps.get('java')}（期望 >={expected['java']}）")

        entrypoints = meta.get("entrypoints", {})
        for kind in ("main", "client"):
            classes = entrypoints.get(kind, [])
            check(bool(classes), f"声明了 {kind} 入口")
            for value in classes:
                cls = value.get("value") if isinstance(value, dict) else value
                path = cls.replace(".", "/") + ".class"
                check(path in name_set, f"{kind} 入口类存在：{cls}")

        # 2) 源码类全部入包、jar 里没有来源不明的类
        jar_classes = {n for n in names if n.startswith("com/targetdummy/") and n.endswith(".class")}
        expected_classes = classes_from_sources(module)
        missing_src = sorted(expected_classes - jar_classes)
        check(not missing_src,
              f"源码类全部入包（{len(expected_classes)} 个顶层类）{'' if not missing_src else '：缺 ' + str(missing_src[:8])}")
        unknown = sorted(
            c for c in jar_classes - expected_classes
            if "$" not in Path(c).name
        )
        check(not unknown,
              f"jar 内无来源不明的类{'' if not unknown else '：' + str(unknown[:8])}")

        # 3) 核心功能类、版本专属类
        missing_core = [c for c in CORE_CLASSES if c not in name_set]
        check(not missing_core,
              f"核心功能类齐全（{len(CORE_CLASSES)} 个）{'' if not missing_core else '：缺 ' + str(missing_core)}")
        if module in ("v1_20_1", "v1_21_1"):
            missing_legacy = [c for c in LEGACY_ONLY_CLASSES if c not in name_set]
            check(not missing_legacy,
                  f"两版共用类齐全{'' if not missing_legacy else '：缺 ' + str(missing_legacy)}")
        forbidden = [c for c in MODULE_FORBIDDEN[module] if c in name_set]
        check(not forbidden,
              f"没有混入其他版本的专属类{'' if not forbidden else '：' + str(forbidden)}")

        # 4) 网络层：通道名、注册引用、接口版本
        registry = NET_REGISTRY_CLASS[module]
        registry_classes = [n for n in name_set
                            if Path(n).name == registry + ".class"]
        registry_blob = b""
        for rc in registry_classes:
            registry_blob += jar.read(rc)
        channel_problems = []
        for channel, cls in CHANNELS[module].items():
            path = f"com/targetdummy/{cls}.class"
            if path not in name_set:
                channel_problems.append(f"{channel}: 缺 {cls}.class")
                continue
            data = jar.read(path)
            if channel.encode("utf-8") not in data:
                channel_problems.append(f"{channel}: {cls} 常量池没有通道名")
                continue
            info = parse_class(data)
            if not set(info["interfaces"]) & NETWORK_INTERFACES[module]:
                channel_problems.append(f"{channel}: {cls} 未实现该版本的网络接口 {info['interfaces']}")
            if cls.encode("utf-8") not in registry_blob:
                channel_problems.append(f"{channel}: {registry} 未引用 {cls}")
        check(not channel_problems,
              f"网络通道 / 接口 / 注册一致（{len(CHANNELS[module])} 个）{'' if not channel_problems else '：' + str(channel_problems)}")

        # 5) 全部 class 的字节码版本
        class_majors: dict[str, int] = {}
        for name in sorted(jar_classes):
            data = jar.read(name)
            class_majors[name] = class_major(data)
        bad_major = sorted(f"{n}@{m}" for n, m in class_majors.items() if m != expected["major"])
        check(not bad_major,
              f"全部 {len(class_majors)} 个类的字节码 major = {expected['major']}"
              f"（Java {expected['java']}）{'' if not bad_major else '：例外 ' + str(bad_major[:5])}")

        # 6) 已移除功能（回血数字）反向校验
        present_removed = [c for c in REMOVED_CLASSES if c in name_set]
        check(not present_removed,
              f"已移除的回血数字类不存在{'' if not present_removed else '：' + str(present_removed)}")
        blob = b"".join(jar.read(n) for n in jar_classes)
        leftover_str = [s for s in REMOVED_STRINGS if s.encode("utf-8") in blob]
        check(not leftover_str,
              f"已移除的回血数字字符串不再出现{'' if not leftover_str else '：' + str(leftover_str)}")

        # 7) CombatSettings 字段表
        settings_class = "com/targetdummy/common/CombatSettings.class"
        if check(settings_class in name_set, "含 CombatSettings.class"):
            fields = parse_class(jar.read(settings_class))["fields"]
            missing_fields = sorted(EXPECTED_SETTINGS_FIELDS - fields)
            check(not missing_fields,
                  f"CombatSettings 保留全部配置字段（{len(EXPECTED_SETTINGS_FIELDS)} 个）"
                  f"{'' if not missing_fields else '：缺 ' + str(missing_fields)}")
            removed_fields = sorted(REMOVED_SETTINGS_FIELDS & fields)
            check(not removed_fields,
                  f"CombatSettings 不再包含已删除的回血字段{'' if not removed_fields else '：' + str(removed_fields)}")

        # 8) 语言文件
        zh_name = "assets/targetdummy/lang/zh_cn.json"
        en_name = "assets/targetdummy/lang/en_us.json"
        if check(zh_name in name_set and en_name in name_set, "中英文语言文件都在"):
            zh = json.loads(jar.read(zh_name))
            en = json.loads(jar.read(en_name))
            ok(f"语言文件合法（zh {len(zh)} 键 / en {len(en)} 键）")
            check(set(zh) == set(en),
                  f"中英键集合一致{'' if set(zh) == set(en) else '：差异 ' + str(set(zh) ^ set(en))}")
            empty = [k for k in REQUIRED_LANG_KEYS if not zh.get(k) or not en.get(k)]
            check(not empty, f"必备语言键齐全且非空{'' if not empty else '：' + str(empty)}")
            used_keys = set(re.findall(r'translatable\(\s*"([^"]+)"', source_texts(module)))
            missing_keys = sorted(used_keys - set(zh))
            check(not missing_keys,
                  f"源码里 translatable 的键都在语言文件里（{len(used_keys)} 个）"
                  f"{'' if not missing_keys else '：缺 ' + str(missing_keys)}")

        # 9) 生成蛋模型
        model_rel = ("assets/targetdummy/items/target_dummy_spawn_egg.json" if module == "v26_3"
                     else "assets/targetdummy/models/item/target_dummy_spawn_egg.json")
        if check(model_rel in name_set, f"生成蛋模型资源存在：{model_rel}"):
            try:
                model = json.loads(jar.read(model_rel))
                check(bool(model), f"生成蛋模型 JSON 合法（{model_rel}）")
            except Exception as exc:  # noqa: BLE001
                bad(f"生成蛋模型解析失败：{exc}")

        # 10) 图标 PNG 与尺寸
        icon_name = meta.get("icon")
        if icon_name and icon_name in name_set:
            size = png_size(jar.read(icon_name))
            check(size == (128, 128), f"图标是 128×128 的合法 PNG（实际 {size}）")

        # 11) 抗指令击杀：kill 不得移除/致死假人，且服务端拦截 remove(KILLED)
        entity_src = ("v26_3/src/main/java/com/targetdummy/TargetDummyEntity.java"
                      if module == "v26_3"
                      else "legacy/src/main/java/com/targetdummy/TargetDummyEntity.java")
        entity_text = (ROOT / entity_src).read_text(encoding="utf-8")
        kill_sig = ("public void kill(ServerLevel level)" if module == "v26_3"
                    else "public void kill()")
        kill_body = java_method_body(entity_text, kill_sig)
        if check(kill_body is not None, f"TargetDummyEntity 声明 {kill_sig}"):
            forbidden_calls = [c for c in ("removeDummy", "super.kill", ".hurt", ".discard", ".remove(")
                               if c in kill_body]
            check(not forbidden_calls,
                  f"kill 为空操作，不致死/不移除/不归还装备"
                  f"{'' if not forbidden_calls else '：' + str(forbidden_calls)}")
        remove_body = java_method_body(entity_text, "public void remove(Entity.RemovalReason reason)")
        if check(remove_body is not None, "TargetDummyEntity 覆写 remove(Entity.RemovalReason)"):
            guard_ok = ("RemovalReason.KILLED" in remove_body and "super.remove(reason)" in remove_body
                        and "isClientSide()" in remove_body)
            check(guard_ok, "服务端拦截 remove(KILLED)，其余移除原因放行")

        # 12) 客户端复活判定：按血量判断并清 dead/deathTime（26.3 的 dead 标记不会同步回客户端）
        tick_body = java_method_body(entity_text, "public void tick()")
        if check(tick_body is not None, "TargetDummyEntity 声明 tick()"):
            revive_ok = ("getHealth() > 0.0f" in tick_body and "this.dead = false;" in tick_body
                         and "this.deathTime = 0;" in tick_body)
            check(revive_ok, "客户端按血量复活并清除 dead / deathTime，不会一直停在死亡状态")


def main() -> int:
    global current_module
    started = time.monotonic()
    current_module = "总览"
    props = read_properties()
    mod_version = props.get("version", "?")
    expect = {module: module_expect(module, props) for module in SRC_DIRS}

    print("=" * 68)
    print(f"target-dummy 冒烟测试  ·  mod 版本 {mod_version}")
    print("=" * 68)
    check(mod_version != "?", f"读到 gradle.properties 版本号：{mod_version}")

    for module, expected in expect.items():
        test_module(module, expected, mod_version)
    test_docs(mod_version, props, expect)

    elapsed = time.monotonic() - started
    print("\n" + "=" * 68)
    print(f"分组统计（{elapsed:.2f}s）：")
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
