#include <jni.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <stdio.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

// Work only inside a fresh Java-created directory, after checking its random marker.
// Never close the borrowed descriptor or change the process working directory.
static int probe(int base, const char *token, const char **stage) {
    int err = 0, fd = -1, child = -1;
    DIR *list = NULL;
    int made = 0, written = 0, moved = 0;
    const char *dir = "目录 空格#%";
    const char *name = "文件 +⚡.txt";
    const char *out = "回读.txt";
    char buf[64];
    struct stat st;
    const size_t len = strlen(token);
#define CHECK(step, expr) do { *stage = step; errno = 0; if (!(expr)) { err = errno ? errno : EIO; goto done; } } while (0)
    CHECK("openat Java marker", (fd = openat(base, "./java", O_RDONLY | O_NOFOLLOW | O_CLOEXEC)) >= 0);
    CHECK("read Java marker", len == 36 && read(fd, buf, sizeof(buf)) == (ssize_t)len && !memcmp(buf, token, len));
    close(fd); fd = -1;
    CHECK("mkdirat", mkdirat(base, dir, 0700) == 0);
    made = 1;
    CHECK("openat directory", (child = openat(base, dir, O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC)) >= 0);
    CHECK("openat create", (fd = openat(child, name, O_CREAT | O_EXCL | O_NOFOLLOW | O_WRONLY | O_CLOEXEC, 0600)) >= 0);
    written = 1;
    CHECK("write", write(fd, token, len) == (ssize_t)len);
    CHECK("fsync", fsync(fd) == 0);
    close(fd); fd = -1;
    CHECK("fstatat", fstatat(child, name, &st, AT_SYMLINK_NOFOLLOW) == 0 && S_ISREG(st.st_mode) && st.st_size == (off_t)len);
    CHECK("fdopendir", (fd = dup(child)) >= 0 && (list = fdopendir(fd)) != NULL);
    fd = -1;
    struct dirent *entry;
    while ((entry = readdir(list)) && strcmp(entry->d_name, name)) {}
    CHECK("readdir", entry != NULL);
    closedir(list); list = NULL;
    CHECK("renameat", renameat(child, name, base, out) == 0);
    written = 0; moved = 1;
    CHECK("openat moved", (fd = openat(base, out, O_RDONLY | O_NOFOLLOW | O_CLOEXEC)) >= 0);
    CHECK("read moved", read(fd, buf, sizeof(buf)) == (ssize_t)len && !memcmp(buf, token, len));
    close(fd); fd = -1;
    char longpath[PATH_MAX + 2];
    memset(longpath, 'x', sizeof(longpath) - 1);
    longpath[sizeof(longpath) - 1] = 0;
    CHECK("long path", fstatat(child, longpath, &st, 0) == -1 && errno == ENAMETOOLONG);
    CHECK("unlinkat file", unlinkat(base, "java", 0) == 0);
    CHECK("unlinkat directory", unlinkat(base, dir, AT_REMOVEDIR) == 0);
    made = 0;
done:
    if (list) closedir(list);
    if (fd >= 0) close(fd);
    if (written) unlinkat(child, name, 0);
    if (child >= 0) close(child);
    if (made) unlinkat(base, dir, AT_REMOVEDIR);
    if (err && moved) unlinkat(base, out, 0);
    return err;
}

JNIEXPORT void JNICALL Java_top_rebuild_blackbox_1tester_NativeProbe_run(
        JNIEnv *env, jclass type, jstring path, jint borrowed, jstring marker) {
    (void)type;
    const char *token = (*env)->GetStringUTFChars(env, marker, NULL);
    if (!token) return;
    const char *stage = "open absolute directory";
    int base = borrowed, error = 0;
    if (borrowed < 0) {
        const char *raw = (*env)->GetStringUTFChars(env, path, NULL);
        if (!raw) { (*env)->ReleaseStringUTFChars(env, marker, token); return; }
        base = open(raw, O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
        if (base < 0) error = errno;
        (*env)->ReleaseStringUTFChars(env, path, raw);
    }
    if (!error) error = probe(base, token, &stage);
    if (borrowed < 0 && base >= 0) close(base);
    (*env)->ReleaseStringUTFChars(env, marker, token);
    if (error) {
        char message[160];
        snprintf(message, sizeof(message), "%s errno=%d (%s)", stage, error, strerror(error));
        jclass ex = (*env)->FindClass(env, "java/io/IOException");
        if (ex) (*env)->ThrowNew(env, ex, message);
    }
}

// Both descriptors are borrowed from Java and point at fresh probe directories.
JNIEXPORT void JNICALL Java_top_rebuild_blackbox_1tester_NativeProbe_move(
        JNIEnv *env, jclass type, jint source, jint destination) {
    (void)type;
    if (renameat(source, "source", destination, "moved") == 0) return;
    int error = errno;
    char message[128];
    snprintf(message, sizeof(message), "renameat errno=%d (%s)", error, strerror(error));
    jclass ex = (*env)->FindClass(env, "java/io/IOException");
    if (ex) (*env)->ThrowNew(env, ex, message);
}

JNIEXPORT void JNICALL Java_top_rebuild_blackbox_1tester_NativeProbe_files(
        JNIEnv *env, jclass type, jstring directory) {
    (void)type;
    const char *root = (*env)->GetStringUTFChars(env, directory, NULL);
    if (!root) return;
    char a[PATH_MAX], b[PATH_MAX], msg[256];
    int made = 0, fd = -1, err = 0;
    struct stat st;
    const char *stage = "path";
#define STEP(expr) do { stage = #expr; if (!(expr)) { err = errno ? errno : EIO; goto done; } } while (0)
    if (strlen(root)+8 >= PATH_MAX) { err=ENAMETOOLONG; goto done; }
    snprintf(a,sizeof(a),"%s/a",root);
    snprintf(b,sizeof(b),"%s/b",root);
    STEP(mkdir(root,0700)==0);
    made=1;
    STEP(access(root,W_OK)==0);
    STEP((fd=open(a,O_CREAT|O_EXCL|O_WRONLY,0600))>=0);
    STEP(write(fd,"x",1)==1);
    close(fd); fd=-1;
    STEP(stat(a,&st)==0 && st.st_size==1);
    STEP(rename(a,b)==0);
    STEP(lstat(b,&st)==0 && S_ISREG(st.st_mode));
    STEP(unlink(b)==0);
    STEP(mkdirat(AT_FDCWD,a,0700)==0);
    STEP(renameat(AT_FDCWD,a,AT_FDCWD,b)==0);
    STEP(faccessat(AT_FDCWD,b,F_OK,0)==0);
    STEP(fstatat(AT_FDCWD,b,&st,0)==0 && S_ISDIR(st.st_mode));
    STEP(unlinkat(AT_FDCWD,b,AT_REMOVEDIR)==0);
    STEP(rmdir(root)==0);
done:
    if (fd>=0) close(fd);
    if (err && made) { unlink(a); unlink(b); rmdir(a); rmdir(b); rmdir(root); }
    (*env)->ReleaseStringUTFChars(env,directory,root);
    if (err) {
        snprintf(msg,sizeof(msg),"%s errno=%d (%s)",stage,err,strerror(err));
        (*env)->ThrowNew(env,(*env)->FindClass(env,"java/io/IOException"),msg);
    }
#undef STEP
}
