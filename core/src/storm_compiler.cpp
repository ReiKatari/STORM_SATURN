#include "storm_compiler.h"
#if defined(__AVX2__)
#include <immintrin.h>
#define STORM_HAS_AVX2 1
#elif defined(__ARM_NEON) || defined(__aarch64__)
#include <arm_neon.h>
#define STORM_HAS_NEON 1
#elif defined(_M_X64) || defined(__x86_64__) || defined(__SSE2__)
#include <emmintrin.h>
#define STORM_HAS_SSE2 1
#endif
#include "storm_internal.hpp"
#include "libretro.h"

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <unordered_map>

#ifdef _WIN32
#include <windows.h>
#else
#include <dirent.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <unistd.h>
#ifndef MFD_CLOEXEC
#define MFD_CLOEXEC 0x0001U
#endif
#endif

namespace storm {

namespace {

struct JitAllocInfo {
    size_t size = 0;
    void* rw_ptr = nullptr;
    int fd = -1;
};

std::mutex g_jit_mu;
std::unordered_map<void*, JitAllocInfo> g_jit_allocs;
std::atomic<size_t> g_jit_total_bytes{0};
std::atomic<size_t> g_jit_budget_bytes{128u * 1024u * 1024u};

std::mutex g_comp_state_mu;
std::unordered_map<const StormSaturnContext*, CompilerConfig> g_comp_states;

size_t get_page_size() {
#ifdef _WIN32
    SYSTEM_INFO si{};
    GetSystemInfo(&si);
    return si.dwPageSize > 0 ? static_cast<size_t>(si.dwPageSize) : 4096u;
#else
    long ps = sysconf(_SC_PAGESIZE);
    return ps > 0 ? static_cast<size_t>(ps) : 4096u;
#endif
}

size_t align_up_page(size_t n) {
    const size_t ps = get_page_size();
    return (n + ps - 1u) & ~(ps - 1u);
}

void push_unique_core(std::vector<int32_t>& out, int32_t core_id) {
    if (core_id < STORM_SATURN_CORE_EMIR || core_id > STORM_SATURN_CORE_YABAUSE) {
        return;
    }
    if (std::find(out.begin(), out.end(), core_id) == out.end()) {
        out.push_back(core_id);
    }
}

} // namespace

void storm_jit_set_cache_budget_mb(int32_t cache_mb) {
    const int32_t clamped = std::clamp<int32_t>(cache_mb, 16, 512);
    g_jit_budget_bytes.store(static_cast<size_t>(clamped) * 1024u * 1024u, std::memory_order_relaxed);
}

size_t storm_jit_current_allocated_bytes() {
    return g_jit_total_bytes.load(std::memory_order_relaxed);
}

void* storm_jit_exec_mem_alloc(size_t size, unsigned* out_mode, void** out_rw) {
    if (out_mode) *out_mode = RETRO_EXEC_MEM_MODE_UNAVAILABLE;
    if (out_rw) *out_rw = nullptr;
    if (size == 0) return nullptr;

    const size_t aligned = align_up_page(size);
    const size_t budget = std::max<size_t>(g_jit_budget_bytes.load(std::memory_order_relaxed), 64u * 1024u * 1024u);
    {
        std::lock_guard<std::mutex> lock(g_jit_mu);
        const size_t cur = g_jit_total_bytes.load(std::memory_order_relaxed);
        if (aligned > budget || cur + aligned > budget) {
            return nullptr;
        }
        g_jit_total_bytes.store(cur + aligned, std::memory_order_relaxed);
    }

    void* ptr = nullptr;
    void* rw_ptr = nullptr;
    int alloc_fd = -1;
    unsigned mode = RETRO_EXEC_MEM_MODE_UNAVAILABLE;

#ifdef _WIN32
    ptr = VirtualAlloc(nullptr, aligned, MEM_COMMIT | MEM_RESERVE, PAGE_EXECUTE_READWRITE);
    if (ptr) {
        rw_ptr = ptr;
        mode = RETRO_EXEC_MEM_MODE_RWX;
    }
#else
    // Strict W^X: prefer dual-mapped memfd_create (separate RW and RX views), never simultaneous RWX (E313).
#if defined(__NR_memfd_create)
    {
        int mfd = static_cast<int>(syscall(__NR_memfd_create, "storm_jit", MFD_CLOEXEC));
        if (mfd >= 0) {
            if (ftruncate(mfd, static_cast<off_t>(aligned)) == 0) {
                void* rx_map = mmap(nullptr, aligned, PROT_READ | PROT_EXEC, MAP_SHARED, mfd, 0);
                void* rw_map = mmap(nullptr, aligned, PROT_READ | PROT_WRITE, MAP_SHARED, mfd, 0);
                if (rx_map != MAP_FAILED && rx_map != nullptr &&
                    rw_map != MAP_FAILED && rw_map != nullptr) {
                    ptr = rx_map;
                    rw_ptr = rw_map;
                    alloc_fd = mfd;
                    mode = RETRO_EXEC_MEM_MODE_DUAL_MAP;
                } else {
                    if (rx_map != MAP_FAILED && rx_map != nullptr) munmap(rx_map, aligned);
                    if (rw_map != MAP_FAILED && rw_map != nullptr) munmap(rw_map, aligned);
                    close(mfd);
                }
            } else {
                close(mfd);
            }
        }
    }
#endif
    // Strict W^X: do not return RW-only WX_TOGGLE memory without verified RX execution;
    // callers fall back safely to the interpreter when dual-mapped memfd_create is unavailable.
#endif

    if (!ptr) {
        std::lock_guard<std::mutex> lock(g_jit_mu);
        const size_t cur = g_jit_total_bytes.load(std::memory_order_relaxed);
        g_jit_total_bytes.store(cur >= aligned ? (cur - aligned) : 0, std::memory_order_relaxed);
        return nullptr;
    }

    {
        std::lock_guard<std::mutex> lock(g_jit_mu);
        g_jit_allocs[ptr] = JitAllocInfo{aligned, rw_ptr, alloc_fd};
    }
    if (out_mode) *out_mode = mode;
    if (out_rw) *out_rw = rw_ptr;
    return ptr;
}

void storm_jit_exec_mem_free(void* ptr, size_t size) {
    if (!ptr) return;
    void* rx_ptr = ptr;
    void* rw_ptr = nullptr;
    int alloc_fd = -1;
    size_t freed_bytes = size > 0 ? align_up_page(size) : 0;
    {
        std::lock_guard<std::mutex> lock(g_jit_mu);
        auto it = g_jit_allocs.find(ptr);
        if (it == g_jit_allocs.end()) {
            for (auto scan = g_jit_allocs.begin(); scan != g_jit_allocs.end(); ++scan) {
                if (scan->second.rw_ptr == ptr) {
                    it = scan;
                    break;
                }
            }
        }
        if (it != g_jit_allocs.end()) {
            rx_ptr = it->first;
            freed_bytes = it->second.size;
            rw_ptr = it->second.rw_ptr;
            alloc_fd = it->second.fd;
            g_jit_allocs.erase(it);
        }
        if (freed_bytes > 0) {
            const size_t cur = g_jit_total_bytes.load(std::memory_order_relaxed);
            g_jit_total_bytes.store(cur >= freed_bytes ? (cur - freed_bytes) : 0, std::memory_order_relaxed);
        }
    }
    if (freed_bytes == 0) return;

#ifdef _WIN32
    VirtualFree(rx_ptr, 0, MEM_RELEASE);
#else
    munmap(rx_ptr, freed_bytes);
    if (rw_ptr && rw_ptr != rx_ptr) {
        munmap(rw_ptr, freed_bytes);
    }
    if (alloc_fd >= 0) {
        close(alloc_fd);
    }
#endif
}

void storm_jit_clear_icache(void* ptr, size_t size) {
    if (!ptr || size == 0) return;
#ifdef _WIN32
    FlushInstructionCache(GetCurrentProcess(), ptr, size);
#elif defined(__GNUC__) || defined(__clang__)
    __builtin___clear_cache(static_cast<char*>(ptr), static_cast<char*>(ptr) + size);
#endif
}

bool storm_jit_probe_wx_executable() {
    static std::atomic<int> cached{-1};
    int val = cached.load(std::memory_order_acquire);
    if (val >= 0) return val == 1;

    unsigned mode = RETRO_EXEC_MEM_MODE_UNAVAILABLE;
    void* rw = nullptr;
    const size_t ps = get_page_size();
    void* rx = storm_jit_exec_mem_alloc(ps, &mode, &rw);
    bool ok = (rx != nullptr && rw != nullptr &&
               mode != RETRO_EXEC_MEM_MODE_UNAVAILABLE &&
               mode != RETRO_EXEC_MEM_MODE_WX_TOGGLE);
#if defined(__aarch64__)
    if (ok) {
        auto* code = static_cast<uint32_t*>(rw);
        code[0] = 0x52800540u; // MOV W0, #42
        code[1] = 0xD65F03C0u; // RET
        storm_jit_clear_icache(rw, 8);
        if (rx != rw) {
            storm_jit_clear_icache(rx, 8);
        }
        using ProbeFn = int (*)();
        ok = (reinterpret_cast<ProbeFn>(rx)() == 42);
    }
#endif
    if (rx) {
        storm_jit_exec_mem_free(rx, ps);
    }
    cached.store(ok ? 1 : 0, std::memory_order_release);
    return ok;
}

CoreFallbackPlan plan_core_fallback(const DiscPlanInput& input) {
    CoreFallbackPlan plan;
    const bool has_any_real_bios =
        input.has_jp_bios || input.has_us_eu_bios || input.has_generic_bios;
    const bool stv_mode = (input.console_model == STORM_SATURN_CONSOLE_SEGA_STV) || input.is_stv_disc;
    const bool need_hw_enhancements = (input.internal_resolution > 1) || input.widescreen_16_9;
    const bool prefer_hle = !has_any_real_bios || input.force_hle_bios;
    plan.require_hle_fallback = !has_any_real_bios;

#if defined(__ANDROID__) || defined(ANDROID)
    constexpr bool is_android = true;
#else
    constexpr bool is_android = false;
#endif

    // If caller selected a specific core explicitly, try it first unless it cannot run
    // without BIOS when no BIOS exists (still keep it if explicit, then fall back to HLE).
    const bool is_unified = (input.requested_core_id == STORM_SATURN_CORE_UNIFIED) ||
                            (input.requested_core_id == STORM_SATURN_CORE_YMIR_STANDALONE);

    if (!is_unified) {
        if (prefer_hle &&
            (input.requested_core_id == STORM_SATURN_CORE_EMIR ||
             input.requested_core_id == STORM_SATURN_CORE_BEETLE)) {
            // Put HLE-capable cores first when no real BIOS is present so the game boots cleanly
            if (is_android) {
                push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
            } else {
                push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
                push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
            }
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
            push_unique_core(plan.core_chain, input.requested_core_id);
        } else {
            push_unique_core(plan.core_chain, input.requested_core_id);
        }
    }

    (void)need_hw_enhancements;
    if (stv_mode) {
        if (!is_android) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
        }
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
    } else if (prefer_hle) {
        if (is_android) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        } else {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        }
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
        if (has_any_real_bios) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
        }
    } else if (input.exec_profile == STORM_SATURN_EXEC_PERFORMANCE_HW || input.widescreen_16_9) {
        if (is_android) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        } else {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        }
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
    } else if (input.exec_profile == STORM_SATURN_EXEC_YMIR_THREADED) {
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        if (!is_android) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
        }
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
    } else if (input.exec_profile == STORM_SATURN_EXEC_ACCURACY_SW_JIT) {
        // ACCURACY_SW_JIT with real BIOS: Beetle JIT -> Ymir -> YabaSanshiro -> Kronos -> Yabause
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        if (!is_android) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
        }
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
    } else {
#if defined(__ANDROID__) && defined(__aarch64__)
        // AUTO_HYBRID with real BIOS on Android ARM64:
        // Use Beetle Saturn (AArch64 SH-2+SCSP+SCU JIT + accurate VDP1/VDP2 sprites) at 1x native;
        // use YabaSanshiro (GLES3 HW upscale) when resolution > 1x or widescreen 16:9 is requested.
        if (need_hw_enhancements) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
        } else {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        }
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
#else
        // x86_64 / Win64 AUTO_HYBRID and default with real BIOS: Beetle JIT -> Ymir -> YabaSanshiro -> Kronos -> Yabause
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
        if (!is_android) {
            push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
        }
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);
#endif
    }

    // Ensure all packaged cores appear as ultimate fallbacks (skip Kronos on Android when absent from jniLibs)
    push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABASANSHIRO);
    if (!is_android) {
        push_unique_core(plan.core_chain, STORM_SATURN_CORE_KRONOS);
    }
    push_unique_core(plan.core_chain, STORM_SATURN_CORE_BEETLE);
    push_unique_core(plan.core_chain, STORM_SATURN_CORE_EMIR);
    push_unique_core(plan.core_chain, STORM_SATURN_CORE_YABAUSE);

    if (input.is_chd) {
        // Move Yabause to the end for CHD discs (older yabause_libretro lacks CHD support)
        auto it = std::find(plan.core_chain.begin(), plan.core_chain.end(), STORM_SATURN_CORE_YABAUSE);
        if (it != plan.core_chain.end()) {
            plan.core_chain.erase(it);
            plan.core_chain.push_back(STORM_SATURN_CORE_YABAUSE);
        }
    }

    return plan;
}

