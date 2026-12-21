package app.pocketcode.kshim.awt;

public class Toolkit {
    private static final Toolkit INSTANCE = new Toolkit();
    private final EventQueue queue = new EventQueue();
    public static Toolkit getDefaultToolkit() { return INSTANCE; }
    public EventQueue getSystemEventQueue() { return queue; }
}
