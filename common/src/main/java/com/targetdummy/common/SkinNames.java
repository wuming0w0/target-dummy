package com.targetdummy.common;

import java.util.regex.Pattern;

/** 正版玩家名（即假人皮肤名）的合法性校验，命令与各版本面板共用同一规则。 */
public final class SkinNames {
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private SkinNames() {
    }

    public static boolean isValid(String name) {
        return name != null && VALID.matcher(name).matches();
    }
}
