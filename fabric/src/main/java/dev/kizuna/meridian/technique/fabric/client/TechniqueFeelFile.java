package dev.kizuna.meridian.technique.fabric.client;

import net.fabricmc.loader.api.FabricLoader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * config/meridian-technique-feel.toml 的读写。这份文件客户端、服务端都读：打击反馈开关和辅助瞄准偏好是客户端的，
 * 输入缓冲和辅助瞄准的放宽数值是服务端的（单机两边读同一份）。写的时候只改给定的几个键，别的键和注释原样留着。
 */
final class TechniqueFeelFile {
    static final String NAME = "meridian-technique-feel.toml";

    private TechniqueFeelFile() {
        // 只有静态读写。
    }

    static String read(String defaults) {
        // 文件不在就写一份默认的再读。
        Path path = path();
        try {
            if (Files.notExists(path)) {
                Files.createDirectories(path.getParent());
                Files.writeString(path, defaults);
            }
            return Files.readString(path);
        } catch (IOException failure) {
            throw new UncheckedIOException("读不了打击反馈配置 " + path, failure);
        }
    }

    static void write(Map<String, String> values, String defaults) {
        // 先读现有内容（没有就从默认内容起），只替换给定的键再整份写回。
        Path path = path();
        try {
            String text = defaults;
            if (Files.exists(path)) {
                text = Files.readString(path);
            }
            Files.createDirectories(path.getParent());
            Files.writeString(path, merge(text, values));
        } catch (IOException failure) {
            throw new UncheckedIOException("写不了打击反馈配置 " + path, failure);
        }
    }

    static String merge(String text, Map<String, String> values) {
        // 每个键替换它所在的那一行；文件里没有这个键就接在末尾。
        String result = text;
        for (var entry : values.entrySet()) {
            String line = entry.getKey() + " = " + entry.getValue();
            Matcher matcher = Pattern.compile("^[ \\t]*" + Pattern.quote(entry.getKey()) + "[ \\t]*=.*$",
                    Pattern.MULTILINE).matcher(result);
            if (matcher.find()) {
                result = result.substring(0, matcher.start()) + line + result.substring(matcher.end());
            } else {
                if (!result.isEmpty() && !result.endsWith("\n")) {
                    result += "\n";
                }
                result += line + "\n";
            }
        }
        return result;
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve(NAME);
    }
}
