package com.targetdummy.client.combat;

import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 战斗数字设置界面的「延迟打开器」（26.3 版）。
 *
 * 聊天栏提交命令时，客户端先执行命令再 setScreen(null) 关掉聊天栏；
 * 若在命令里直接打开界面会被紧接着的关界面一起关掉，表现为 /combat 没反应。
 * 因此命令只登记请求，由每 tick 的 {@link #tick(Minecraft)} 在下一 tick 真正打开。
 */
public final class CombatUi {
    private static final Logger LOGGER = LoggerFactory.getLogger("targetdummy");

    /** 收包/命令可能来自不同线程，所以用 volatile */
    private static volatile boolean openRequested;

    private CombatUi() {
    }

    /** 客户端 /combat 命令走这里，只登记请求 */
    public static void requestOpen() {
        openRequested = true;
        LOGGER.info("[targetdummy] 已收到打开战斗数字界面的请求，将在下一 tick 打开");
    }

    /** 由客户端 tick 调用：真正打开界面 */
    public static void tick(Minecraft mc) {
        if (!openRequested) {
            return;
        }
        openRequested = false;
        LOGGER.info("[targetdummy] 正在打开战斗数字设置界面");
        mc.setScreenAndShow(new CombatConfigScreen(CombatConfig.current()));
    }
}
