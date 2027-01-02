#include "FilesMap.h"
#include <cassert>
#include <string>

int main() {
    FilesMap m = {{"/data/user/0/pkg/files", "/box/1/files",
                   "/data/data/pkg/files", "/box/1/files",
                   "/storage/emulated/0/Android/data/pkg/files", "/disk/1/pkg/files"}};
    char buf[PATH_MAX];
    auto check = [&](const char *p, const char *want) {
        assert(!strcmp(m.resolve(p, buf), want));
    };
    check("/data/user/0/pkg/files", "/box/1/files");
    check("/data/data/pkg/files/目录/a", "/box/1/files/目录/a");
    check("/storage/emulated/0/Android/data/pkg/files/a", "/disk/1/pkg/files/a");
    for (auto s : {"./java", "/data/data/pkg/files2", "/box/1/files", "/data/data/other/files"})
        check(s, s);
    assert(!m.resolve("/data/data/pkg/files/a/../b", buf) && errno == EACCES);
    std::string longPath = "/data/data/pkg/files/" + std::string(PATH_MAX, 'x');
    assert(!m.resolve(longPath.c_str(), buf) && errno == ENAMETOOLONG);
}
