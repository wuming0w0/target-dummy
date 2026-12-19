package com.targetdummy.common;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Version-independent combat settings data + (de)serialization. The per-version
 * subclass only supplies the config file path (from that version's loader API).
 * Field names match the historic damage-numbers.json so old configs keep working.
 */
public class CombatSettings {
    public int lifetimeTicks = 24;
    public boolean onlyOwnHits = true;
    public boolean showDamage = true;
    public boolean showDamageDetail = true;
    public boolean mergeDamage = true;
    public boolean showDps = true;
    public boolean showDummyHealth = true;
    public int dpsResetTicks = 60;
    public float scale = 1.0f;
    public int maxNumbers = 40;
    public double trackRange = 48.0;
    public int colorNormal = 0xFFE3B0;
    public int colorCrit = 0xFF7A2A;

    protected static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static CombatSettings load(Path path) {
        return read(path, CombatSettings.class);
    }

    protected static <T extends CombatSettings> T read(Path path, Class<T> type) {
        if (Files.exists(path)) {
            try {
                T cfg = GSON.fromJson(Files.readString(path), type);
                if (cfg != null) {
                    cfg.sanitize();
                    return cfg;
                }
            } catch (IOException | RuntimeException ignored) {
                // 配置被手改坏（少个逗号、类型写错）时，先留一份 .broken 备份再落默认值，
                // 免得玩家的旧设置被一份默认配置直接覆盖掉。
                backupBroken(path);
            }
        }
        try {
            T cfg = type.getDeclaredConstructor().newInstance();
            cfg.save(path);
            return cfg;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void backupBroken(Path path) {
        try {
            Path broken = path.resolveSibling(path.getFileName() + ".broken");
            Files.move(path, broken, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }

    public void save(Path path) {
        this.sanitize();
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            // 先写临时文件再原子替换：写到一半崩溃 / 磁盘满也不会留下半截损坏的配置
            Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(this));
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
        }
    }

    /** Clamp everything to safe ranges so hand-edited json or panel input can't crash rendering. */
    public void sanitize() {
        this.lifetimeTicks = clamp(this.lifetimeTicks, 5, 200);
        this.dpsResetTicks = clamp(this.dpsResetTicks, 1, 1200);
        this.maxNumbers = clamp(this.maxNumbers, 1, 200);
        this.scale = clamp(this.scale, 0.25f, 4.0f);
        this.trackRange = clamp(this.trackRange, 4.0, 256.0);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(value, max));
    }
}