#include <jni.h>

extern "C" JNIEXPORT jstring JNICALL
Java_com_waizusora_terminal_NativeBridge_nativeVersion(JNIEnv* env, jobject) {
    return env->NewStringUTF("terminal-native-scaffold/0.1.0");
}
