cmake_minimum_required(VERSION 3.22)
project(stormsaturn LANGUAGES C CXX)

# Portable sccache auto-detection for fast incremental rebuilds
if(NOT CMAKE_C_COMPILER_LAUNCHER)
    find_program(STORM_SCCACHE_EXE sccache)
    if(STORM_SCCACHE_EXE)
        set(CMAKE_C_COMPILER_LAUNCHER "${STORM_SCCACHE_EXE}")
        set(CMAKE_CXX_COMPILER_LAUNCHER "${STORM_SCCACHE_EXE}")
    endif()
endif()


set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(MSVC)
    add_compile_options(/MP2 /O2 /wd4244 /wd4267 /wd4146 /wd4996 /EHsc)
    add_compile_definitions(_CRT_SECURE_NO_WARNINGS NOMINMAX WIN32_LEAN_AND_MEAN)
else()
    add_compile_options(-O3 -ftree-vectorize -fomit-frame-pointer -ffunction-sections -fdata-sections -fno-math-errno -Wno-deprecated-declarations)
endif()

# ------------------------------------------------------------------------------
# 1. Zstd static library (full compress + decompress for Rewind & libchdr)
# ------------------------------------------------------------------------------
file(GLOB ZSTD_COMMON_SRC "${CMAKE_CURRENT_SOURCE_DIR}/third_party/zstd/lib/common/*.c")
file(GLOB ZSTD_COMPRESS_SRC "${CMAKE_CURRENT_SOURCE_DIR}/third_party/zstd/lib/compress/*.c")
file(GLOB ZSTD_DECOMPRESS_SRC "${CMAKE_CURRENT_SOURCE_DIR}/third_party/zstd/lib/decompress/*.c")

add_library(zstd STATIC
    ${ZSTD_COMMON_SRC}
    ${ZSTD_COMPRESS_SRC}
    ${ZSTD_DECOMPRESS_SRC}
)
target_include_directories(zstd
    PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/third_party/zstd/lib"
    PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/third_party/zstd/lib/common"
)
target_compile_definitions(zstd PRIVATE ZSTD_DISABLE_ASM)

# ------------------------------------------------------------------------------
# 2. libchdr static library (reuses zstd target above, bundles miniz + lzma)
# ------------------------------------------------------------------------------
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(INSTALL_STATIC_LIBS OFF CACHE BOOL "" FORCE)
set(CHDR_WANT_TESTS OFF CACHE BOOL "" FORCE)
set(WITH_SYSTEM_ZLIB OFF CACHE BOOL "" FORCE)
set(WITH_SYSTEM_ZSTD OFF CACHE BOOL "" FORCE)
add_subdirectory(third_party/libchdr EXCLUDE_FROM_ALL)

# ------------------------------------------------------------------------------
# 2b. Ymir 0.4.1 static library (native C++20 STORM CORE engine)
# ------------------------------------------------------------------------------
include(cmake/ymir_core_android.cmake)

