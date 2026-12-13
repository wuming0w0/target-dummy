package com.targetdummy.client.combat;

import com.targetdummy.common.CombatSettings;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;

/**
 * 战斗数字配置。数据与序列化在 {@link CombatSettings} 共享核心里，
 * 这里只负责用本版本的 FabricLoader 提供配置文件路径。沿用旧的 damage-numbers.json，老配置不丢。
 */
public final class CombatConfig extends CombatSettings {
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("damage-numbers.json");

    public static CombatConfig load() {
        return read(PATH, CombatConfig.class);
    }

    public void save() {
        this.save(PATH);
    }
}
