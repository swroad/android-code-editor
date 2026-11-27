package app.pocketcode.run.java;

oneway interface IJavaRunCallback {
    /** The program finished. code is Integer.MIN_VALUE if it called System.exit(). */
    void onExit(int code);
}
