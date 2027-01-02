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

// Only retry failed entries on the framework's existing inotify descriptor.
// Keep the original mask and mapped path, never retry with the guest input.
jint checkedWatch(JNIEnv *env, int kind, jint fd, jstring target, jint mask, jint wd) {
    int error = 0;
    if (wd < 0 && target) {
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

HOOK_JNI(jint, watchOne, JNIEnv *env, jobject self, jint fd, jstring path, jint mask) {
    jstring target = IO::redirectPath(env, path);
    if (env->ExceptionCheck()) return -1;
    jint wd = orig_watchOne(env, self, fd, target, mask);
    if (env->ExceptionCheck()) return -1;
    return checkedWatch(env, 1, fd, target, mask, wd);
}

HOOK_JNI(void, watchMany, JNIEnv *env, jobject self, jint fd, jobjectArray paths,
         jint mask, jintArray descriptors) {
    if (!paths) return orig_watchMany(env, self, fd, paths, mask, descriptors);
    jsize count = env->GetArrayLength(paths);
    jclass strings = env->FindClass("java/lang/String");
    if (!strings) return;
    jobjectArray mapped = env->NewObjectArray(count, strings, nullptr);
    if (!mapped) return;
    // Resolve the whole batch before registering watches. Keep descriptor order.
    for (jsize i = 0; i < count; ++i) {
        if (env->PushLocalFrame(4) < 0) return;
        auto path = static_cast<jstring>(env->GetObjectArrayElement(paths, i));
        if (!env->ExceptionCheck()) {
            jstring target = IO::redirectPath(env, path);
            if (!env->ExceptionCheck()) env->SetObjectArrayElement(mapped, i, target);
        }
        env->PopLocalFrame(nullptr);
        if (env->ExceptionCheck()) return;
    }
    orig_watchMany(env, self, fd, mapped, mask, descriptors);
    if (env->ExceptionCheck() || !descriptors || env->GetArrayLength(descriptors) != count) return;
    for (jsize i = 0; i < count; ++i) {
        jint wd;
        env->GetIntArrayRegion(descriptors, i, 1, &wd);
        if (env->ExceptionCheck()) return;
        auto target = static_cast<jstring>(env->GetObjectArrayElement(mapped, i));
        if (env->ExceptionCheck()) return;
        jint result = checkedWatch(env, 2, fd, target, mask, wd);
        env->DeleteLocalRef(target);
        if (env->ExceptionCheck()) return;
        if (result != wd) env->SetIntArrayRegion(descriptors, i, 1, &result);
        if (env->ExceptionCheck()) return;
    }
}
}

void IO::installFileHooks(JNIEnv *env) {
    if (!orig_zipOpen)
        JniHook::HookJniFun(env, "java/util/zip/ZipFile", "open", "(Ljava/lang/String;IJZ)J",
                            (void *) new_zipOpen, (void **) &orig_zipOpen, true);
    const char *observer = "android/os/FileObserver$ObserverThread";
    if (!orig_watchMany)
        JniHook::HookJniFun(env, observer, "startWatching", "(I[Ljava/lang/String;I[I)V",
                            (void *) new_watchMany, (void **) &orig_watchMany, false);
    if (!orig_watchOne)
        JniHook::HookJniFun(env, observer, "startWatching", "(ILjava/lang/String;I)I",
                            (void *) new_watchOne, (void **) &orig_watchOne, false);
    BoxCore::watchStatus(env, 0, orig_watchMany != nullptr, orig_watchOne != nullptr);
}
