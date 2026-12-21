package app.pocketcode.kshim.swing;

import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** A single daemon thread stands in for the Swing event dispatch thread. */
public final class SwingUtilities {
    private SwingUtilities() {}

    private static volatile Thread edt;
    private static final ExecutorService EDT = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kotlinc-edt");
        t.setDaemon(true);
        edt = t;
        return t;
    });

    public static boolean isEventDispatchThread() { return Thread.currentThread() == edt; }

    public static void invokeLater(Runnable r) { EDT.execute(r); }

    public static void invokeAndWait(Runnable r) throws InterruptedException, InvocationTargetException {
        if (isEventDispatchThread()) {
            r.run();
            return;
        }
        Future<?> f = EDT.submit(r);
        try {
            f.get();
        } catch (java.util.concurrent.ExecutionException e) {
            throw new InvocationTargetException(e.getCause());
        }
    }
}
