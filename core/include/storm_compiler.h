#ifndef STORM_COMPILER_H
#define STORM_COMPILER_H

#include "storm_saturn_core.h"

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace storm {

/**
 * Budgeted W^X Executable Memory Allocator for SH-2 / SCSP / SCU JIT cores.
 * Supports Android ARM64/x86_64 (mmap + mprotect fallback + __builtin___clear_cache)
 * and Win64 (VirtualAlloc PAGE_EXECUTE_READWRITE + FlushInstructionCache).
 */
STORM_SATURN_API bool storm_jit_probe_wx_executable();
STORM_SATURN_API void* storm_jit_exec_mem_alloc(size_t size, unsigned* out_mode = nullptr, void** out_rw = nullptr);
STORM_SATURN_API void storm_jit_exec_mem_free(void* ptr, size_t size = 0);
STORM_SATURN_API void storm_jit_clear_icache(void* ptr, size_t size);
STORM_SATURN_API void storm_jit_set_cache_budget_mb(int32_t cache_mb);
STORM_SATURN_API size_t storm_jit_current_allocated_bytes();
STORM_SATURN_API bool storm_test_sh2_smc_invalidation();
STORM_SATURN_API bool storm_test_sh2_jit_semantics();

/**
 * Extended per-context STORM Compiler & Unified Core configuration.
 */
struct CompilerConfig {
    int32_t console_model = STORM_SATURN_CONSOLE_SEGA_SATURN;
    int32_t compiler_mode = STORM_COMPILER_AUTO;
    int32_t cache_mb = 64;
    int32_t sh2_overclock_pct = 100;
    int32_t threaded_vdp = 1;
    int32_t threaded_scsp = 1;
    int32_t rbg_compute = 0;
    int32_t fast_cd = 0;
    int32_t exec_profile = STORM_SATURN_EXEC_AUTO_HYBRID;
    int32_t requested_core_id = STORM_SATURN_CORE_EMIR;
    bool hardcore_mode = false;
    bool storm_compiler_enabled = true;
    std::string active_system_dir;
};

struct DiscPlanInput {
    int32_t requested_core_id = STORM_SATURN_CORE_EMIR;
    int32_t exec_profile = STORM_SATURN_EXEC_AUTO_HYBRID;
    int32_t console_model = STORM_SATURN_CONSOLE_SEGA_SATURN;
    int32_t internal_resolution = 1;
    bool widescreen_16_9 = false;
    bool force_hle_bios = false;
    bool has_jp_bios = false;
    bool has_us_eu_bios = false;
    bool has_generic_bios = false;
    bool has_stv_bios = false;
    bool is_stv_disc = false;
    bool is_chd = false;
    bool wx_jit_capable = true;
    std::string disc_region;
    std::string disc_format;
};

struct CoreFallbackPlan {
    std::vector<int32_t> core_chain;
    bool require_hle_fallback = false;
};

STORM_SATURN_API CoreFallbackPlan plan_core_fallback(const DiscPlanInput& input);

STORM_SATURN_API const char* ymir_nearest_clock_str(int32_t overclock_pct);

STORM_SATURN_API std::string format_compiler_telemetry(int32_t active_core_id,
                                                       const CompilerConfig& cfg,
                                                       bool wx_jit_capable,
                                                       bool game_loaded);

// Thread-safe side-state registry keyed by StormSaturnContext*
CompilerConfig get_compiler_state(const StormSaturnContext* ctx);
void set_compiler_state(const StormSaturnContext* ctx, const CompilerConfig& cfg);
void erase_compiler_state(const StormSaturnContext* ctx);

// ST-V arcade ROM detection
bool is_stv_disc_or_rom(const char* disc_path, const StormSaturnDiscInfo* disc_info);

// Step B2 SIMD Pixel Format, Fast-Blit & Nearest Scaling (AVX2 / ARM64 NEON / SSE2 / Scalar)
STORM_SATURN_API const char* storm_saturn_detect_simd_backend(bool* out_hw_simd = nullptr);
STORM_SATURN_API void storm_saturn_swizzle_rgba_to_bgra_scalar(const uint32_t* src, uint32_t* dst, int count);
STORM_SATURN_API void storm_saturn_swizzle_rgba_to_bgra(const uint32_t* src, uint32_t* dst, int count, bool use_simd);
STORM_SATURN_API void storm_saturn_blit_xrgb8888_to_rgba_scalar(const uint8_t* src, size_t pitch, uint32_t* dst, int w, int h);
STORM_SATURN_API void storm_saturn_blit_xrgb8888_to_rgba(const uint8_t* src, size_t pitch, uint32_t* dst, int w, int h, bool use_simd);
STORM_SATURN_API void storm_saturn_upscale_nearest_scalar(const uint32_t* src, int sw, int sh, int scale, uint32_t* dst, int dst_stride_px);
STORM_SATURN_API void storm_saturn_upscale_nearest(const uint32_t* src, int sw, int sh, int scale, uint32_t* dst, int dst_stride_px, bool use_simd);

} // namespace storm

#endif // STORM_COMPILER_H
