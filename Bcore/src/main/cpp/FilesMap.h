#pragma once
#include <string.h>
#include <limits.h>
#include <errno.h>

struct FilesMap {
    char roots[6][PATH_MAX];

    // Return the original pointer for unrelated and dirfd-relative paths.
    const char *resolve(const char *p, char *out) const {
        if (!p || *p != '/') return p;
        for (int i = 0; i < 6; i += 2) {
            size_t n = strlen(roots[i]);
            if (!n || strncmp(p, roots[i], n) || (p[n] && p[n] != '/')) continue;
            const char *tail = p + n;
            for (const char *s = tail; *s;) {
                if (*s == '/') { ++s; continue; }
                size_t len = strcspn(s, "/");
                if (len == 2 && !memcmp(s, "..", 2)) {
                    errno = EACCES;
                    return nullptr;
                }
                s += len;
            }
            size_t prefix = strlen(roots[i+1]), rest = strlen(tail);
            if (prefix + rest >= PATH_MAX) {
                errno = ENAMETOOLONG;
                return nullptr;
            }
            memcpy(out, roots[i+1], prefix);
            memcpy(out + prefix, tail, rest + 1);
            return out;
        }
        return p;
    }
};