const char* ymir_nearest_clock_str(int32_t overclock_pct) {
    static constexpr int32_t kSteps[] = { 50, 75, 100, 125, 150, 200 };
    static const char* const kLabels[] = { "50", "75", "100", "125", "150", "200" };
    int best_idx = 2;
    int32_t best_diff = 1000;
    for (int i = 0; i < 6; ++i) {
        int32_t d = std::abs(overclock_pct - kSteps[i]);
        if (d < best_diff) {
            best_diff = d;
            best_idx = i;
        }
    }
    return kLabels[best_idx];
}

std::string format_compiler_telemetry(int32_t active_core_id,
                                      const CompilerConfig& cfg,
                                      bool wx_jit_capable,
                                      bool game_loaded) {
    const int32_t eff_mode = (cfg.compiler_mode == STORM_COMPILER_AUTO)
                                 ? STORM_COMPILER_PERFORMANCE
                                 : std::clamp(cfg.compiler_mode,
                                              static_cast<int32_t>(STORM_COMPILER_COMPATIBILITY),
                                              static_cast<int32_t>(STORM_COMPILER_ULTRA));
    const bool jit_allowed = cfg.storm_compiler_enabled &&
                             eff_mode != STORM_COMPILER_COMPATIBILITY &&
                             wx_jit_capable;
    const bool high_speed = (eff_mode >= STORM_COMPILER_PERFORMANCE);
    const char* mode_tag = "Auto";
    switch (cfg.compiler_mode) {
        case STORM_COMPILER_COMPATIBILITY: mode_tag = "Compatibility"; break;
        case STORM_COMPILER_BALANCED:      mode_tag = "Balanced"; break;
        case STORM_COMPILER_PERFORMANCE:   mode_tag = "Performance"; break;
        case STORM_COMPILER_ULTRA:         mode_tag = "Ultra"; break;
        case STORM_COMPILER_AUTO:
        default:                           mode_tag = "Auto"; break;
    }
    const char* cd_tag = (cfg.fast_cd >= 2 || high_speed) ? "8x CD"
                       : (eff_mode == STORM_COMPILER_BALANCED || cfg.fast_cd == 1 ? "4x CD" : "2x CD");

    std::string out = std::string("STORM CORE | ") + mode_tag;
    if (jit_allowed) {
        out += " | SH-2 JIT";
    } else {
        out += " | Interpreter";
    }
    if (eff_mode == STORM_COMPILER_COMPATIBILITY || !jit_allowed) {
        out += " | Full Cache";
    } else if (eff_mode == STORM_COMPILER_BALANCED) {
        out += " | Data Cache";
    } else {
        out += " | Fast Cache";
    }
    if (cfg.threaded_vdp && cfg.threaded_scsp) {
        out += " | VDP1+SCSP";
    } else if (cfg.threaded_vdp) {
        out += " | VDP1 MT";
    } else if (cfg.threaded_scsp) {
        out += " | SCSP MT";
    }
    if (!cfg.hardcore_mode && cfg.sh2_overclock_pct != 100) {
        out += " | ";
        out += ymir_nearest_clock_str(cfg.sh2_overclock_pct);
        out += "% SH2";
    }
    out += " | ";
    out += cd_tag;
    if (cfg.console_model == STORM_SATURN_CONSOLE_SEGA_STV) {
        out += " | ST-V";
    }
    if (!game_loaded && active_core_id == STORM_SATURN_CORE_UNIFIED) {
        out += " | Standby";
    }
    return out;
}

