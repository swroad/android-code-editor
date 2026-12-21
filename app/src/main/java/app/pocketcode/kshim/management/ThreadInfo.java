package app.pocketcode.kshim.management;

public class ThreadInfo {
    public String getThreadName() { return ""; }
    public Thread.State getThreadState() { return Thread.State.RUNNABLE; }
    public StackTraceElement[] getStackTrace() { return new StackTraceElement[0]; }
    public String getLockName() { return null; }
    public long getLockOwnerId() { return -1; }
    public String getLockOwnerName() { return null; }
    public boolean isInNative() { return false; }
    public boolean isSuspended() { return false; }
}
