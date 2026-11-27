package app.pocketcode.run.java;

import app.pocketcode.run.java.IJavaRunCallback;

interface IJavaRunner {
    int getPid();

    /** Runs mainClass from dexPath with tty as stdin/stdout/stderr. Returns immediately. */
    void run(in ParcelFileDescriptor tty, String dexPath, String mainClass, in String[] args, String workDir,
             IJavaRunCallback callback);
}
