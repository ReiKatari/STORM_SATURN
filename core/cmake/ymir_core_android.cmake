# Clean CMake 3.22+ build definition for Ymir v0.4.1 (ymir-core) inside STORM SATURN.
# Avoids desktop-only dependencies (SDL3, ImGui, LZ4, D3D12, Vulkan SDK, ShaderC, cmrc)
# and reuses STORM SATURN's existing chdr-static target cleanly without target collisions.

get_filename_component(YMIR_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../third_party/ymir" ABSOLUTE)
if(NOT EXISTS "${YMIR_ROOT}/libs/ymir-core/CMakeLists.txt")
    message(FATAL_ERROR "Missing Ymir sources at ${YMIR_ROOT}")
endif()

# 1. Vendored dependencies required by ymir-core (skip libchdr since STORM builds chdr-static)
set(FMT_MODULE OFF CACHE BOOL "" FORCE)
set(FMT_INSTALL OFF CACHE BOOL "" FORCE)
add_subdirectory("${YMIR_ROOT}/vendor/fmt" "${CMAKE_CURRENT_BINARY_DIR}/ymir_vendor_fmt" EXCLUDE_FROM_ALL)
add_subdirectory("${YMIR_ROOT}/vendor/mio" "${CMAKE_CURRENT_BINARY_DIR}/ymir_vendor_mio" EXCLUDE_FROM_ALL)
add_subdirectory("${YMIR_ROOT}/vendor/concurrentqueue" "${CMAKE_CURRENT_BINARY_DIR}/ymir_vendor_concurrentqueue" EXCLUDE_FROM_ALL)
add_subdirectory("${YMIR_ROOT}/vendor/xxHash" "${CMAKE_CURRENT_BINARY_DIR}/ymir_vendor_xxhash" EXCLUDE_FROM_ALL)
add_subdirectory("${YMIR_ROOT}/vendor/stb" "${CMAKE_CURRENT_BINARY_DIR}/ymir_vendor_stb" EXCLUDE_FROM_ALL)
add_subdirectory("${YMIR_ROOT}/vendor/dr_libs" "${CMAKE_CURRENT_BINARY_DIR}/ymir_vendor_dr_libs" EXCLUDE_FROM_ALL)

# 2. ymir-core static library sources
set(YMIR_CORE_DIR "${YMIR_ROOT}/libs/ymir-core")
set(YMIR_CORE_SOURCES
    "${YMIR_CORE_DIR}/src/ymir/ymir.cpp"

    "${YMIR_CORE_DIR}/src/ymir/core/configuration.cpp"
    "${YMIR_CORE_DIR}/src/ymir/core/hash.cpp"

    "${YMIR_CORE_DIR}/src/ymir/db/cdb_rom_db.cpp"
    "${YMIR_CORE_DIR}/src/ymir/db/game_db.cpp"
    "${YMIR_CORE_DIR}/src/ymir/db/ipl_db.cpp"
    "${YMIR_CORE_DIR}/src/ymir/db/rom_cart_db.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/cart/cart_impl_bup.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/cart/cart_slot.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/cdblock/cdblock.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/cdblock/cdblock_partition_manager.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/cdblock/cd_drive.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/cdblock/ygr.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/m68k/m68k.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/m68k/m68k_decode.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/m68k/m68k_disasm.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/scsp/scsp.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/scsp/scsp_dsp.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/scsp/scsp_slot.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/scu/scu.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/scu/scu_dsp.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/scu/scu_dsp_disasm.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/rtc.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/smpc.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/peripheral/peripheral_impl_analog_pad.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/peripheral/peripheral_impl_arcade_racer.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/peripheral/peripheral_impl_control_pad.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/peripheral/peripheral_impl_mission_stick.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/peripheral/peripheral_impl_shuttle_mouse.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/smpc/peripheral/peripheral_impl_virtua_gun.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/sh1/sh1.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/sh1/sh1_decode.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/sh2/sh2.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/sh2/sh2_decode.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/sh2/sh2_disasm.cpp"

    "${YMIR_CORE_DIR}/src/ymir/hw/vdp/vdp.cpp"
    "${YMIR_CORE_DIR}/src/ymir/hw/vdp/renderer/vdp_renderer_sw.cpp"

    "${YMIR_CORE_DIR}/src/ymir/media/cd_defs.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/cd_interface.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/cd_utils.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/filesystem.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/media_defs.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/saturn_header.cpp"

    "${YMIR_CORE_DIR}/src/ymir/media/cd_device/cd_device_base.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/cd_device/cd_device_host.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/cd_device/cd_device_image.cpp"

    "${YMIR_CORE_DIR}/src/ymir/media/loader/loader.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/loader/loader_bin_cue.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/loader/loader_chd.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/loader/loader_img_ccd_sub.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/loader/loader_iso.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/loader/loader_mdf_mds.cpp"

    "${YMIR_CORE_DIR}/src/ymir/sys/backup_ram.cpp"
    "${YMIR_CORE_DIR}/src/ymir/sys/memory.cpp"
    "${YMIR_CORE_DIR}/src/ymir/sys/saturn.cpp"

    "${YMIR_CORE_DIR}/src/ymir/util/backup_datetime.cpp"
    "${YMIR_CORE_DIR}/src/ymir/util/date_time.cpp"
    "${YMIR_CORE_DIR}/src/ymir/util/event.cpp"
    "${YMIR_CORE_DIR}/src/ymir/util/process.cpp"
    "${YMIR_CORE_DIR}/src/ymir/util/string.cpp"
    "${YMIR_CORE_DIR}/src/ymir/util/thread_name.cpp"
    "${YMIR_CORE_DIR}/src/ymir/util/virtual_memory.cpp"

    "${YMIR_CORE_DIR}/src/ymir/gpu/shaders/gpu_shaders_unixlike.cpp"
    "${YMIR_CORE_DIR}/src/ymir/media/host_cd_dummy.cpp"
)

add_library(ymir-core STATIC ${YMIR_CORE_SOURCES})
add_library(ymir::ymir-core ALIAS ymir-core)

set_target_properties(ymir-core PROPERTIES
    CXX_STANDARD 20
    CXX_STANDARD_REQUIRED ON
)
target_compile_features(ymir-core PUBLIC cxx_std_20)

# Generate <ymir/export.h> matching static linkage
include(GenerateExportHeader)
set(YMIR_GEN_INC "${CMAKE_CURRENT_BINARY_DIR}/ymir_generated/include")
file(MAKE_DIRECTORY "${YMIR_GEN_INC}/ymir")
generate_export_header(ymir-core
    BASE_NAME YMIR
    EXPORT_FILE_NAME "${YMIR_GEN_INC}/ymir/export.h"
)

target_include_directories(ymir-core
    PUBLIC
        "${YMIR_CORE_DIR}/include"
        "${YMIR_GEN_INC}"
        "${CMAKE_CURRENT_SOURCE_DIR}/src"
    PRIVATE
        "${YMIR_CORE_DIR}/src"
        "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libchdr/include"
)

target_link_libraries(ymir-core PUBLIC
    fmt::fmt
    mio
    concurrentqueue
    xxHash::xxHash
    chdr-static
    stb::stb
    dr_libs::dr_libs
)

target_compile_definitions(ymir-core PUBLIC
    Ymir_VERSION="0.4.1"
    Ymir_VERSION_MAJOR=0
    Ymir_VERSION_MINOR=4
    Ymir_VERSION_PATCH=1
    Ymir_VERSION_PRERELEASE=""
    Ymir_VERSION_BUILD=""
    Ymir_DEV_BUILD=0
    Ymir_NIGHTLY_BUILD=0
    Ymir_STABLE_BUILD=1
    Ymir_LOCAL_BUILD=0
    Ymir_ENABLE_DEVLOG=0
    Ymir_DEV_ASSERTIONS=0
    Ymir_EXTRA_INLINING=1
    YMIR_PLATFORM_HAS_DIRECT3D=0
    YMIR_PLATFORM_HAS_VULKAN=0
    YMIR_PLATFORM_HAS_METAL=0
    TOML_EXCEPTIONS=0
    Ymir_FF_HOST_CD_DRIVES=0
    YMIR_STATIC_DEFINE=1
    Ymir_core_STATIC_DEFINE=1
    STORM_YMIR_SH2_JIT=1
)

if(ANDROID)
    if(CMAKE_ANDROID_ARCH_ABI STREQUAL "arm64-v8a")
        target_compile_options(ymir-core PRIVATE -O3 -march=armv8-a+simd+crc -fno-math-errno -fno-trapping-math)
    else()
        target_compile_options(ymir-core PRIVATE -O3 -fno-math-errno -fno-trapping-math)
    endif()
elseif(MSVC)
    target_compile_options(ymir-core PRIVATE /O2 /EHsc /bigobj)
else()
    target_compile_options(ymir-core PRIVATE -O3 -fno-math-errno -fno-trapping-math)
endif()
