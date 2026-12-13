# Target Dummy（训练假人）

Minecraft Java 版的训练假人模组：假人被打死后原地满血复活、脱战自动回血，可以像玩家一样穿装备，
配一个游戏内面板改血量/回血/复活时间，并带一整套战斗数字（准心伤害、暴击变色、头顶回血飘字、DPS、假人血条）。

一套源码同时出三个版本的 jar：**1.20.1**、**1.21.1**、**26.3**。

## 功能

| 功能 | 说明 |
|---|---|
| 训练假人 | 站在原地的木桩靶，无 AI、抗击退、不会被刷掉；默认 20 血 |
| 原地复活 | 倒地动画播完后原地满血站起，复活时间可调（默认 3 秒） |
| 脱战回血 | 距上次受击 5 秒后按「回血/秒」恢复（默认 1.0，可设 0 关闭） |
| 装备 | 手持装备右键穿上对应槽位；潜行 + 空手右键按顺序脱下一件 |
| 配置面板 | 木棍右键假人打开：左列六格装备、中间 3D 预览（跟随鼠标转头）、右列数值、底部背包；支持拖拽换装、点选、Shift 快装快卸、右键卸下 |
| 战斗数字 | 准心处伤害数字（暴击换色并放大）、敌人头顶绿色回血飘字、DPS 两行统计（当前/峰值/总伤）、假人血条 |
| 删除假人 | 面板底部「删除假人」（两次确认）／潜行 + 木棍右键／`/targetdummy remove`；六格装备先还给你，背包满了掉脚边 |
| 配置界面 | `/combat` 或面板里的「战斗数字」按钮：开关各模块、改数值、选颜色，即时生效 |

## 版本与依赖

| Minecraft | 加载器 | Fabric API | Java |
|---|---|---|---|
| 1.20.1 | Fabric Loader ≥ 0.15.11 | 0.92.x（1.20.1） | 17 |
| 1.21.1 | Fabric Loader ≥ 0.15.11 | 0.116.x（1.21.1） | 21 |
| 26.3 | Fabric Loader ≥ 0.20.1 | 0.161.x（26.3） | 25 |

> 26.x 起游戏不再需要 yarn 映射，本模组按官方名（`Level`、`Identifier` 等）编写。
> 26.3 要求 Java 25，用 Java 17/21 启动会直接崩在 `UnsupportedClassVersionError`。

## 安装

1. 装好对应版本的 Fabric Loader 与 Fabric API。
2. 把对应版本的 jar 丢进 `.minecraft/mods/`（三个版本各一个 jar，不要混装）。
3. 启动游戏，创造模式物品栏「杂项」里有训练假人生成蛋。

## 使用

- **生成**：用生成蛋右键地面；或用 `/summon targetdummy:target_dummy`。
- **开面板**：手持木棍右键假人。
- **穿装备**：手持装备右键假人；或在面板里把背包物品拖到左边槽位。
- **脱装备**：潜行 + 空手右键（逐件脱）；面板里右键槽位也可。
- **删除**：潜行 + 木棍右键假人，或面板底部「删除假人」连点两次。
- **命令**（需要 OP 权限，作用于准星指向的假人）：

| 命令 | 作用 |
|---|---|
| `/targetdummy maxhealth <值>` | 改血量上限并回满 |
| `/targetdummy regen <每秒>` | 改脱战回血速度，0 = 关闭 |
| `/targetdummy respawn <秒>` | 改复活等待时间 |
| `/targetdummy info` | 查看准星指向假人的当前数值 |
| `/targetdummy remove` | 删除准星指向的假人 |
| `/combat` | 打开战斗数字设置界面（客户端命令） |

战斗数字配置文件：`config/damage-numbers.json`。手改坏了会自动备份成 `damage-numbers.json.broken` 并回落默认值。

## 从源码构建

需要 **Gradle 9.x** 与 JDK 17 / 21 / 25（Loom 会按模块自动选目标字节码版本），首次构建会下载对应版本的 Minecraft 与映射。

```bash
# 一次出三个版本的 jar
gradle build

# 只出某一个版本
gradle :v1_20_1:build
```

> 仓库没有附带 gradle wrapper（`gradle/wrapper/gradle-wrapper.jar` 是二进制，不便入库）。
> 用本机装的 Gradle 直接跑上面的命令，或先执行一次 `gradle wrapper --gradle-version 9.8.2` 生成 wrapper；
> 用 IntelliJ IDEA 直接「Open」本目录也能构建。

产物在 `v1_20_1/build/libs/`、`v1_21_1/build/libs/`、`v26_3/build/libs/`，
文件名形如 `target-dummy-<mod 版本>+<mc 版本>.jar`。

冒烟测试（不需要开游戏，校验 jar 结构、入口类、字节码版本、语言文件键、图标等）：

```bash
python tools/smoke_test.py
```

## 工程结构

```
common/          纯 Java 共享核心（配置数据、DPS 数学、数字格式化），不依赖 Minecraft
legacy/          1.20.1 与 1.21.1 共用的源码（实体、命令、面板、战斗数字渲染）
v1_20_1/         1.20.1 专属：FabricPacket 网络层、无 blitSprite 的面板绘制、脚底锚点 3D 预览
v1_21_1/         1.21.1 专属：CustomPacketPayload 网络层、blitSprite 面板
v26_3/           26.3 专属：官方名 API、GuiGraphicsExtractor / DeltaTracker 渲染、新输入系统
tools/           smoke_test.py（jar 冒烟测试）、icon.png.b64（图标源，构建时还原成 png）
```

两个旧版本共用一份源码，版本差异被压在每版几十行的适配文件里（`Net`、`ClientNet`、`Panel`、`Compat`）；
26.3 的渲染 API 换代太大（`GuiGraphicsExtractor`、`SubmitNodeCollector`），单独一套，但共用 `common/` 里的纯逻辑。

> 图标以 base64 文本存在 `tools/icon.png.b64`，`processResources` 阶段还原成
> `assets/targetdummy/icon.png`。要换图标，替换该 b64 文件即可（`base64 -w0 新图标.png > tools/icon.png.b64`）。

## 已知限制

- 假人是实体，不受 `mobGriefing` 影响，但会被 `/kill` 清掉；重启前请用 `/targetdummy remove` 回收装备。
- 面板里改的数值需要点「应用」才生效；只关闭面板不保存。
- 战斗数字按客户端 `trackRange`（默认 48 格）扫描生物血量变化，范围调太大有性能开销。
- 1.20.1 的 3D 预览锚点是「脚底」，模型位置由 `Panel#entityPreview` 按碰撞箱高度计算，换自定义模型需要重新标定。

## 许可

MIT，见 [LICENSE](LICENSE)。
