/*
 * Small JNI helpers for Pocket Code.
 *
 * openPty() creates a pseudo-terminal pair. The master side is driven by the
 * terminal view in the UI process; the slave side is handed to a runner
 * process (for example the Java runner) which uses it as stdin/stdout/stderr.
 */
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <termios.h>
#include <unistd.h>

static void throw_io(JNIEnv *env, const char *what) {
    char msg[256];
    snprintf(msg, sizeof msg, "%s: %s", what, strerror(errno));
    jclass cls = (*env)->FindClass(env, "java/io/IOException");
    if (cls) (*env)->ThrowNew(env, cls, msg);
}

JNIEXPORT jintArray JNICALL
Java_app_pocketcode_run_Pty_openPty(JNIEnv *env, jclass clazz, jint rows, jint cols) {
    (void) clazz;
    int master = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (master < 0) { throw_io(env, "open /dev/ptmx"); return NULL; }
    if (grantpt(master) != 0 || unlockpt(master) != 0) {
        throw_io(env, "grantpt/unlockpt"); close(master); return NULL;
    }
    char name[64];
    if (ptsname_r(master, name, sizeof name) != 0) {
        throw_io(env, "ptsname_r"); close(master); return NULL;
    }
    int slave = open(name, O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (slave < 0) { throw_io(env, "open pty slave"); close(master); return NULL; }

    struct termios tio;
    if (tcgetattr(slave, &tio) == 0) {
        tio.c_iflag |= IUTF8;
        tio.c_iflag &= ~(IXON | IXOFF);
        tcsetattr(slave, TCSANOW, &tio);
    }
    struct winsize ws = {.ws_row = (unsigned short) rows, .ws_col = (unsigned short) cols};
    ioctl(master, TIOCSWINSZ, &ws);

    jintArray result = (*env)->NewIntArray(env, 2);
    if (!result) { close(master); close(slave); return NULL; }
    jint fds[2] = {master, slave};
    (*env)->SetIntArrayRegion(env, result, 0, 2, fds);
    return result;
}

JNIEXPORT void JNICALL
Java_app_pocketcode_run_Pty_close(JNIEnv *env, jclass clazz, jint fd) {
    (void) env; (void) clazz;
    if (fd >= 0) close(fd);
}

JNIEXPORT jint JNICALL
Java_app_pocketcode_run_Pty_chdir(JNIEnv *env, jclass clazz, jstring path) {
    (void) clazz;
    const char *p = (*env)->GetStringUTFChars(env, path, NULL);
    if (!p) return -1;
    int rc = chdir(p);
    (*env)->ReleaseStringUTFChars(env, path, p);
    return rc == 0 ? 0 : errno;
}
