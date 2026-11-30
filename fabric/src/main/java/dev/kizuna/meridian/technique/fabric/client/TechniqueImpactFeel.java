package dev.kizuna.meridian.technique.fabric.client;

import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.HitFeel;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.HitTier;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.FeelHint;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * 命中时本人镜头的震动和视角冲击。只改本机这一帧的镜头朝向和视角，不动实体、不发包；
 * 只在本机玩家自己出招打中时出现（见 {@link FightVfxClient}），强度随打得多重变化，配置里可以分别关掉。
 * NPC、怪和别的玩家出招时，挨打的和旁观的都不震、不闪，也不发 {@link #IMPACT}。
 *
 * <p>时间按本机的游戏刻加帧内进度算，不看墙上时钟：暂停时停住，游戏被调慢时一起变慢。</p>
 */
public final class TechniqueImpactFeel {
    /** 一次命中在本机的分量：打得多重、本人是出手还是挨打、离本人眼睛多远。只为本机玩家出的招发出。 */
    public record Impact(HitTier tier, boolean dealt, boolean taken, double distance, FeelHint feel) {
        public Impact(HitTier tier, boolean dealt, boolean taken, double distance) {
            this(tier, dealt, taken, distance, FeelHint.getDefaultInstance());
        }
    }

    @FunctionalInterface
    public interface Listener {
        void impact(Impact impact);
    }

    /** 本机玩家出招打中时通知一次，动画和音效一侧据此接顿帧一类的表现。 */
    public static final Event<Listener> IMPACT = EventFactory.createArrayBacked(Listener.class,
            listeners -> impact -> {
                for (Listener listener : listeners) {
                    listener.impact(impact);
                }
            });

    private record Pulse(double startMillis, long millis, float strength) { }

    private static final Pulse NONE = new Pulse(0, 0, 0);
    private static final double MILLIS_PER_TICK = 50;
    private static final double MILLIS_PER_SECOND = 1000;
    /** 四档的镜头摆幅（度）和持续时间：擦到、轻、重、打死。 */
    private static final float[] SHAKE_DEGREES = {0, 1.05f, 2.5f, 3.8f};
    private static final long[] SHAKE_MILLIS = {0, 160, 220, 300};
    /** 四档的视角收窄比例。 */
    private static final float[] PUNCH_RATIO = {0, 0, 0.12f, 0.17f};
    private static final long PUNCH_MILLIS = 180;
    private static final long FLASH_MILLIS = 90;
    private static final float FLASH_STRENGTH = 0.32f;
    private static final double YAW_HERTZ = 31;
    private static final double PITCH_HERTZ = 23;
    private static final double PITCH_PHASE = 1.3;
    private static final float PITCH_SHARE = 0.7f;
    private static Pulse shake = NONE;
    private static Pulse punch = NONE;
    private static Pulse flash = NONE;
    private static long ticks;
    private static float partial;

    private TechniqueImpactFeel() {
        // 只保存正在衰减的两段脉冲。
    }

    static void hit(HitFeel hit, TechniqueFeelSettings settings) {
        // 格斗特效只给出招的本机玩家：别人出招时，挨打的、旁观的都没有。擦到的一下不动镜头。
        var client = Minecraft.getInstance();
        if (client.player == null || hit.getTier() == HitTier.HIT_TIER_UNSPECIFIED
                || !FightVfxClient.shows(hit.getAttackerEntityId())) {
            return;
        }
        int local = client.player.getId();
        boolean dealt = hit.getAttackerEntityId() == local;
        boolean taken = hit.getTargetEntityId() == local;
        Vec3 eye = client.player.getEyePosition();
        double distance = eye.distanceTo(new Vec3(hit.getX(), hit.getY(), hit.getZ()));
        var impact = new Impact(hit.getTier(), dealt, taken, distance, hit.getFeel());
        IMPACT.invoker().impact(impact);
        int tier = hit.getTier().getNumber() - 1;
        float shakeScale = positiveOrOne(hit.getFeel().getShakeStrength());
        float punchRatio = positiveOrDefault(hit.getFeel().getViewPunchRatio(), PUNCH_RATIO[tier]);
        if (settings.cameraShake()) {
            shake(SHAKE_DEGREES[tier] * shakeScale, SHAKE_MILLIS[tier]);
        }
        if (settings.viewPunch()) {
            punch(-punchRatio, PUNCH_MILLIS);
        }
        if (settings.flash() && hit.getTier().getNumber() >= HitTier.HEAVY.getNumber()) {
            flash(FLASH_STRENGTH, FLASH_MILLIS);
        }
    }

    static void tick() {
        // 世界正常走一刻才计一刻；冻结和暂停时脉冲停在原处。
        ticks++;
    }

    static double clock(float partialTick) {
        partial = partialTick;
        return (ticks + partialTick) * MILLIS_PER_TICK;
    }

    /** 让本人镜头摆一下：degrees 是最大摆幅，随时间按平方衰减。弱于正在进行的那一段时不打断它。 */
    public static void shake(float degrees, long millis) {
        double now = clock(partial);
        if (degrees > 0 && millis > 0 && degrees >= remaining(shake, now)) {
            shake = new Pulse(now, millis, degrees);
        }
    }

    /** 让本人视角缩放一下：ratio 为负是收窄、为正是拉宽，随后弹回。 */
    public static void punch(float ratio, long millis) {
        double now = clock(partial);
        if (ratio != 0 && millis > 0 && Math.abs(ratio) >= Math.abs(remaining(punch, now))) {
            punch = new Pulse(now, millis, ratio);
        }
    }

    public static float yawOffset(float partialTick) {
        double now = clock(partialTick);
        return (float) (remaining(shake, now) * wave(shake, now, YAW_HERTZ, 0));
    }

    public static float pitchOffset(float partialTick) {
        double now = clock(partialTick);
        return (float) (remaining(shake, now) * PITCH_SHARE * wave(shake, now, PITCH_HERTZ, PITCH_PHASE));
    }

    public static float fovScale(float partialTick) {
        return 1 + remaining(punch, clock(partialTick));
    }

    public static float flashAlpha(float partialTick) {
        return remaining(flash, clock(partialTick));
    }

    public static void flash(float strength, long millis) {
        double now = clock(partial);
        if (strength > 0 && millis > 0 && strength >= remaining(flash, now)) {
            flash = new Pulse(now, millis, strength);
        }
    }

    static float remaining(Pulse pulse, double nowMillis) {
        // 强度按剩余时间的平方回落，到点归零。
        return pulse.strength() * envelope(pulse.millis(), (long) (nowMillis - pulse.startMillis()));
    }

    static float envelope(long totalMillis, long elapsedMillis) {
        if (totalMillis <= 0 || elapsedMillis < 0 || elapsedMillis >= totalMillis) {
            return 0;
        }
        float left = 1 - (float) elapsedMillis / totalMillis;
        return left * left;
    }

    private static double wave(Pulse pulse, double nowMillis, double hertz, double phase) {
        double seconds = (nowMillis - pulse.startMillis()) / MILLIS_PER_SECOND;
        return Math.sin(2 * Math.PI * hertz * seconds + phase);
    }

    private static float positiveOrOne(float value) {
        return value > 0 ? value : 1;
    }

    private static float positiveOrDefault(float value, float fallback) {
        return value > 0 ? value : fallback;
    }
}
