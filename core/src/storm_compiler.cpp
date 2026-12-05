#include "storm_compiler.h"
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

bool bytes_contain_ascii_ci(const uint8_t* data, size_t len, const char* needle) {
    if (!data || !needle || !needle[0]) return false;
    const size_t nlen = std::strlen(needle);
    if (len < nlen) return false;
    for (size_t i = 0; i + nlen <= len; ++i) {
        bool match = true;
        for (size_t j = 0; j < nlen; ++j) {
            char a = static_cast<char>(std::tolower(static_cast<unsigned char>(data[i + j])));
            char b = static_cast<char>(std::tolower(static_cast<unsigned char>(needle[j])));
            if (a != b) {
                match = false;
                break;
            }
        }
        if (match) return true;
    }
    return false;
}

bool copy_file_if_present(const std::string& src_path, const std::string& dst_path) {
    const uint64_t src_sz = storm_file_size_utf8(src_path.c_str());
    if (src_sz == 0) return false;
    if (storm_file_size_utf8(dst_path.c_str()) == src_sz) {
        return true;
    }
    std::vector<uint8_t> bytes;
    if (!storm_read_file_bytes(src_path.c_str(), bytes) || bytes.empty()) return false;
    return storm_write_file_bytes(dst_path.c_str(), bytes.data(), bytes.size());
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
    ptr = mmap(nullptr, aligned, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (ptr != MAP_FAILED && ptr != nullptr) {
        rw_ptr = ptr;
        mode = RETRO_EXEC_MEM_MODE_RWX;
    } else {
        ptr = mmap(nullptr, aligned, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
        if (ptr != MAP_FAILED && ptr != nullptr &&
            mprotect(ptr, aligned, PROT_READ | PROT_WRITE | PROT_EXEC) == 0) {
            rw_ptr = ptr;
            mode = RETRO_EXEC_MEM_MODE_RWX;
        } else {
            if (ptr != MAP_FAILED && ptr != nullptr) {
                munmap(ptr, aligned);
            }
            ptr = nullptr;
        }
    }

#if defined(__NR_memfd_create)
    if (!ptr) {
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
        input.has_jp_bios || input.has_us_eu_bios || input.has_generic_bios || input.has_vsaturn_bios;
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
    const bool jit_allowed = cfg.storm_compiler_enabled &&
                             cfg.compiler_mode != STORM_COMPILER_SAFE_INTERPRETER &&
                             wx_jit_capable;
    const bool turbo = (cfg.compiler_mode >= STORM_COMPILER_TURBO_COMPILER);
    const char* cd_tag = (cfg.fast_cd || turbo) ? "8x CD"
                       : (cfg.compiler_mode == STORM_COMPILER_BALANCED_JIT ? "4x CD" : "2x CD");

    std::string out;
    switch (active_core_id) {
        case STORM_SATURN_CORE_BEETLE: {
            out = jit_allowed ? "Beetle JIT | SH2+SCSP+SCU JIT" : "Beetle Interpreter";
            if (cfg.compiler_mode == STORM_COMPILER_SAFE_INTERPRETER || !jit_allowed) {
                out += " | Full Cache";
            } else if (cfg.compiler_mode == STORM_COMPILER_BALANCED_JIT) {
                out += " | Data Cache";
            } else {
                out += " | Fast Cache";
            }
            out += " | ";
            out += cd_tag;
            break;
        }
        case STORM_SATURN_CORE_EMIR: {
            out = cfg.threaded_vdp ? "STORM Threaded" : "STORM Sync";
            if (cfg.threaded_vdp && cfg.threaded_scsp) {
                out += " | VDP1+VDP2+SCSP";
            } else if (cfg.threaded_vdp) {
                out += " | VDP1+VDP2";
            } else if (cfg.threaded_scsp) {
                out += " | SCSP";
            }
            if (!cfg.hardcore_mode && cfg.sh2_overclock_pct != 100) {
                out += " | ";
                out += ymir_nearest_clock_str(cfg.sh2_overclock_pct);
                out += "% SH2";
            }
            out += " | ";
            out += cd_tag;
            break;
        }
        case STORM_SATURN_CORE_YABASANSHIRO: {
            out = jit_allowed ? "YabaSanshiro Dynarec" : "YabaSanshiro Interpreter";
            if (cfg.rbg_compute) out += " | RBG Compute";
            if (cfg.threaded_vdp) out += " | MT VDP";
            break;
        }
        case STORM_SATURN_CORE_KRONOS: {
            out = "Kronos OpenGL";
            if (cfg.console_model == STORM_SATURN_CONSOLE_SEGA_STV) {
                out += " | ST-V Arcade";
            } else if (cfg.rbg_compute) {
                out += " | Compute";
            }
            if (cfg.threaded_vdp) out += " | MT";
            break;
        }
        case STORM_SATURN_CORE_YABAUSE: {
            out = "Yabause SW";
            out += cfg.threaded_vdp ? (turbo ? " | 4 Threads" : " | 2 Threads") : " | 1 Thread";
            break;
        }
        default: {
            out = "Unified Auto";
            if (jit_allowed) out += " | JIT Ready";
            break;
        }
    }
    if (cfg.console_model == STORM_SATURN_CONSOLE_VICTOR_VSATURN) {
        out += " | V-Saturn";
    } else if (cfg.console_model == STORM_SATURN_CONSOLE_SEGA_STV &&
               active_core_id != STORM_SATURN_CORE_KRONOS) {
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

std::string find_vsaturn_bios_file(const char* system_dir) {
    if (!system_dir || !system_dir[0]) return {};
    static const char* const kCandidates[] = {
        "vsaturn_bios.bin",
        "vsaturn.bin",
        "mpr-17940.bin",
        "jvc_vsaturn.bin",
    };
    std::string dir(system_dir);
    for (const char* name : kCandidates) {
        std::string full = storm_join_path(dir, name);
        if (storm_file_size_utf8(full.c_str()) >= 512u * 1024u) {
            return full;
        }
    }
    // Also inspect generic/JP BIOS files in case user renamed V-Saturn BIOS
    static const char* const kFallbackScan[] = { "saturn_bios.bin", "sega_101.bin" };
    for (const char* name : kFallbackScan) {
        std::string full = storm_join_path(dir, name);
        std::vector<uint8_t> bytes;
        if (storm_file_size_utf8(full.c_str()) == 512u * 1024u && storm_read_file_bytes(full.c_str(), bytes)) {
            if (bytes_contain_ascii_ci(bytes.data(), bytes.size(), "V-SATURN") ||
                bytes_contain_ascii_ci(bytes.data(), bytes.size(), "VICTOR")) {
                return full;
            }
        }
    }
    return {};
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

std::string prepare_vsaturn_session_dir(const char* system_dir,
                                        const char* save_dir,
                                        const std::string& vsaturn_bios_path) {
    if (vsaturn_bios_path.empty()) return {};
    std::string base_root = (save_dir && save_dir[0]) ? std::string(save_dir)
                          : ((system_dir && system_dir[0]) ? std::string(system_dir) : std::string("."));
    storm_mkdir_utf8(base_root.c_str());
    std::string session_dir = storm_join_path(base_root, ".sys_session_vsaturn");
    storm_mkdir_utf8(session_dir.c_str());

    const uint64_t vsaturn_sz = storm_file_size_utf8(vsaturn_bios_path.c_str());
    if (vsaturn_sz < 512u * 1024u) {
        return {};
    }

    const std::string sega101 = storm_join_path(session_dir, "sega_101.bin");
    const std::string genbios = storm_join_path(session_dir, "saturn_bios.bin");
    const std::string kronos_dir = storm_join_path(session_dir, "kronos");
    const std::string kronos_bios = storm_join_path(kronos_dir, "saturn_bios.bin");

    storm_mkdir_utf8(kronos_dir.c_str());

    const bool need_sega101 = (storm_file_size_utf8(sega101.c_str()) != vsaturn_sz);
    const bool need_genbios = (storm_file_size_utf8(genbios.c_str()) != vsaturn_sz);
    const bool need_kronos = (storm_file_size_utf8(kronos_bios.c_str()) != vsaturn_sz);
    if (need_sega101 || need_genbios || need_kronos) {
        std::vector<uint8_t> v_bytes;
        if (!storm_read_file_bytes(vsaturn_bios_path.c_str(), v_bytes) || v_bytes.size() < 512u * 1024u) {
            return {};
        }
        if (need_sega101 && !storm_write_file_bytes(sega101.c_str(), v_bytes.data(), v_bytes.size())) {
            return {};
        }
        if (need_genbios) {
            storm_write_file_bytes(genbios.c_str(), v_bytes.data(), v_bytes.size());
        }
        if (need_kronos) {
            storm_write_file_bytes(kronos_bios.c_str(), v_bytes.data(), v_bytes.size());
        }
    }

    if (system_dir && system_dir[0]) {
        std::string sdir(system_dir);
        static const char* const kAuxFiles[] = {
            "mpr-17933.bin",
            "mpr-18811-mx.ic1",
            "mpr-19367-mx.ic1",
            "stvbios.zip",
        };
        for (const char* name : kAuxFiles) {
            copy_file_if_present(storm_join_path(sdir, name), storm_join_path(session_dir, name));
        }
        copy_file_if_present(storm_join_path(sdir, "stvbios.zip"), storm_join_path(kronos_dir, "stvbios.zip"));
    }

    return session_dir;
}

} // namespace storm