# ------------------------------------------------------------------------------
# 3. rcheevos 12.5.0 static library (RC_CONSOLE_SATURN = 39, RC_DISABLE_LUA)
# ------------------------------------------------------------------------------
file(GLOB_RECURSE RCHEEVOS_SRC
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rcheevos/src/api/*.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rcheevos/src/hash/*.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rcheevos/src/runtime/*.c"
    "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rcheevos/src/util/*.c"
)
add_library(rcheevos STATIC ${RCHEEVOS_SRC})
target_include_directories(rcheevos
    PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rcheevos/include"
    PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rcheevos/src"
)
target_compile_definitions(rcheevos PUBLIC RC_DISABLE_LUA)
if(MSVC)
    target_compile_options(rcheevos PRIVATE /wd4244 /wd4267 /wd4996)
endif()

# ------------------------------------------------------------------------------
# 4. Android audio & custom GPU driver libs (Oboe + libadrenotools on arm64-v8a)
# ------------------------------------------------------------------------------
if(ANDROID)
    option(STORM_ENABLE_ADRENOTOOLS "Enable libadrenotools custom Vulkan driver loader on arm64-v8a" ON)
    add_subdirectory(third_party/oboe EXCLUDE_FROM_ALL)
    if(CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a" AND STORM_ENABLE_ADRENOTOOLS)
        add_subdirectory(third_party/libadrenotools EXCLUDE_FROM_ALL)
    endif()
endif()

# ------------------------------------------------------------------------------
# 5. Unified stormsaturn shared library
# ------------------------------------------------------------------------------
set(STORM_SATURN_SRC
    src/storm_chd_reader.cpp
    src/storm_compiler.cpp
    src/storm_hle_bios.cpp
    src/storm_sh2_jit_a64.cpp
    src/storm_vdp_hw_renderer.cpp
    src/storm_stv_arcade.cpp
    src/storm_ymir_core.cpp
    src/storm_ra_runtime.cpp
    src/storm_rewind.cpp
    src/storm_mem_search.cpp
    src/storm_cheats.cpp
    src/storm_audio_dsp.cpp
    src/storm_netplay_transport.cpp
)

if(ANDROID)
    list(APPEND STORM_SATURN_SRC
        jni/storm_saturn_jni.cpp
        jni/storm_oboe_audio.cpp
        jni/storm_librashader.cpp
        jni/storm_gles3_renderer.cpp
        jni/storm_vulkan_renderer.cpp
    )
endif()

add_library(stormsaturn SHARED ${STORM_SATURN_SRC})
# Removed -ffast-math on 3D Saturn VDP renderer for strict IEEE-754 accuracy (E313).
target_include_directories(stormsaturn
    PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}/include"
    PRIVATE
        "${CMAKE_CURRENT_SOURCE_DIR}/src"
        "${CMAKE_CURRENT_SOURCE_DIR}/jni"
        "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libchdr/include"
        "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rcheevos/include"
        "${CMAKE_CURRENT_SOURCE_DIR}/third_party/zstd/lib"
        "${CMAKE_CURRENT_SOURCE_DIR}/third_party/librashader"
)
target_link_libraries(stormsaturn PRIVATE ymir-core chdr-static rcheevos zstd)

if(ANDROID)
    target_link_libraries(stormsaturn PRIVATE oboe GLESv3 EGL android log z dl)
    target_link_options(stormsaturn PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections")
    if(CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")
        target_compile_options(stormsaturn PRIVATE -march=armv8-a+simd+crc)
        target_compile_options(zstd PRIVATE -O3 -march=armv8-a+simd+crc)
        if(STORM_ENABLE_ADRENOTOOLS)
            target_link_libraries(stormsaturn PRIVATE adrenotools)
            target_compile_definitions(stormsaturn PRIVATE STORM_ENABLE_ADRENOTOOLS=1)
        endif()
    endif()
elseif(WIN32)
    target_include_directories(stormsaturn PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libchdr/deps/miniz-3.1.2")
    target_compile_definitions(stormsaturn PRIVATE STORM_SATURN_EXPORTS)
    if(MSVC)
        target_compile_options(stormsaturn PRIVATE $<$<CONFIG:Release>:/O2 /Oi /Ot /Gy /GL>)
        target_link_options(stormsaturn PRIVATE $<$<CONFIG:Release>:/OPT:REF /OPT:ICF /LTCG>)
    endif()
    target_link_libraries(stormsaturn PRIVATE miniz opengl32 gdi32 user32 ws2_32 shlwapi synchronization)
    set_target_properties(stormsaturn PROPERTIES PREFIX "" OUTPUT_NAME "storm_saturn_core")
else()
    target_include_directories(stormsaturn PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libchdr/deps/miniz-3.1.2")
    target_link_libraries(stormsaturn PRIVATE miniz dl pthread)
endif()

# ------------------------------------------------------------------------------
# 6. Native smoke test executable (Desktop)
# ------------------------------------------------------------------------------

if(MSVC AND CMAKE_SIZEOF_VOID_P EQUAL 8 AND NOT CMAKE_SYSTEM_PROCESSOR MATCHES "ARM64|aarch64")
    set_source_files_properties("src/storm_compiler.cpp" "src/storm_ymir_core.cpp" PROPERTIES COMPILE_OPTIONS "/arch:AVX2")
endif()

if(NOT ANDROID)
    add_executable(core_smoke_test tests/core_smoke_test.cpp)
    target_include_directories(core_smoke_test PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/include" "${CMAKE_CURRENT_SOURCE_DIR}/src")
    target_link_libraries(core_smoke_test PRIVATE stormsaturn)
endif()
