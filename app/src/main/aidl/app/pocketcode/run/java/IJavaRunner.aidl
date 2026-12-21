package app.pocketcode.run.java;

import app.pocketcode.run.java.IJavaRunCallback;

interface IJavaRunner {
    int getPid();

    /**
     * Runs mainClass from dexPath with tty as stdin/stdout/stderr. Returns immediately.
     * appClasses: the program may use the app's own libraries (Kotlin programs use its kotlin-stdlib).
     */
    void run(in ParcelFileDescriptor tty, String dexPath, String mainClass, in String[] args, String workDir,
             boolean appClasses, IJavaRunCallback callback);
}
