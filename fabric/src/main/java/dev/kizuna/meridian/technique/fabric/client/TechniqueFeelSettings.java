package dev.kizuna.meridian.technique.fabric.client;

import net.fabricmc.loader.api.FabricLoader;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 本机的打击反馈开关，读 config/meridian-technique-feel.toml。
 * 文件不在就写一份默认的，只影响自己看到的画面。
 */
public record TechniqueFeelSettings(boolean hitParticles, boolean blood, boolean cameraShake, boolean viewPunch,
                                    boolean slowMotion, boolean flash) {
    private static final String FILE = "meridian-technique-feel.toml";
    private static final String DEFAULTS = """
            # 打击反馈（只影响你自己的画面，改完重进世界生效）

            # 打中时要不要出粒子。
            hit_particles = true

            # 打中有血肉的目标时出不出血。关掉以后换成普通的冲击粒子。
            blood = true

            # 打中或挨打时镜头要不要震一下。
            camera_shake = true

            # 重击命中时视角要不要瞬间收窄再弹回。
            view_punch = true

            # 破架一类的时刻要不要短暂放慢画面。
            slow_motion = true

            # 命中时要不要闪光。
            flash = true

            # 输入缓冲（毫秒，服务端读；单机就是这份文件）。
            # 招式按早了一点，替你记这么久，到能出手时自己放出来。0 是关掉。
            input_buffer_millis = 400
            """;

    public static TechniqueFeelSettings load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE);
        try {
            if (Files.notExists(path)) {
                Files.createDirectories(path.getParent());
                Files.writeString(path, DEFAULTS);
            }
            return parse(Files.readString(path));
        } catch (IOException failure) {
            throw new UncheckedIOException("读不了打击反馈配置 " + path, failure);
        }
    }

    public static TechniqueFeelSettings parse(String text) {
        // 缺的键用默认值；写错类型直接报错，不悄悄当成默认。
        TomlParseResult toml = Toml.parse(text);
        if (toml.hasErrors()) {
            throw new IllegalArgumentException(FILE + " 写错了：" + toml.errors().getFirst());
        }
        return new TechniqueFeelSettings(enabled(toml, "hit_particles"), enabled(toml, "blood"),
                enabled(toml, "camera_shake"), enabled(toml, "view_punch"), enabled(toml, "slow_motion"),
                enabled(toml, "flash"));
    }

    private static boolean enabled(TomlParseResult toml, String key) {
        // 没写这一项按开着算。
        Boolean value = toml.getBoolean(key);
        return value == null || value;
    }

    public static void save(TechniqueFeelSettings settings) {
        // 设置页只改这六个客户端开关，服务端读取的输入缓冲保持现有默认值。
        Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE);
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, encode(settings));
        } catch (IOException failure) {
            throw new UncheckedIOException("写不了打击反馈配置 " + path, failure);
        }
    }

    private static String encode(TechniqueFeelSettings settings) {
        // 使用稳定键序，便于用户手动检查和版本间迁移。
        return "hit_particles = " + settings.hitParticles() + "\n"
                + "blood = " + settings.blood() + "\n"
                + "camera_shake = " + settings.cameraShake() + "\n"
                + "view_punch = " + settings.viewPunch() + "\n"
                + "slow_motion = " + settings.slowMotion() + "\n"
                + "flash = " + settings.flash() + "\n"
                + "input_buffer_millis = 400\n";
    }
}
