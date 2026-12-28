#include <jni.h>

JNIEXPORT jint JNICALL
Java_com_termux_terminal_JNI_createSubprocess(
    JNIEnv *env,
    jclass clazz,
    jstring cmd,
    jstring cwd,
    jobjectArray args,
    jobjectArray envVars,
    jintArray processIdArray,
    jint rows,
    jint columns,
    jint cellWidth,
    jint cellHeight
) {
    (void) env;
    (void) clazz;
    (void) cmd;
    (void) cwd;
    (void) args;
    (void) envVars;
    (void) processIdArray;
    (void) rows;
    (void) columns;
    (void) cellWidth;
    (void) cellHeight;
    return -1;
}

JNIEXPORT void JNICALL
Java_com_termux_terminal_JNI_setPtyWindowSize(
    JNIEnv *env,
    jclass clazz,
    jint fd,
    jint rows,
    jint cols,
    jint cellWidth,
    jint cellHeight
) {
    (void) env;
    (void) clazz;
    (void) fd;
    (void) rows;
    (void) cols;
    (void) cellWidth;
    (void) cellHeight;
}

JNIEXPORT jint JNICALL
Java_com_termux_terminal_JNI_waitFor(JNIEnv *env, jclass clazz, jint pid) {
    (void) env;
    (void) clazz;
    (void) pid;
    return 0;
}

JNIEXPORT void JNICALL
Java_com_termux_terminal_JNI_close(JNIEnv *env, jclass clazz, jint fd) {
    (void) env;
    (void) clazz;
    (void) fd;
}
