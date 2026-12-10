cmake_minimum_required(VERSION 3.22.1)
project(ssd_runtime LANGUAGES CXX)

add_library(ssd_runtime SHARED runtime_bridge.cpp)

target_compile_features(ssd_runtime PRIVATE cxx_std_20)
target_compile_options(ssd_runtime PRIVATE -Wall -Wextra)
target_link_libraries(ssd_runtime PRIVATE log)
