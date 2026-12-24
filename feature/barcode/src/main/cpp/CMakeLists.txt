cmake_minimum_required(VERSION 3.22.1)
project(glimpse_barcode LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Allow overriding source tree via -DGLIMPSE_ZXING_DIR=/path/to/zxing-cpp (useful for F-Droid srclibs).
if(NOT DEFINED GLIMPSE_ZXING_DIR OR GLIMPSE_ZXING_DIR STREQUAL "")
    set(ZXING_SRC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/zxing-cpp")
else()
    set(ZXING_SRC_DIR "${GLIMPSE_ZXING_DIR}")
endif()

add_library(glimpse_barcode SHARED
    zxing_jni.cpp
)

if(EXISTS "${ZXING_SRC_DIR}/CMakeLists.txt")
    message(STATUS "Glimpse Barcode: building zxing-cpp from source at ${ZXING_SRC_DIR}")

    set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(ZXING_READERS ON CACHE BOOL "" FORCE)
    set(ZXING_WRITERS "OFF" CACHE STRING "" FORCE)
    set(ZXING_C_API OFF CACHE BOOL "" FORCE)
    set(ZXING_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(ZXING_UNIT_TESTS OFF CACHE BOOL "" FORCE)
    set(ZXING_BLACKBOX_TESTS OFF CACHE BOOL "" FORCE)
    set(ZXING_DEPENDENCIES "LOCAL" CACHE STRING "" FORCE)

    add_subdirectory("${ZXING_SRC_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/zxing-cpp" EXCLUDE_FROM_ALL)

    target_compile_definitions(glimpse_barcode PRIVATE GLIMPSE_HAS_ZXING=1)
    target_link_libraries(glimpse_barcode PRIVATE ZXing::ZXing jnigraphics log)
else()
    message(STATUS "Glimpse Barcode: zxing-cpp source not found at ${ZXING_SRC_DIR}; building with GLIMPSE_HAS_ZXING=0 (run scripts/fetch-sources.sh).")
    target_compile_definitions(glimpse_barcode PRIVATE GLIMPSE_HAS_ZXING=0)
    target_link_libraries(glimpse_barcode PRIVATE jnigraphics log)
endif()

# Ensure 16 KB ELF page alignment compatibility on modern Android / Pixel / GrapheneOS devices.
target_link_options(glimpse_barcode PRIVATE "-Wl,-z,max-page-size=16384")
