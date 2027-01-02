#pragma once
#include <jni.h>

class IO {
public:
    static void installFileHooks(JNIEnv *env);
    static jstring redirectPath(JNIEnv *env, jstring path);
    static jobject redirectPath(JNIEnv *env, jobject path);
};
