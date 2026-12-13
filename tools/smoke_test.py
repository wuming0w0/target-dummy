#!/usr/bin/env python3
"""target-dummy 冒烟测试（不需要启动游戏）。

校验每个版本的 jar：
  1. 产物存在、文件名与 gradle.properties 的版本对得上
  2. fabric.mod.json 合法，id / 版本 / 入口类 / 图标 / 依赖齐备
  3. 关键类都在 jar 里（实体、命令、面板、网络层、战斗数字、共用核心）
  4. 类文件字节码版本与该版本要求的 Java 一致
  5. 功能字符串确实被编进常量池（删除假人、战斗数字、/combat 等）
  6. 语言文件合法，zh_cn 与 en_us 键集合一致；图标是合法 PNG
  7. 没有重复 entry、没有备份文件/系统垃圾混进 jar

用法： python tools/smoke_test.py
退出码 0 = 全部通过；1 = 有失败项。
"""

from __future__ import annotations

import io
import json
import re
import struct
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

# 每个版本模块的期望值
EXPECTED = {
    "v1_20_1": {"mc": "1.20.1", "java": 17, "major": 61},
    "v1_21_1": {"mc": "1.21.1", "java": 21, "major": 65},
    "v26_3": {"mc": "26.3", "java": 25, "major": 69},
}

# 三版本都必须带的类
REQUIRED_CLASSES = [
    "com/targetdummy/TargetDummyEntity.class",
    "com/targetdummy/TargetDummyMod.class",
    "com/targetdummy/TargetDummyCommands.class",
    "com/targetdummy/client/TargetDummyClient.class",
    "com/targetdummy/client/TargetDummyScreen.class",
    "com/targetdummy/client/TargetDummyRenderer.class",
    "com/targetdummy/client/combat/CombatConfig.class",
    "com/targetdummy/client/combat/CombatConfigScreen.class",
    "com/targetdummy/client/combat/CrosshairNumbers.class",
    "com/targetdummy/client/combat/DpsTracker.class",
    "com/targetdummy/client/combat/DummyHealthHud.class",
    "com/targetdummy/client/combat/HealNumbers.class",
    "com/targetdummy/client/combat/CombatTracker.class",
    "com/targetdummy/common/CombatSettings.class",
    "com/targetdummy/common/DpsModel.class",
    "com/targetdummy/common/NumFormat.class",
]

# 只在 1.20.1 / 1.21.1 共用的两版里出现的类
LEGACY_ONLY_CLASSES = [
    "com/targetdummy/DummyNet.class",
    "com/targetdummy/client/combat/CombatHud.class",
    "com/targetdummy/client/combat/CombatUi.class",
    "com/targetdummy/Net.class",
]

# 必须能被编进 jar 的功能字符串（出现在任意 class 的常量池里即可）
REQUIRED_STRINGS = ["targetdummy", "combat", "删除假人", "战斗数字"]

failures: list[str] = []
passes = 0


def ok(msg: str) -> None:
    global passes
    passes += 1
    print(f"  [ OK ] {msg}")


def bad(msg: str) -> None:
    failures.append(msg)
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


def test_module(module: str, expected: dict, mod_version: str) -> None:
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

        # 3) 字节码版本（取入口类）
        entry_class = entrypoints["main"][0]
        entry_class = entry_class.get("value") if isinstance(entry_class, dict) else entry_class
        data = jar.read(entry_class.replace(".", "/") + ".class")
        major = class_major(data)
        check(major == expected["major"], f"字节码 major {major}（期望 {expected['major']} / Java {expected['java']}）")

        # 4) 功能字符串是否编进常量池
        blob = b""
        for name in names:
            if name.endswith(".class"):
                blob += jar.read(name)
        missing_str = [s for s in REQUIRED_STRINGS if s.encode("utf-8") not in blob]
        check(not missing_str, f"功能字符串已编入{'' if not missing_str else '缺：' + str(missing_str)}")

        # 5) 语言文件
        lang_dir = "assets/targetdummy/lang/"
        zh_name, en_name = lang_dir + "zh_cn.json", lang_dir + "en_us.json"
        if check(zh_name in names and en_name in names, "中英文语言文件都在"):
            zh = json.loads(jar.read(zh_name))
            en = json.loads(jar.read(en_name))
            ok(f"语言文件合法（zh {len(zh)} 键 / en {len(en)} 键）")
            check(set(zh) == set(en), f"中英键集合一致{'' if set(zh) == set(en) else '：差异 ' + str(set(zh) ^ set(en))}")

        # 6) 图标是合法 PNG
        icon_name = meta.get("icon")
        if icon_name and icon_name in names:
            check(jar.read(icon_name)[:8] == b"\x89PNG\r\n\x1a\n", "图标是合法 PNG")


def main() -> int:
    mod_version = read_version()
    print("=" * 68)
    print(f"target-dummy 冒烟测试  ·  mod 版本 {mod_version}")
    print("=" * 68)
    check(mod_version != "?", f"读到 gradle.properties 版本号：{mod_version}")

    for module, expected in EXPECTED.items():
        test_module(module, expected, mod_version)

    print("\n" + "=" * 68)
    if failures:
        print(f"结果：{passes} 项通过，{len(failures)} 项失败")
        for item in failures:
            print(f"  - {item}")
        return 1
    print(f"结果：全部 {passes} 项检查通过")
    return 0


if __name__ == "__main__":
    sys.exit(main())