CompilerConfig get_compiler_state(const StormSaturnContext* ctx) {
    std::lock_guard<std::mutex> lock(g_comp_state_mu);
    auto it = g_comp_states.find(ctx);
    if (it != g_comp_states.end()) {
        return it->second;
    }
    return CompilerConfig{};
}

void set_compiler_state(const StormSaturnContext* ctx, const CompilerConfig& cfg) {
    if (!ctx) return;
    std::lock_guard<std::mutex> lock(g_comp_state_mu);
    g_comp_states[ctx] = cfg;
}

void erase_compiler_state(const StormSaturnContext* ctx) {
    if (!ctx) return;
    std::lock_guard<std::mutex> lock(g_comp_state_mu);
    g_comp_states.erase(ctx);
}

bool is_stv_disc_or_rom(const char* disc_path, const StormSaturnDiscInfo* disc_info) {
    if (disc_path && disc_path[0]) {
        std::string ext = storm_ext_lower(disc_path);
        if (ext == ".zip" || ext == ".7z") {
            return true;
        }
        std::string lower = storm_to_lower(disc_path);
        if (lower.find("stvbios") != std::string::npos || lower.find("stv") != std::string::npos) {
            // Only treat .zip/.bin arcade sets as ST-V unless header says SEGA ST-V
            if (ext == ".zip") return true;
        }
    }
    if (disc_info) {
        std::string pid = storm_to_lower(disc_info->product_id);
        std::string ttl = storm_to_lower(disc_info->title);
        if (pid.find("st-v") != std::string::npos || ttl.find("st-v") != std::string::npos) {
            return true;
        }
    }
    return false;
}

