//
// Created by Milk on 4/9/21.
//

#include "BoxCore.h"
#include "Log.h"
#include "IO.h"
#include <jni.h>
#include <JniHook/JniHook.h>
#include <Hook/VMClassLoaderHook.h>
#include <Hook/UnixFileSystemHook.h>
#include <Hook/BinderHook.h>
#include <Hook/RuntimeHook.h>
#include "Utils/HexDump.h"

struct {
    JavaVM *vm;
    jclass NativeCoreClass;
    jmethodID getCallingUidId;
    jmethodID logicalPath;
    jmethodID watchStatus;
    jmethodID databasePath;
    jmethodID redirectPathString;
    jmethodID redirectPathFile;
    jmethodID loadEmptyDex;
    jmethodID loadEmptyDexL;
    int api_level;
} VMEnv;


JNIEnv *getEnv() {
    JNIEnv *env;
    VMEnv.vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6);
    return env;
}

JNIEnv *ensureEnvCreated() {
    JNIEnv *env = getEnv();
    if (env == NULL) {
        VMEnv.vm->AttachCurrentThread(&env, NULL);
    }
    return env;
}

int BoxCore::getCallingUid(JNIEnv *env, int orig) {
    env = ensureEnvCreated();
    return env->CallStaticIntMethod(VMEnv.NativeCoreClass, VMEnv.getCallingUidId, orig);
}

jstring BoxCore::logicalPath(JNIEnv *env, jstring path) {
    return (jstring) env->CallStaticObjectMethod(VMEnv.NativeCoreClass, VMEnv.logicalPath, path);
}

jstring BoxCore::redirectPathString(JNIEnv *env, jstring path) {
    env = ensureEnvCreated();
    return (jstring) env->CallStaticObjectMethod(VMEnv.NativeCoreClass, VMEnv.redirectPathString, path);
}

jobject BoxCore::redirectPathFile(JNIEnv *env, jobject path) {
    env = ensureEnvCreated();
    return env->CallStaticObjectMethod(VMEnv.NativeCoreClass, VMEnv.redirectPathFile, path);
}

jlongArray BoxCore::loadEmptyDex(JNIEnv *env) {
    env = ensureEnvCreated();
    return (jlongArray) env->CallStaticObjectMethod(VMEnv.NativeCoreClass, VMEnv.loadEmptyDex);
}

void BoxCore::watchStatus(JNIEnv *env, jint kind, jint wd, jint error) {
    env->CallStaticVoidMethod(VMEnv.NativeCoreClass, VMEnv.watchStatus, kind, wd, error);
}

int BoxCore::getApiLevel() {
    return VMEnv.api_level;
}

JavaVM *BoxCore::getJavaVM() {
    return VMEnv.vm;
}

// Android framework SQLite opens the file directly, outside java.io.File.
// Keep the original label and flags. SQLite derives journal/WAL names from the resolved path.
HOOK_JNI(jlong, sqliteOpen, JNIEnv *env, jclass clazz, jstring path, jint flags,
         jstring label, jboolean trace, jboolean profile, jint slotSize, jint slotCount) {
    auto target = (jstring) env->CallStaticObjectMethod(VMEnv.NativeCoreClass,
                                                        VMEnv.databasePath, path, flags);
    if (env->ExceptionCheck()) return 0;
    return orig_sqliteOpen(env, clazz, target, flags, label, trace, profile, slotSize, slotCount);
}

void nativeHook(JNIEnv *env) {
    BaseHook::init(env);
    UnixFileSystemHook::init(env);
    IO::installFileHooks(env);
    if (VMEnv.api_level >= 27 && !orig_sqliteOpen) {
        JniHook::HookJniFun(env, "android/database/sqlite/SQLiteConnection", "nativeOpen",
                            "(Ljava/lang/String;ILjava/lang/String;ZZII)J",
                            (void *) new_sqliteOpen, (void **) &orig_sqliteOpen, true);
    }
    VMClassLoaderHook::init(env);
//    RuntimeHook::init(env);
    BinderHook::init(env);
}

void hideXposed(JNIEnv *env, jclass clazz) {
    ALOGD("set hideXposed");
    VMClassLoaderHook::hideXposed();
}

void init(JNIEnv *env, jobject clazz, jint api_level) {
    ALOGD("NativeCore init.");
    VMEnv.api_level = api_level;
    VMEnv.NativeCoreClass = (jclass) env->NewGlobalRef(env->FindClass(VMCORE_CLASS));
    VMEnv.watchStatus = env->GetStaticMethodID(VMEnv.NativeCoreClass, "watchStatus", "(III)V");
    VMEnv.getCallingUidId = env->GetStaticMethodID(VMEnv.NativeCoreClass, "getCallingUid", "(I)I");
    VMEnv.databasePath = env->GetStaticMethodID(VMEnv.NativeCoreClass, "databasePath",
                                                  "(Ljava/lang/String;I)Ljava/lang/String;");
    VMEnv.logicalPath = env->GetStaticMethodID(VMEnv.NativeCoreClass, "logicalPath",
                                                "(Ljava/lang/String;)Ljava/lang/String;");
    VMEnv.redirectPathString = env->GetStaticMethodID(VMEnv.NativeCoreClass, "redirectPath",
                                                      "(Ljava/lang/String;)Ljava/lang/String;");
    VMEnv.redirectPathFile = env->GetStaticMethodID(VMEnv.NativeCoreClass, "redirectPath",
                                                    "(Ljava/io/File;)Ljava/io/File;");
    VMEnv.loadEmptyDex = env->GetStaticMethodID(VMEnv.NativeCoreClass, "loadEmptyDex",
                                                "()[J");

    JniHook::InitJniHook(env, api_level);
}


void enableIO(JNIEnv *env, jclass clazz) {
    nativeHook(env);
}

jint mapLibcFiles(JNIEnv *, jclass, jobjectArray);
static JNINativeMethod gMethods[] = {
        {"mapLibcFiles", "([Ljava/lang/String;)I", (void *) mapLibcFiles},
        {"hideXposed", "()V",                                     (void *) hideXposed},
        {"enableIO",   "()V",                                     (void *) enableIO},
        {"init",       "(I)V",                                    (void *) init},
};

int registerNativeMethods(JNIEnv *env, const char *className,
                          JNINativeMethod *gMethods, int numMethods) {
    jclass clazz;
    clazz = env->FindClass(className);
    if (clazz == nullptr) {
        return JNI_FALSE;
    }
    if (env->RegisterNatives(clazz, gMethods, numMethods) < 0) {
        return JNI_FALSE;
    }
    return JNI_TRUE;
}

int registerNatives(JNIEnv *env) {
    if (!registerNativeMethods(env, VMCORE_CLASS, gMethods,
                               sizeof(gMethods) / sizeof(gMethods[0])))
        return JNI_FALSE;
    return JNI_TRUE;
}

void registerMethod(JNIEnv *jenv) {
    registerNatives(jenv);
}

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    JNIEnv *env;
    VMEnv.vm = vm;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_EVERSION;
    }
    registerMethod(env);
    return JNI_VERSION_1_6;
}