package app.pocketcode.kshim.jmx;

public interface NotificationEmitter {
    void addNotificationListener(NotificationListener listener, NotificationFilter filter, Object handback);
}
