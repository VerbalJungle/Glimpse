cmake_minimum_required(VERSION 3.22.1)
project(glimpse_ocr LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Allow overriding source tree via -DGLIMPSE_NCNN_DIR=/path/to/ncnn (useful for F-Droid srclibs).
if(NOT DEFINED GLIMPSE_NCNN_DIR OR GLIMPSE_NCNN_DIR STREQUAL "")
    set(NCNN_SRC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/ncnn")
else()
    set(NCNN_SRC_DIR "${GLIMPSE_NCNN_DIR}")
endif()

add_library(glimpse_ocr SHARED
    ppocr_engine.cpp
    jni_bridge.cpp
)

if(EXISTS "${NCNN_SRC_DIR}/CMakeLists.txt")
    message(STATUS "Glimpse OCR: building ncnn from source at ${NCNN_SRC_DIR}")

    set(NCNN_SHARED_LIB OFF CACHE BOOL "" FORCE)
    set(NCNN_VULKAN OFF CACHE BOOL "" FORCE)
    set(NCNN_OPENMP ON CACHE BOOL "" FORCE)
    set(NCNN_PIXEL ON CACHE BOOL "" FORCE)
    set(NCNN_PLATFORM_API ON CACHE BOOL "" FORCE)
    set(NCNN_C_API OFF CACHE BOOL "" FORCE)
    set(NCNN_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
    set(NCNN_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(NCNN_BUILD_BENCHMARK OFF CACHE BOOL "" FORCE)
    set(NCNN_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(NCNN_PYTHON OFF CACHE BOOL "" FORCE)
    set(NCNN_INSTALL_SDK OFF CACHE BOOL "" FORCE)

    add_subdirectory("${NCNN_SRC_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/ncnn" EXCLUDE_FROM_ALL)

    target_compile_definitions(glimpse_ocr PRIVATE GLIMPSE_HAS_NCNN=1)
    target_link_libraries(glimpse_ocr PRIVATE ncnn jnigraphics log android)
else()
    message(STATUS "Glimpse OCR: ncnn source not found at ${NCNN_SRC_DIR}; building with GLIMPSE_HAS_NCNN=0 (run scripts/fetch-sources.sh).")
    target_compile_definitions(glimpse_ocr PRIVATE GLIMPSE_HAS_NCNN=0)
    target_link_libraries(glimpse_ocr PRIVATE jnigraphics log android)
endif()

# Ensure 16 KB ELF page alignment compatibility on modern Android / Pixel / GrapheneOS devices.
target_link_options(glimpse_ocr PRIVATE "-Wl,-z,max-page-size=16384")
