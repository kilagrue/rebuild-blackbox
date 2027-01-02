#include <cstdint>
#include <cstring>
#include <cassert>
#include "IO.cpp"

// Use a real JVM and the production wrappers, replacing Android's native endpoints.
static int invoked;
static jobjectArray observed;

jstring BoxCore::redirectPathString(JNIEnv *env, jstring path) {
    auto cls = env->FindClass("NativePaths");
    auto map = env->GetStaticMethodID(cls, "map", "(Ljava/lang/String;)Ljava/lang/String;");
    return static_cast<jstring>(env->CallStaticObjectMethod(cls, map, path));
}
jobject BoxCore::redirectPathFile(JNIEnv *, jobject file) { return file; }
void JniHook::HookJniFun(JNIEnv *, const char *, const char *, const char *, void *, void **, bool) {}

extern "C" JNIEXPORT jobjectArray JNICALL Java_NativePaths_watch(JNIEnv *env, jclass cls, jobjectArray paths) {
    orig_watchMany = [](JNIEnv *, jobject, jint, jobjectArray list, jint, jintArray) {
        invoked++;
        observed = list;
    };
    observed = nullptr;
    new_watchMany(env, cls, 1, paths, 2, nullptr);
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
