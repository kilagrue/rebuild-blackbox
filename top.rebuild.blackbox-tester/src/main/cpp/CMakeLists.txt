cmake_minimum_required(VERSION 3.10)
project(bbprobe C)
add_library(bbprobe SHARED probe.c)
target_compile_options(bbprobe PRIVATE -Wall -Wextra -Werror)
