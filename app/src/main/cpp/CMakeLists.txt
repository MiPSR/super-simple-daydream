cmake_minimum_required(VERSION 3.22.1)
project(ssd_runtime LANGUAGES C CXX)

# The overlay speaks OpenXR against the runtime we already package. The
# headers come from the pinned Monado checkout; run
# scripts/fetch-monado.sh before building the app.
set(OPENXR_INCLUDE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/monado/src/external/openxr_includes)
if(NOT EXISTS ${OPENXR_INCLUDE_DIR}/openxr/openxr.h)
    message(FATAL_ERROR "OpenXR headers not found: run ./scripts/fetch-monado.sh first (${OPENXR_INCLUDE_DIR})")
endif()

add_library(ssd_runtime SHARED runtime_bridge.cpp)
target_compile_features(ssd_runtime PRIVATE cxx_std_20)
target_compile_options(ssd_runtime PRIVATE -Wall -Wextra)
target_link_libraries(ssd_runtime PRIVATE log)

add_library(ssd_overlay SHARED ssd_overlay.c)
target_include_directories(ssd_overlay PRIVATE ${OPENXR_INCLUDE_DIR})
target_compile_options(ssd_overlay PRIVATE -Wall -Wextra)
target_link_libraries(ssd_overlay PRIVATE EGL GLESv2 android log)
