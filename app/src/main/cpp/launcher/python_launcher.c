/*
 * Minimal `python3` executable for Android.
 *
 * The app passes PYTHONHOME (where the standard library was unpacked) and
 * LD_LIBRARY_PATH (nativeLibraryDir, which holds libpython3.x.so).
 */
#include <Python.h>

int main(int argc, char **argv) {
    return Py_BytesMain(argc, argv);
}
