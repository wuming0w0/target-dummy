package com.targetdummy.client.combat;

import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 战斗数字设置界面的「延迟打开器」。
 *
 * 为什么不能当场开界面：
 * 聊天栏按下回车的流程是「先 sendChatCommand（这里会跑到我们的 /combat 命令），
 * 再 minecraft.setScreen(null) 把聊天栏关掉」。而 Minecraft.execute() 在渲染线程上
 * 是**同步立刻执行**的（BlockableEventLoop.execute：当前就在主线程时直接 run()），
 * 所以当场 setScreen 打开的界面，会被紧接着的 setScreen(null) 一起关掉 ——
 * 表现就是「输入 /combat 一点反应都没有」。
 *
 * 因此这里只记一个待打开标记，由客户端每 tick 检查：等这一帧（聊天栏已经关掉）过完，
 * 再真正把界面开出来。
 */
public final class CombatUi {
    private static final Logger LOGGER = LoggerFactory.getLogger("targetdummy");

    /** 收包可能发生在网络线程，所以要 volatile */
    private static volatile boolean openRequested;

    private CombatUi() {
    }

    /** 客户端命令 / 服务端包都走这里，只登记请求 */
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
        // 已经在界面里了就不重复开
        if (mc.screen instanceof CombatConfigScreen) {
            return;
        }
        LOGGER.info("[targetdummy] 正在打开战斗数字设置界面");
        mc.setScreen(new CombatConfigScreen(CombatConfig.current()));
    }
}
