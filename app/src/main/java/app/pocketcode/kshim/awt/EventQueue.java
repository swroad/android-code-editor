package app.pocketcode.kshim.awt;

import app.pocketcode.kshim.swing.SwingUtilities;

/** There is no AWT event thread; SwingUtilities runs "UI" work on one background thread instead. */
public class EventQueue {
    public static boolean isDispatchThread() { return SwingUtilities.isEventDispatchThread(); }
    public AWTEvent getNextEvent() { return null; }
    public AWTEvent peekEvent() { return null; }
}
