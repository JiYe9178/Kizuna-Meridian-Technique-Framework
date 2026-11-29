package dev.kizuna.meridian.technique.fabric.world;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;

/**
 * 辅助瞄准的服务端数值，和其他手感数值同在 config/meridian-technique-feel.toml 里。
 * 文件或键不在时用默认值；写错类型或越界直接报错，不悄悄当成默认。
 */
record TechniqueAimAssistSettings(double extraAngleDegrees, double extraDistanceMeters) {
    static final double DEFAULT_EXTRA_ANGLE_DEGREES = 15;
    static final double DEFAULT_EXTRA_DISTANCE_METERS = 0.75;
    static final TechniqueAimAssistSettings DEFAULTS =
            new TechniqueAimAssistSettings(DEFAULT_EXTRA_ANGLE_DEGREES, DEFAULT_EXTRA_DISTANCE_METERS);
    private static final String FILE = "meridian-technique-feel.toml";
    private static final String ANGLE_KEY = "aim_assist_extra_angle_degrees";
    private static final String DISTANCE_KEY = "aim_assist_extra_distance_meters";
    private static final double MAX_EXTRA_ANGLE_DEGREES = 90;
    private static final double MAX_EXTRA_DISTANCE_METERS = 3;

    static TechniqueAimAssistSettings load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE);
        if (Files.notExists(path)) {
            return DEFAULTS;
        }
        try {
            return parse(Files.readString(path));
        } catch (IOException failure) {
            throw new UncheckedIOException("读不了手感配置 " + path, failure);
        }
    }

    static TechniqueAimAssistSettings parse(String text) {
        TomlParseResult toml = Toml.parse(text);
        if (toml.hasErrors()) {
            throw new IllegalArgumentException(FILE + " 写错了：" + toml.errors().getFirst());
        }
        double angle = value(toml, ANGLE_KEY, DEFAULT_EXTRA_ANGLE_DEGREES, MAX_EXTRA_ANGLE_DEGREES);
        double distance = value(toml, DISTANCE_KEY, DEFAULT_EXTRA_DISTANCE_METERS, MAX_EXTRA_DISTANCE_METERS);
        return new TechniqueAimAssistSettings(angle, distance);
    }

    private static double value(TomlParseResult toml, String key, double fallback, double maximum) {
        // 整数和小数都收；0 是这一项不放宽。
        if (!toml.contains(key)) {
            return fallback;
        }
        Object raw = toml.get(key);
        if (!(raw instanceof Number number)) {
            throw new IllegalArgumentException(FILE + " 的 " + key + " 要写数字：" + raw);
        }
        double value = number.doubleValue();
        if (!(value >= 0 && value <= maximum)) {
            throw new IllegalArgumentException(FILE + " 的 " + key + " 要在 0 到 " + maximum + " 之间：" + value);
        }
        return value;
    }
}
