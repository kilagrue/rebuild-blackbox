#include "IO.h"
#include <sys/inotify.h>
#include <cerrno>
#include "BoxCore.h"
#include "JniHook/JniHook.h"

// Use the same user-scoped rules as Java, including backing path validation.
jstring IO::redirectPath(JNIEnv *env, jstring path) {
    return path ? BoxCore::redirectPathString(env, path) : nullptr;
}

jobject IO::redirectPath(JNIEnv *env, jobject path) {
    return path ? BoxCore::redirectPathFile(env, path) : nullptr;
}

namespace {
HOOK_JNI(jlong, zipOpen, JNIEnv *env, jclass cls, jstring path, jint mode,
         jlong modified, jboolean mmap) {
    jstring target = IO::redirectPath(env, path);
    if (env->ExceptionCheck()) return 0;
    return orig_zipOpen(env, cls, target, mode, modified, mmap);
}

// The framework owns the descriptor, callback thread and watch-to-observer map.
// Supply only the watch numbers for the validated paths.
jint checkedWatch(JNIEnv *env, int kind, jint fd, jstring target, jint mask) {
    jint wd = -1;
    int error = 0;
    if (target) {
        const char *path = env->GetStringUTFChars(target, nullptr);
        if (!path) return wd;
        do {
            wd = inotify_add_watch(fd, path, mask);
        } while (wd < 0 && errno == EINTR);
        if (wd < 0) error = errno;
        env->ReleaseStringUTFChars(target, path);
    }
    BoxCore::watchStatus(env, kind, wd, error);
    return wd;
}

jint JNICALL new_watchOne(JNIEnv *env, jobject, jint fd, jstring path, jint mask) {
    jstring target = IO::redirectPath(env, path);
    if (env->ExceptionCheck()) return -1;
    return checkedWatch(env, 1, fd, target, mask);
}

jobjectArray mapWatchPaths(JNIEnv *env, jobjectArray paths) {
    jsize count = env->GetArrayLength(paths);
    jclass strings = env->FindClass("java/lang/String");
    if (!strings) return nullptr;
    jobjectArray mapped = env->NewObjectArray(count, strings, nullptr);
    if (!mapped) return nullptr;
    // Resolve the whole batch before registering watches. Keep descriptor order.
    for (jsize i = 0; i < count; ++i) {
        if (env->PushLocalFrame(4) < 0) return nullptr;
        auto path = static_cast<jstring>(env->GetObjectArrayElement(paths, i));
        if (!env->ExceptionCheck()) {
            jstring target = IO::redirectPath(env, path);
            if (!env->ExceptionCheck()) env->SetObjectArrayElement(mapped, i, target);
        }
        env->PopLocalFrame(nullptr);
        if (env->ExceptionCheck()) return nullptr;
    }
    return mapped;
}

void JNICALL new_watchMany(JNIEnv *env, jobject, jint fd, jobjectArray paths,
                           jint mask, jintArray descriptors) {
    if (!paths || !descriptors) return;
    jsize count = env->GetArrayLength(paths);
    if (env->GetArrayLength(descriptors) != count) {
        jclass error = env->FindClass("java/lang/IllegalArgumentException");
        if (error) env->ThrowNew(error, "Mismatched FileObserver descriptor count");
        return;
    }
    jobjectArray mapped = mapWatchPaths(env, paths);
    if (!mapped) return;
    for (jsize i = 0; i < count; ++i) {
        auto target = static_cast<jstring>(env->GetObjectArrayElement(mapped, i));
        if (env->ExceptionCheck()) return;
        jint result = checkedWatch(env, 2, fd, target, mask);
        env->DeleteLocalRef(target);
        if (env->ExceptionCheck()) return;
        env->SetIntArrayRegion(descriptors, i, 1, &result);
        if (env->ExceptionCheck()) return;
    }
}
}

void IO::installFileHooks(JNIEnv *env) {
    if (!orig_zipOpen)
        JniHook::HookJniFun(env, "java/util/zip/ZipFile", "open", "(Ljava/lang/String;IJZ)J",
                            (void *) new_zipOpen, (void **) &orig_zipOpen, true);
    // Unlike ZipFile, startWatching only wraps inotify_add_watch. Register
    // directly instead of inferring the previous native pointer from ART layout.
    jclass observer = env->FindClass("android/os/FileObserver$ObserverThread");
    if (!observer) {
        env->ExceptionClear();
        BoxCore::watchStatus(env, 0, -1, -1);
        return;
    }
    auto bind = [&](const char *signature, void *entry) -> int {
        if (!env->GetMethodID(observer, "startWatching", signature)) {
            env->ExceptionClear();
            return 0;
        }
        JNINativeMethod method = {const_cast<char *>("startWatching"),
                                  const_cast<char *>(signature), entry};
        if (env->RegisterNatives(observer, &method, 1) != JNI_OK) {
            if (env->ExceptionCheck()) env->ExceptionClear();
            return -2;
        }
        return 1;
    };
    int batch = bind("(I[Ljava/lang/String;I[I)V", (void *) new_watchMany);
    int single = bind("(ILjava/lang/String;I)I", (void *) new_watchOne);
    env->DeleteLocalRef(observer);
    BoxCore::watchStatus(env, 0, batch, single);
}
