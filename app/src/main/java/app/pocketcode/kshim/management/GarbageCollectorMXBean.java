package app.pocketcode.kshim.management;

public interface GarbageCollectorMXBean {
    String getName();
    long getCollectionCount();
    long getCollectionTime();
}
