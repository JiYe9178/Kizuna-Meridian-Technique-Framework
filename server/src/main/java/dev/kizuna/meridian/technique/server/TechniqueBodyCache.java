package dev.kizuna.meridian.technique.server;

import dev.kizuna.meridian.core.BodySnapshot;
import dev.kizuna.meridian.protocol.BodyProtobuf;
import dev.kizuna.meridian.protocol.pb.BodyMessages;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 宿主按身体版本缓存交给功法库的快照：同一具身体、同一 revision 只转一次协议消息，之后直接给缓存。
 * 一份缓存只对应宿主里的一具身体（一个 Store 里的一个身体 ID）；身体对象换了（读档、换 Store）就换一份缓存。
 * 正确性靠 Framework 的约定：身体每提交一次 revision 加一，Store 换上一份新的不可变快照。
 * 命中时还核对一次快照对象：版本没变、对象却换了，说明有一处写身体没推进版本；
 * 这时照样换成当前身体（不给旧数据），并记一次违约，供测试断言。
 */
public final class TechniqueBodyCache {
    private static final System.Logger LOG = System.getLogger(TechniqueBodyCache.class.getName());
    private static final AtomicLong VIOLATIONS = new AtomicLong();

    private BodySnapshot body;
    private BodyMessages.BodySnapshot message;

    /** 当前身体的快照：版本没变时是上次缓存的同一份。 */
    public BodySnapshot body(BodySnapshot current) {
        // 先按版本刷新，再交出与协议消息成对的那份快照。
        refresh(current);
        return body;
    }

    /** 当前身体的协议消息：版本没变时不再转换。 */
    public BodyMessages.BodySnapshot message(BodySnapshot current) {
        // 与 body(current) 共用同一次刷新，两者总是同一版本。
        refresh(current);
        return message;
    }

    /** 实体卸载、换维度、死亡、重生等换身体的时刻由宿主调用；下一次读取重新转换。 */
    public void clear() {
        // 只丢引用，不影响 Store 里的权威身体。
        body = null;
        message = null;
    }

    /** 进程内累计的「改了身体却没推进版本」次数；只给测试和诊断读。 */
    public static long violations() {
        // 计数只增不减，测试比较前后差值。
        return VIOLATIONS.get();
    }

    private void refresh(BodySnapshot current) {
        // 身体 ID 和 revision 都相同才算命中；命中但对象换了、内容也变了按违约处理，仍换成当前身体。
        Objects.requireNonNull(current);
        if (body != null && body.id().equals(current.id()) && body.revision() == current.revision()) {
            if (body == current) {
                return;
            }
            if (body.equals(current)) {
                body = current;
                return;
            }
            VIOLATIONS.incrementAndGet();
            LOG.log(System.Logger.Level.ERROR, "身体改了但 revision 没变，已丢弃旧缓存 body={0} revision={1}",
                    current.id().value(), current.revision());
        }
        message = BodyProtobuf.toMessage(current);
        body = current;
    }
}
