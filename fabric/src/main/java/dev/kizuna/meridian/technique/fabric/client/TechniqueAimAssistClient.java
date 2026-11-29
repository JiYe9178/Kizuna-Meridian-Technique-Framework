package dev.kizuna.meridian.technique.fabric.client;

import dev.kizuna.meridian.technique.fabric.world.TechniqueAimAssistNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.tomlj.Toml;
import org.tomlj.TomlParseResult;
import java.util.Map;

/**
 * 辅助瞄准的本机偏好：存在 config/meridian-technique-feel.toml 的 aim_assist（缺省开）。
 * 服务端按玩家记、断线回到缺省，所以进世界时发一次，设置页保存时再发一次。
 */
public final class TechniqueAimAssistClient {
    private static final String KEY = "aim_assist";
    private static final Logger LOG = LoggerFactory.getLogger("meridian_technique/aim_assist");

    private TechniqueAimAssistClient() {
        // 只有静态入口。
    }

    static void initialize() {
        // 配置写坏了不拦进世界，只是不发，服务端照缺省（开）处理。
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            try {
                send(load());
            } catch (RuntimeException failure) {
                LOG.warn("辅助瞄准偏好没有发给服务端：{}", failure.getMessage());
            }
        });
    }

    public static boolean load() {
        return parse(TechniqueFeelFile.read(TechniqueFeelSettings.DEFAULTS));
    }

    static boolean parse(String text) {
        // 没写按开着算；写错类型直接报错，不悄悄当成默认。
        TomlParseResult toml = Toml.parse(text);
        if (toml.hasErrors()) {
            throw new IllegalArgumentException(TechniqueFeelFile.NAME + " 写错了：" + toml.errors().getFirst());
        }
        Boolean value = toml.getBoolean(KEY);
        return value == null || value;
    }

    /** 写进本机配置（别的键原样留着），连着服务端时立刻发过去。 */
    public static void save(boolean enabled) {
        TechniqueFeelFile.write(Map.of(KEY, Boolean.toString(enabled)), TechniqueFeelSettings.DEFAULTS);
        send(enabled);
    }

    private static void send(boolean enabled) {
        // 服务端没装功法库（或者还没连上）就不发。
        if (ClientPlayNetworking.canSend(TechniqueAimAssistNetworking.PREFERENCE)) {
            ClientPlayNetworking.send(new TechniqueAimAssistNetworking.Preference(enabled));
        }
    }
}
