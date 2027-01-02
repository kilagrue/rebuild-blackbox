#include "FilesMap.h"
#include <jni.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <stdarg.h>
#include <mutex>
#include <sys/stat.h>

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
    template<typename... Args>
    static int one(const char *path, Args... args) {
        MAP_PATH();
        using Fn = int (*)(const char *, Args...);
        return reinterpret_cast<Fn>(original)(mapped, args...);
    }
    template<typename... Args>
    static int dir(int fd, const char *path, Args... args) {
        MAP_PATH();
        using Fn = int (*)(int, const char *, Args...);
        return reinterpret_cast<Fn>(original)(fd, mapped, args...);
    }
    static int move(const char *path, const char *dest) {
        MAP_PATH();
        char second[PATH_MAX];
        const char *target = paths.resolve(dest, second);
        if (dest && !target) return -1;
        return reinterpret_cast<decltype(&move)>(original)(mapped, target);
    }
    static int moveAt(int from, const char *path, int to, const char *dest) {
        MAP_PATH();
        char second[PATH_MAX];
        const char *target = paths.resolve(dest, second);
        if (dest && !target) return -1;
        return reinterpret_cast<decltype(&moveAt)>(original)(from, mapped, to, target);
    }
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
#define ADD(i, name, ...) if (hook("libc.so", name, (void*)Entry<i>::__VA_ARGS__, &Entry<i>::original)) ++installed
        ADD(0, "open", open);
        ADD(1, "openat", at);
        ADD(2, "__open_2", checked);
        ADD(3, "__openat_2", checkedAt);
        ADD(4, "open64", open);
        ADD(5, "openat64", at);
        ADD(6, "stat", one<struct stat *>);
        ADD(7, "lstat", one<struct stat *>);
        ADD(8, "fstatat", dir<struct stat *, int>);
        ADD(9, "stat64", one<struct stat64 *>);
        ADD(10, "lstat64", one<struct stat64 *>);
        ADD(11, "fstatat64", dir<struct stat64 *, int>);
        ADD(12, "access", one<int>);
        ADD(13, "faccessat", dir<int, int>);
        ADD(14, "mkdir", one<mode_t>);
        ADD(15, "mkdirat", dir<mode_t>);
        ADD(16, "rmdir", one<>);
        ADD(17, "unlink", one<>);
        ADD(18, "unlinkat", dir<int>);
        ADD(19, "rename", move);
        ADD(20, "renameat", moveAt);
        ADD(21, "remove", one<>);
#undef ADD
    });
    return installed;
}
