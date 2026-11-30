package dev.kizuna.meridian.technique.fabric.client;

import dev.kizuna.meridian.technique.fabric.world.FightVfx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** 客户端问格斗特效总开关的入口：出招的是不是本机玩家。规矩本身在 {@link FightVfx}。 */
public final class FightVfxClient {
    private FightVfxClient() {
        // 只有静态判断。
    }

    public static boolean shows(int attackerId) {
        var player = Minecraft.getInstance().player;
        return player != null && FightVfx.shows(attackerId, player.getId());
    }

    public static boolean shows(Entity attacker) {
        return attacker != null && shows(attacker.getId());
    }
}
