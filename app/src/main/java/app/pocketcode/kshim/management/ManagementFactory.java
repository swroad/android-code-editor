package app.pocketcode.kshim.management;

import java.util.Collections;
import java.util.List;

/** java.lang.management.ManagementFactory: thread CPU time is real, the rest is empty. */
public final class ManagementFactory {
    private ManagementFactory() {}

    private static final ThreadMXBean THREADS = new ThreadMXBean() {
        @Override public void setThreadCpuTimeEnabled(boolean enable) {}
        @Override public long getCurrentThreadCpuTime() { return android.os.Debug.threadCpuTimeNanos(); }
        @Override public long getCurrentThreadUserTime() { return android.os.Debug.threadCpuTimeNanos(); }
        @Override public ThreadInfo[] dumpAllThreads(boolean lockedMonitors, boolean lockedSynchronizers) { return new ThreadInfo[0]; }
        @Override public long[] getAllThreadIds() { return new long[0]; }
        @Override public ThreadInfo[] getThreadInfo(long[] ids, int maxDepth) { return new ThreadInfo[ids.length]; }
    };

    private static final MemoryMXBean MEMORY = new MemoryMXBean() {
        @Override
        public void addNotificationListener(app.pocketcode.kshim.jmx.NotificationListener listener,
                                            app.pocketcode.kshim.jmx.NotificationFilter filter, Object handback) {}
    };

    public static ThreadMXBean getThreadMXBean() { return THREADS; }
    public static CompilationMXBean getCompilationMXBean() { return null; }
    public static List<GarbageCollectorMXBean> getGarbageCollectorMXBeans() { return Collections.emptyList(); }
    public static MemoryMXBean getMemoryMXBean() { return MEMORY; }
    public static List<MemoryPoolMXBean> getMemoryPoolMXBeans() { return Collections.emptyList(); }
}
