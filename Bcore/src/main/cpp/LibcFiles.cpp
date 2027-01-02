#include "FilesMap.h"
#include <jni.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <stdarg.h>
#include <mutex>

namespace {
FilesMap paths;
std::once_flag once;
int installed = 0;

#define MAP_PATH() char buf[PATH_MAX]; const char *mapped = paths.resolve(path, buf); \
    if (path && !mapped) return -1

// Preserve Bionic's fortified two-argument checks. Only consume a variadic
// mode when the calling convention actually supplies one.
bool hasMode(int flags) {
    return (flags & O_CREAT) || ((flags & O_TMPFILE) == O_TMPFILE);
}

template<int Index> struct Entry {
    static void *original;
    static int open(const char *path, int flags, ...) {
        MAP_PATH();
        auto call = reinterpret_cast<decltype(&open)>(original);
        if (!hasMode(flags)) return call(mapped, flags);
        va_list args;
        va_start(args, flags);
        int mode = va_arg(args, int);
        va_end(args);
        return call(mapped, flags, mode);
    }
    static int at(int fd, const char *path, int flags, ...) {
        MAP_PATH();
        auto call = reinterpret_cast<decltype(&at)>(original);
        if (!hasMode(flags)) return call(fd, mapped, flags);
        va_list args;
        va_start(args, flags);
        int mode = va_arg(args, int);
        va_end(args);
        return call(fd, mapped, flags, mode);
    }
    static int checked(const char *path, int flags) {
        MAP_PATH();
        return reinterpret_cast<decltype(&checked)>(original)(mapped, flags);
    }
    static int checkedAt(int fd, const char *path, int flags) {
        MAP_PATH();
        return reinterpret_cast<decltype(&checkedAt)>(original)(fd, mapped, flags);
    }
};
template<int I> void *Entry<I>::original = nullptr;
}

jint mapLibcFiles(JNIEnv *env, jclass, jobjectArray names) {
    std::call_once(once, [=]() {
        if (!names || env->GetArrayLength(names) != 6) return;
        for (int i = 0; i < 6; ++i) {
            auto name = (jstring)env->GetObjectArrayElement(names, i);
            if (!name || env->GetStringUTFLength(name) >= PATH_MAX) return;
            const char *s = env->GetStringUTFChars(name, nullptr);
            if (!s) return;
            strcpy(paths.roots[i], s);
            env->ReleaseStringUTFChars(name, s);
            if (paths.roots[i][0] != '/') return;
        }
        void *lib = dlopen("libshadowhook.so", RTLD_NOW | RTLD_LOCAL);
        if (!lib) return;
        auto init = (int (*)(int,bool))dlsym(lib, "shadowhook_init");
        auto hook = (void *(*)(const char*,const char*,void*,void**))
                dlsym(lib, "shadowhook_hook_sym_name");
        if (!init || !hook || init(1, false)) return;
        // Bionic may alias the 64-bit entry points to the same address.
#define ADD(i, name, fn) if (hook("libc.so", name, (void*)Entry<i>::fn, &Entry<i>::original)) ++installed
        ADD(0, "open", open);
        ADD(1, "openat", at);
        ADD(2, "__open_2", checked);
        ADD(3, "__openat_2", checkedAt);
        ADD(4, "open64", open);
        ADD(5, "openat64", at);
    });
    return installed;
}
