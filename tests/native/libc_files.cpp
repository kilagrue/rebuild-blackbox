// Exercise the actual wrappers against host libc. No runtime hooks required.
#include "LibcFiles.cpp"
#include <cassert>
#include <unistd.h>
#include <cstdio>

int main(int argc, char **argv) {
    assert(argc==2);
    strcpy(paths.roots[0],"/virtual/files");
    assert(strlen(argv[1]) < PATH_MAX);
    strcpy(paths.roots[1],argv[1]);
    Entry<14>::original=(void*)mkdir;
    Entry<6>::original=(void*)stat;
    Entry<12>::original=(void*)access;
    Entry<19>::original=(void*)rename;
    Entry<20>::original=(void*)renameat;
    Entry<16>::original=(void*)rmdir;
    Entry<18>::original=(void*)unlinkat;
    Entry<0>::original=(void*)open;
    assert(Entry<14>::one<mode_t>("/virtual/files/d",0700)==0);
    int fd=Entry<0>::open("/virtual/files/d/file",O_WRONLY|O_CREAT|O_EXCL,0600);
    assert(fd>=0);
    close(fd);
    struct stat st;
    assert(Entry<6>::one("/virtual/files/d/file",&st)==0 && S_ISREG(st.st_mode));
    assert(Entry<12>::one("/virtual/files/d/file",F_OK)==0);
    assert(Entry<19>::move("/virtual/files/d/file","/virtual/files/../escape")==-1 && errno==EACCES);
    assert(Entry<19>::move("/virtual/files/d/file","/virtual/files/d/new")==0);
    int dir=Entry<0>::open("/virtual/files/d",O_RDONLY|O_DIRECTORY);
    assert(dir>=0);
    assert(Entry<20>::moveAt(dir,"new",AT_FDCWD,"/virtual/files/d/last")==0);
    assert(Entry<18>::dir(dir,"last",0)==0);
    close(dir);
    assert(Entry<16>::one("/virtual/files/d")==0);
    puts("Mapped host libc operations passed");
}