const char* storm_saturn_detect_simd_backend(bool* out_hw_simd) {
#if defined(__AVX2__)
    if (out_hw_simd) *out_hw_simd = true;
    return "x86_64 AVX2";
#elif defined(__aarch64__)
    if (out_hw_simd) *out_hw_simd = true;
    return "ARM64 NEON";
#elif defined(STORM_HAS_NEON)
    if (out_hw_simd) *out_hw_simd = true;
    return "ARM NEON";
#elif defined(STORM_HAS_SSE2)
    if (out_hw_simd) *out_hw_simd = true;
    return "x86_64 SSE2";
#else
    if (out_hw_simd) *out_hw_simd = false;
    return "Scalar";
#endif
}

void storm_saturn_swizzle_rgba_to_bgra_scalar(const uint32_t* src, uint32_t* dst, int count) {
    for (int x = 0; x < count; ++x) {
        const uint32_t p = src[x];
        dst[x] = (p & 0xFF00FF00u) | ((p & 0x00FF0000u) >> 16u) | ((p & 0x000000FFu) << 16u);
    }
}

void storm_saturn_swizzle_rgba_to_bgra(const uint32_t* src, uint32_t* dst, int count, bool use_simd) {
    if (!src || !dst || count <= 0) return;
    int x = 0;
    if (use_simd) {
#if defined(__AVX2__)
        const __m256i shuf = _mm256_setr_epi8(
            2, 1, 0, 3,  6, 5, 4, 7,  10, 9, 8, 11,  14, 13, 12, 15,
            2, 1, 0, 3,  6, 5, 4, 7,  10, 9, 8, 11,  14, 13, 12, 15);
        for (; x + 8 <= count; x += 8) {
            const __m256i v = _mm256_loadu_si256(reinterpret_cast<const __m256i*>(src + x));
            _mm256_storeu_si256(reinterpret_cast<__m256i*>(dst + x), _mm256_shuffle_epi8(v, shuf));
        }
#elif defined(__ARM_NEON) || defined(__aarch64__)
        for (; x + 16 <= count; x += 16) {
            uint8x16x4_t px = vld4q_u8(reinterpret_cast<const uint8_t*>(src + x));
            uint8x16_t tmp = px.val[0];
            px.val[0] = px.val[2];
            px.val[2] = tmp;
            vst4q_u8(reinterpret_cast<uint8_t*>(dst + x), px);
        }
#elif defined(STORM_HAS_SSE2)
        const __m128i mask_ga = _mm_set1_epi32(static_cast<int>(0xFF00FF00u));
        const __m128i mask_r  = _mm_set1_epi32(0x000000FF);
        const __m128i mask_b  = _mm_set1_epi32(0x00FF0000);
        for (; x + 4 <= count; x += 4) {
            const __m128i v = _mm_loadu_si128(reinterpret_cast<const __m128i*>(src + x));
            const __m128i out = _mm_or_si128(
                _mm_and_si128(v, mask_ga),
                _mm_or_si128(_mm_slli_epi32(_mm_and_si128(v, mask_r), 16),
                             _mm_srli_epi32(_mm_and_si128(v, mask_b), 16)));
            _mm_storeu_si128(reinterpret_cast<__m128i*>(dst + x), out);
        }
#endif
    }
    if (x < count) {
        storm_saturn_swizzle_rgba_to_bgra_scalar(src + x, dst + x, count - x);
    }
}

