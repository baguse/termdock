#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <pty.h>
#include <signal.h>
#include <stdlib.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>

JNIEXPORT jintArray JNICALL
Java_id_my_baguse_termdock_integrations_localshell_LocalPtyNative_spawnShell(
        JNIEnv *env,
        jobject thiz,
        jstring home_dir,
        jint cols,
        jint rows) {
    const char *home_c = (*env)->GetStringUTFChars(env, home_dir, NULL);

    struct winsize ws;
    ws.ws_col = (unsigned short) (cols > 0 ? cols : 80);
    ws.ws_row = (unsigned short) (rows > 0 ? rows : 24);
    ws.ws_xpixel = 0;
    ws.ws_ypixel = 0;

    int master_fd = -1;
    pid_t pid = forkpty(&master_fd, NULL, NULL, &ws);
    if (pid < 0) {
        (*env)->ReleaseStringUTFChars(env, home_dir, home_c);
        return NULL;
    }

    if (pid == 0) {
        if (home_c != NULL && home_c[0] != '\0') {
            chdir(home_c);
            setenv("HOME", home_c, 1);
        }
        setenv("TERM", "xterm-256color", 1);
        char *const argv[] = {"/system/bin/sh", "-i", NULL};
        execvp(argv[0], argv);
        _exit(127);
    }

    (*env)->ReleaseStringUTFChars(env, home_dir, home_c);

    jint result[2] = {master_fd, (jint) pid};
    jintArray out = (*env)->NewIntArray(env, 2);
    if (out != NULL) {
        (*env)->SetIntArrayRegion(env, out, 0, 2, result);
    }
    return out;
}

JNIEXPORT void JNICALL
Java_id_my_baguse_termdock_integrations_localshell_LocalPtyNative_resizePty(
        JNIEnv *env,
        jobject thiz,
        jint master_fd,
        jint cols,
        jint rows) {
    if (master_fd < 0) return;
    struct winsize ws;
    ws.ws_col = (unsigned short) (cols > 0 ? cols : 80);
    ws.ws_row = (unsigned short) (rows > 0 ? rows : 24);
    ws.ws_xpixel = 0;
    ws.ws_ypixel = 0;
    ioctl(master_fd, TIOCSWINSZ, &ws);
}

JNIEXPORT void JNICALL
Java_id_my_baguse_termdock_integrations_localshell_LocalPtyNative_closePty(
        JNIEnv *env,
        jobject thiz,
        jint master_fd,
        jint pid) {
    if (master_fd >= 0) {
        close(master_fd);
    }
    if (pid > 0) {
        kill(pid, SIGHUP);
        waitpid(pid, NULL, WNOHANG);
    }
}
