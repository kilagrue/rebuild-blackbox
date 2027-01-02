#include <cstdint>
#include <cstring>
#include <cassert>
#include "IO.cpp"

// Use a real JVM and the production wrappers, replacing Android's native endpoints.
static int invoked;


jstring BoxCore::redirectPathString(JNIEnv *env, jstring path) {
    auto cls = env->FindClass("NativePaths");
    auto map = env->GetStaticMethodID(cls, "map", "(Ljava/lang/String;)Ljava/lang/String;");
    return static_cast<jstring>(env->CallStaticObjectMethod(cls, map, path));
}
jobject BoxCore::redirectPathFile(JNIEnv *, jobject file) { return file; }
void JniHook::HookJniFun(JNIEnv *, const char *, const char *, const char *, void *, void **, bool) {}

extern "C" JNIEXPORT jobjectArray JNICALL Java_NativePaths_watch(JNIEnv *env, jclass cls, jobjectArray paths) {
    auto observed = mapWatchPaths(env, paths);
    if (observed) invoked++;
    return observed;
}
extern "C" JNIEXPORT jlong JNICALL Java_NativePaths_zip(JNIEnv *env, jclass cls, jstring path) {
    orig_zipOpen = [](JNIEnv *e, jclass, jstring name, jint mode, jlong time, jboolean mmap) -> jlong {
        invoked++;
        auto str = e->GetStringUTFChars(name, nullptr);
        assert(!strcmp(str, "/disk/test.zip") && mode == 7 && time == 123 && mmap);
        e->ReleaseStringUTFChars(name, str);
        return 42;
    };
    return new_zipOpen(env, cls, path, 7, 123, JNI_TRUE);
}
extern "C" JNIEXPORT jint JNICALL Java_NativePaths_calls(JNIEnv *, jclass) { return invoked; }

#include <fcntl.h>
#include <unistd.h>
#include <cstdlib>
#include <string>
static jint lastError;
void BoxCore::watchStatus(JNIEnv *, jint kind, jint wd, jint error) {
    if (kind == 0) assert(wd == 1 && error == 0);
    lastError = error;
}

extern "C" JNIEXPORT void JNICALL Java_NativePaths_kernelWatch(JNIEnv *env, jclass cls) {
    char dir[] = "/tmp/bb-watch-XXXXXX";
    assert(mkdtemp(dir));
    int fd = inotify_init1(IN_NONBLOCK | IN_CLOEXEC);
    assert(fd >= 0);
    auto strings = env->FindClass("java/lang/String");
    auto paths = env->NewObjectArray(2, strings, env->NewStringUTF(dir));
    auto descriptors = env->NewIntArray(2);
    jint initial[] = {99, -1};
    env->SetObjectArrayElement(paths, 0, env->NewStringUTF((std::string(dir) + "/absent").c_str()));
    env->SetIntArrayRegion(descriptors, 0, 2, initial);
    // Both entries must be overwritten in order, including failed watches.
    new_watchMany(env, cls, fd, paths, IN_CREATE | IN_DELETE, descriptors);
    assert(!env->ExceptionCheck());
    jint result[2];
    env->GetIntArrayRegion(descriptors, 0, 2, result);
    assert(result[0] == -1 && result[1] >= 0 && lastError == 0);
    std::string path = std::string(dir) + "/监听-test";
    int file = open(path.c_str(), O_CREAT | O_EXCL | O_WRONLY, 0600);
    assert(file >= 0);
    close(file);
    assert(unlink(path.c_str()) == 0);
    alignas(inotify_event) char events[4096];
    ssize_t n = read(fd, events, sizeof(events));
    int seen = 0;
    for (ssize_t i = 0; i < n;) {
        auto ev = reinterpret_cast<inotify_event *>(events + i);
        assert(ev->wd == result[1] && !strcmp(ev->name, "监听-test"));
        seen |= ev->mask;
        i += sizeof(*ev) + ev->len;
    }
    assert(seen == (IN_CREATE | IN_DELETE));
    assert(rmdir(dir) == 0);
    assert(checkedWatch(env, 1, fd, env->NewStringUTF(dir), IN_CREATE) == -1);
    assert(lastError == ENOENT);
    close(fd);
}

extern "C" JNIEXPORT jint JNICALL Java_NativePaths_install(JNIEnv *env, jclass) {
    IO::installFileHooks(env);
    return inotify_init1(IN_CLOEXEC | IN_NONBLOCK);
}
extern "C" JNIEXPORT void JNICALL Java_NativePaths_close(JNIEnv *, jclass, jint fd) {
    close(fd);
}