void storm_saturn_blit_xrgb8888_to_rgba_scalar(const uint8_t* src, size_t pitch, uint32_t* dst, int w, int h) {
    if (!src || !dst || w <= 0 || h <= 0) return;
    for (int y = 0; y < h; ++y) {
        const uint32_t* srow = reinterpret_cast<const uint32_t*>(src + static_cast<size_t>(y) * pitch);
        uint32_t* drow = dst + static_cast<size_t>(y) * w;
        for (int x = 0; x < w; ++x) {
            const uint32_t p = srow[x];
            drow[x] = 0xFF000000u | ((p & 0xFFu) << 16) | (p & 0xFF00u) | ((p >> 16) & 0xFFu);
        }
    }
}

void storm_saturn_blit_xrgb8888_to_rgba(const uint8_t* src, size_t pitch, uint32_t* dst, int w, int h, bool use_simd) {
    if (!src || !dst || w <= 0 || h <= 0) return;
    if (!use_simd) {
        storm_saturn_blit_xrgb8888_to_rgba_scalar(src, pitch, dst, w, h);
        return;
    }
    for (int y = 0; y < h; ++y) {
        const uint32_t* srow = reinterpret_cast<const uint32_t*>(src + static_cast<size_t>(y) * pitch);
        uint32_t* drow = dst + static_cast<size_t>(y) * w;
        int x = 0;
#if defined(__AVX2__)
        const __m256i shuf = _mm256_setr_epi8(
            2, 1, 0, 3,  6, 5, 4, 7,  10, 9, 8, 11,  14, 13, 12, 15,
            2, 1, 0, 3,  6, 5, 4, 7,  10, 9, 8, 11,  14, 13, 12, 15);
        const __m256i alpha_ff = _mm256_set1_epi32(static_cast<int>(0xFF000000u));
        for (; x + 8 <= w; x += 8) {
            const __m256i v = _mm256_loadu_si256(reinterpret_cast<const __m256i*>(srow + x));
            _mm256_storeu_si256(reinterpret_cast<__m256i*>(drow + x), _mm256_or_si256(_mm256_shuffle_epi8(v, shuf), alpha_ff));
        }
#elif defined(__ARM_NEON) || defined(__aarch64__)
        const uint8x16_t opaque = vdupq_n_u8(0xFFu);
        for (; x + 16 <= w; x += 16) {
            uint8x16x4_t px = vld4q_u8(reinterpret_cast<const uint8_t*>(srow + x));
            uint8x16_t tmp = px.val[0];
            px.val[0] = px.val[2];
            px.val[2] = tmp;
            px.val[3] = opaque;
            vst4q_u8(reinterpret_cast<uint8_t*>(drow + x), px);
        }
#elif defined(STORM_HAS_SSE2)
        const __m128i mask_g = _mm_set1_epi32(0x0000FF00);
        const __m128i mask_r = _mm_set1_epi32(0x000000FF);
        const __m128i mask_b = _mm_set1_epi32(0x00FF0000);
        const __m128i mask_a = _mm_set1_epi32(static_cast<int>(0xFF000000u));
        for (; x + 4 <= w; x += 4) {
            const __m128i v = _mm_loadu_si128(reinterpret_cast<const __m128i*>(srow + x));
            const __m128i out = _mm_or_si128(
                _mm_or_si128(mask_a, _mm_and_si128(v, mask_g)),
                _mm_or_si128(_mm_slli_epi32(_mm_and_si128(v, mask_r), 16),
                             _mm_srli_epi32(_mm_and_si128(v, mask_b), 16)));
            _mm_storeu_si128(reinterpret_cast<__m128i*>(drow + x), out);
        }
#endif
        for (; x < w; ++x) {
            const uint32_t p = srow[x];
            drow[x] = 0xFF000000u | ((p & 0xFFu) << 16) | (p & 0xFF00u) | ((p >> 16) & 0xFFu);
        }
    }
}

