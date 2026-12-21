package app.pocketcode.kshim.management;

public interface ThreadMXBean {
    void setThreadCpuTimeEnabled(boolean enable);
    long getCurrentThreadCpuTime();
    long getCurrentThreadUserTime();
    ThreadInfo[] dumpAllThreads(boolean lockedMonitors, boolean lockedSynchronizers);
    long[] getAllThreadIds();
    ThreadInfo[] getThreadInfo(long[] ids, int maxDepth);
}
