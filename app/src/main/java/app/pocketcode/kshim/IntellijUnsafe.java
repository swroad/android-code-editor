package app.pocketcode.kshim;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Replaces IntelliJ's com.intellij.util.containers.Unsafe in the Kotlin compiler (same static
 * methods). IntelliJ looks up sun.misc.Unsafe methods Android does not have (getAndAddInt,
 * copyMemory with objects) and fails in its static initializer; here those are built from the
 * methods Android does have.
 */
public final class IntellijUnsafe {
    private IntellijUnsafe() {}

    private static final MethodHandle putObjectVolatile;
    private static final MethodHandle getObjectVolatile;
    private static final MethodHandle compareAndSwapObject;
    private static final MethodHandle compareAndSwapInt;
    private static final MethodHandle compareAndSwapLong;
    private static final MethodHandle getIntVolatile;
    private static final MethodHandle objectFieldOffset;
    private static final MethodHandle arrayIndexScale;
    private static final MethodHandle arrayBaseOffset;
    private static final MethodHandle getByte;
    private static final MethodHandle putByte;

    static {
        try {
            Class<?> c = Class.forName("sun.misc.Unsafe");
            Field f = c.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Object u = f.get(null);
            putObjectVolatile = find(c, u, "putObjectVolatile", Object.class, long.class, Object.class);
            getObjectVolatile = find(c, u, "getObjectVolatile", Object.class, long.class);
            compareAndSwapObject = find(c, u, "compareAndSwapObject", Object.class, long.class, Object.class, Object.class);
            compareAndSwapInt = find(c, u, "compareAndSwapInt", Object.class, long.class, int.class, int.class);
            compareAndSwapLong = find(c, u, "compareAndSwapLong", Object.class, long.class, long.class, long.class);
            getIntVolatile = find(c, u, "getIntVolatile", Object.class, long.class);
            objectFieldOffset = find(c, u, "objectFieldOffset", Field.class);
            arrayIndexScale = find(c, u, "arrayIndexScale", Class.class);
            arrayBaseOffset = find(c, u, "arrayBaseOffset", Class.class);
            getByte = findOptional(c, u, "getByte", Object.class, long.class);
            putByte = findOptional(c, u, "putByte", Object.class, long.class, byte.class);
        } catch (Exception e) {
            throw new Error(e);
        }
    }

    private static MethodHandle find(Class<?> c, Object u, String name, Class<?>... params) throws Exception {
        Method m = c.getMethod(name, params);
        return MethodHandles.lookup().unreflect(m).bindTo(u);
    }

    private static MethodHandle findOptional(Class<?> c, Object u, String name, Class<?>... params) {
        try {
            return find(c, u, name, params);
        } catch (Exception e) {
            return null;
        }
    }

    private static RuntimeException fail(Throwable t) {
        if (t instanceof RuntimeException) return (RuntimeException) t;
        if (t instanceof Error) throw (Error) t;
        return new RuntimeException(t);
    }

    public static boolean compareAndSwapInt(Object o, long offset, int expected, int value) {
        try {
            return (boolean) compareAndSwapInt.invokeExact(o, offset, expected, value);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static boolean compareAndSwapLong(Object o, long offset, long expected, long value) {
        try {
            return (boolean) compareAndSwapLong.invokeExact(o, offset, expected, value);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static int getAndAddInt(Object o, long offset, int delta) {
        try {
            int v;
            do {
                v = (int) getIntVolatile.invokeExact(o, offset);
            } while (!(boolean) compareAndSwapInt.invokeExact(o, offset, v, v + delta));
            return v;
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static Object getObjectVolatile(Object o, long offset) {
        try {
            return (Object) getObjectVolatile.invokeExact(o, offset);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static boolean compareAndSwapObject(Object o, long offset, Object expected, Object value) {
        try {
            return (boolean) compareAndSwapObject.invokeExact(o, offset, expected, value);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static void putObjectVolatile(Object o, long offset, Object value) {
        try {
            putObjectVolatile.invokeExact(o, offset, value);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static long objectFieldOffset(Field f) {
        try {
            return (long) objectFieldOffset.invokeExact(f);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static int arrayIndexScale(Class<?> c) {
        try {
            return (int) arrayIndexScale.invokeExact(c);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    public static int arrayBaseOffset(Class<?> c) {
        try {
            return (int) arrayBaseOffset.invokeExact(c);
        } catch (Throwable t) {
            throw fail(t);
        }
    }

    /** Byte by byte; Android's Unsafe can only copy between raw addresses. */
    public static void copyMemory(Object src, long srcOffset, Object dst, long dstOffset, long bytes) {
        if (getByte == null || putByte == null) throw new UnsupportedOperationException("copyMemory");
        try {
            for (long i = 0; i < bytes; i++) {
                byte b = (byte) getByte.invokeExact(src, srcOffset + i);
                putByte.invokeExact(dst, dstOffset + i, b);
            }
        } catch (Throwable t) {
            throw fail(t);
        }
    }
}