void storm_saturn_upscale_nearest_scalar(const uint32_t* src, int sw, int sh, int scale, uint32_t* dst, int dst_stride_px) {
    if (!src || !dst || sw <= 0 || sh <= 0 || scale <= 0) return;
    if (dst_stride_px < sw * scale) dst_stride_px = sw * scale;
    const size_t row_bytes = static_cast<size_t>(sw * scale) * sizeof(uint32_t);
    for (int y = 0; y < sh; ++y) {
        const uint32_t* srow = src + static_cast<size_t>(y) * sw;
        uint32_t* drow0 = dst + static_cast<size_t>(y * scale) * dst_stride_px;
        for (int x = 0; x < sw; ++x) {
            const uint32_t c = srow[x];
            for (int sx = 0; sx < scale; ++sx) drow0[x * scale + sx] = c;
        }
        for (int sy = 1; sy < scale; ++sy) std::memcpy(drow0 + static_cast<size_t>(sy) * dst_stride_px, drow0, row_bytes);
    }
}

void storm_saturn_upscale_nearest(const uint32_t* src, int sw, int sh, int scale, uint32_t* dst, int dst_stride_px, bool use_simd) {
    if (!src || !dst || sw <= 0 || sh <= 0 || scale <= 0) return;
    if (!use_simd || (scale != 2 && scale != 4)) {
        storm_saturn_upscale_nearest_scalar(src, sw, sh, scale, dst, dst_stride_px);
        return;
    }
    if (dst_stride_px < sw * scale) dst_stride_px = sw * scale;
    const size_t row_bytes = static_cast<size_t>(sw * scale) * sizeof(uint32_t);
    for (int y = 0; y < sh; ++y) {
        const uint32_t* srow = src + static_cast<size_t>(y) * sw;
        uint32_t* drow0 = dst + static_cast<size_t>(y * scale) * dst_stride_px;
        int x = 0;
        if (scale == 2) {
#if defined(__AVX2__)
            for (; x + 8 <= sw; x += 8) {
                const __m256i v = _mm256_loadu_si256(reinterpret_cast<const __m256i*>(srow + x));
                const __m256i p = _mm256_permute4x64_epi64(v, 0xD8);
                _mm256_storeu_si256(reinterpret_cast<__m256i*>(drow0 + x * 2 + 0), _mm256_unpacklo_epi32(p, p));
                _mm256_storeu_si256(reinterpret_cast<__m256i*>(drow0 + x * 2 + 8), _mm256_unpackhi_epi32(p, p));
            }
#elif defined(__ARM_NEON) || defined(__aarch64__)
            for (; x + 4 <= sw; x += 4) {
                const uint32x4_t v = vld1q_u32(srow + x);
                const uint32x4x2_t z = vzipq_u32(v, v);
                vst1q_u32(drow0 + x * 2 + 0, z.val[0]);
                vst1q_u32(drow0 + x * 2 + 4, z.val[1]);
            }
#elif defined(STORM_HAS_SSE2)
            for (; x + 4 <= sw; x += 4) {
                const __m128i v = _mm_loadu_si128(reinterpret_cast<const __m128i*>(srow + x));
                _mm_storeu_si128(reinterpret_cast<__m128i*>(drow0 + x * 2 + 0), _mm_unpacklo_epi32(v, v));
                _mm_storeu_si128(reinterpret_cast<__m128i*>(drow0 + x * 2 + 4), _mm_unpackhi_epi32(v, v));
            }
#endif
            for (; x < sw; ++x) {
                const uint32_t c = srow[x];
                drow0[x * 2 + 0] = c;
                drow0[x * 2 + 1] = c;
            }
            std::memcpy(drow0 + dst_stride_px, drow0, row_bytes);
        } else { // scale == 4
#if defined(__AVX2__)
            for (; x + 2 <= sw; x += 2) {
                const __m256i a = _mm256_set1_epi32(static_cast<int>(srow[x]));
                const __m256i b = _mm256_set1_epi32(static_cast<int>(srow[x + 1]));
                _mm256_storeu_si256(reinterpret_cast<__m256i*>(drow0 + x * 4), _mm256_permute2x128_si256(a, b, 0x20));
            }
#elif defined(__ARM_NEON) || defined(__aarch64__)
            for (; x < sw; ++x) vst1q_u32(drow0 + x * 4, vdupq_n_u32(srow[x]));
#elif defined(STORM_HAS_SSE2)
            for (; x < sw; ++x) _mm_storeu_si128(reinterpret_cast<__m128i*>(drow0 + x * 4), _mm_set1_epi32(static_cast<int>(srow[x])));
#endif
            for (; x < sw; ++x) {
                const uint32_t c = srow[x];
                drow0[x * 4 + 0] = c; drow0[x * 4 + 1] = c; drow0[x * 4 + 2] = c; drow0[x * 4 + 3] = c;
            }
            for (int sy = 1; sy < 4; ++sy) std::memcpy(drow0 + static_cast<size_t>(sy) * dst_stride_px, drow0, row_bytes);
        }
    }
}

} // namespace storm


