package app.pocketcode.run

/** JNI helpers implemented in src/main/cpp/jni/pocket_jni.c. */
object Pty {
    init {
        System.loadLibrary("pocketcode")
    }

    /** Returns {masterFd, slaveFd}. */
    @JvmStatic
    external fun openPty(rows: Int, cols: Int): IntArray

    @JvmStatic
    external fun close(fd: Int)

    /** Changes the current directory of this process. Returns 0 or an errno value. */
    @JvmStatic
    external fun chdir(path: String): Int
}
