package dev.kizuna.meridian.technique.fabric.world;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import java.util.UUID;

/**
 * 辅助瞄准偏好：客户端进世界时和设置页保存时发一次开或关，服务端记到 {@link TechniqueAimAssist}，
 * 和 /meridian technique aim_assist 改的是同一份。服务端按玩家记、断线回到缺省，所以客户端每次进世界都重发。
 */
public final class TechniqueAimAssistNetworking {
    public static final CustomPacketPayload.Type<Preference> PREFERENCE = new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath("meridian_technique", "aim_assist"));

    private TechniqueAimAssistNetworking() {
        // 只有一个方向：客户端发给服务端。
    }

    public static void initialize() {
        // 在公共初始化里登记，两端才都能编解码；26.2 的收包回调已在服务端主线程上。
        PayloadTypeRegistry.serverboundPlay().register(PREFERENCE, Preference.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PREFERENCE,
                (payload, context) -> apply(context.player().getUUID(), payload));
    }

    static void apply(UUID player, Preference payload) {
        // 只改发包的那个人自己的偏好。
        TechniqueAimAssist.prefer(player, payload.enabled() ? TechniqueAimAssist.Preference.ON
                : TechniqueAimAssist.Preference.OFF);
    }

    /** 开着还是关着；只有这一个字段。 */
    public record Preference(boolean enabled) implements CustomPacketPayload {
        static final StreamCodec<ByteBuf, Preference> CODEC = ByteBufCodecs.BOOL.map(Preference::new, Preference::enabled);

        @Override
        public Type<Preference> type() {
            return PREFERENCE;
        }
    }
}