namespace storm {
namespace simd {

// E313: Bit-exact SIMD primitives (ARM64 NEON / x86_64 SSE2 / scalar fallback)
void xor_block_64(const uint8_t* a, const uint8_t* b, uint8_t* out, size_t bytes) {
    size_t i = 0;
#if defined(STORM_HAS_NEON)
    for (; i + 16 <= bytes; i += 16) {
        const uint8x16_t va = vld1q_u8(a + i);
        const uint8x16_t vb = vld1q_u8(b + i);
        vst1q_u8(out + i, veorq_u8(va, vb));
    }
#elif defined(STORM_HAS_SSE2)
    for (; i + 16 <= bytes; i += 16) {
        const __m128i va = _mm_loadu_si128(reinterpret_cast<const __m128i*>(a + i));
        const __m128i vb = _mm_loadu_si128(reinterpret_cast<const __m128i*>(b + i));
        _mm_storeu_si128(reinterpret_cast<__m128i*>(out + i), _mm_xor_si128(va, vb));
    }
#endif
    for (; i < bytes; ++i) {
        out[i] = static_cast<uint8_t>(a[i] ^ b[i]);
    }
}

void lut16_remap(const uint8_t lut[16], const uint8_t* idx, uint8_t* out, size_t count) {
    size_t i = 0;
#if defined(STORM_HAS_NEON)
    const uint8x16_t vtbl = vld1q_u8(lut);
    for (; i + 16 <= count; i += 16) {
        const uint8x16_t vi = vld1q_u8(idx + i);
        const uint8x16_t vm = vandq_u8(vi, vdupq_n_u8(0x0F));
        vst1q_u8(out + i, vqtbl1q_u8(vtbl, vm));
    }
#endif
    for (; i < count; ++i) {
        out[i] = lut[idx[i] & 0x0F];
    }
}

uint32_t max_u32(const uint32_t* vals, size_t count) {
    uint32_t best = 0;
    size_t i = 0;
#if defined(STORM_HAS_NEON)
    uint32x4_t vmax = vdupq_n_u32(0);
    for (; i + 4 <= count; i += 4) {
        vmax = vmaxq_u32(vmax, vld1q_u32(vals + i));
    }
    best = vmaxvq_u32(vmax);
#endif
    for (; i < count; ++i) {
        if (vals[i] > best) best = vals[i];
    }
    return best;
}

} // namespace simd
} // namespace storm
