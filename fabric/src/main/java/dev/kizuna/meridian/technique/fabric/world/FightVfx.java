package dev.kizuna.meridian.technique.fabric.world;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * 格斗特效的总开关：只有出招的玩家自己看得到。
 *
 * <p>格斗特效指刀光拖尾、命中粒子、震屏、视角冲击、闪白、顿帧、慢镜头和目录声明的命中粒子。
 * NPC、怪和别的玩家出招时，看的人只剩动作和原版的受击反馈（受击红闪、击退、原版音效）。</p>
 *
 * <p>客户端发特效前问 {@code FightVfxClient.shows}（出招的是不是本机玩家）；服务端发粒子走
 * {@link #sendParticles}，只发给出招的玩家本人。两边落到同一条 {@link #shows(int, int)}。
 * 只管表现，不碰伤害、判定和手感数值。</p>
 */
public final class FightVfx {
    private FightVfx() {
        // 只有静态判断。
    }

    /** 这一下的格斗特效给不给 viewer 看：出招的就是 viewer 本人时才给。编号是实体的网络编号，两端一致。 */
    public static boolean shows(int attackerId, int viewerId) {
        return attackerId == viewerId;
    }

    public static boolean shows(Entity attacker, Entity viewer) {
        return attacker != null && viewer != null && shows(attacker.getId(), viewer.getId());
    }

    /** 服务端在世界里放格斗粒子：只发给看得到的玩家，也就是出招的玩家本人；NPC 和怪出招时谁也不发。 */
    public static void sendParticles(Entity attacker, ParticleOptions particle, double x, double y, double z,
                                     int count, double spreadX, double spreadY, double spreadZ, double speed) {
        if (!(attacker.level() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer viewer : level.players()) {
            if (shows(attacker, viewer)) {
                level.sendParticles(viewer, particle, false /* overrideLimiter */, false /* alwaysShow */,
                        x, y, z, count, spreadX, spreadY, spreadZ, speed);
            }
        }
    }
}
