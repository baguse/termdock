cmake_minimum_required(VERSION 3.22.1)
project(local_pty C)

add_library(local_pty SHARED local_pty.c)
target_link_options(local_pty PRIVATE -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384)
target_link_libraries(local_pty log)
