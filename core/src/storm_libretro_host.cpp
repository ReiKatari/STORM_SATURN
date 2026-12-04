#include "storm_saturn_core.h"
#include "storm_compiler.h"
#include "storm_internal.hpp"
#include "storm_perf_policy.hpp"
#include "../jni/storm_postprocess.hpp"

#include <algorithm>
#include <array>
#include <atomic>
#include <cctype>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

#if defined(__aarch64__)
#include <arm_neon.h>
#elif defined(_M_X64) || defined(__x86_64__)
#include <emmintrin.h>
#if defined(_MSC_VER)
#include <intrin.h>
#include <tmmintrin.h>
#elif defined(__SSSE3__)
#include <tmmintrin.h>
#endif
#endif

#ifdef _WIN32
#include <windows.h>
#include <GL/gl.h>
#else
#include <dlfcn.h>
#ifdef __ANDROID__
#include <android/log.h>
#endif
#include <sys/resource.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl3.h>
#endif

namespace storm {

#ifdef ANDROID
bool vk_configure_driver(int mode, const std::string& driver_path,
                         const std::string& hook_dir, const std::string& tmp_dir);
#endif

namespace {

static thread_local StormSaturnContext* tls_active_ctx = nullptr;
static std::atomic<StormSaturnContext*> g_active_ctx{nullptr};

static inline StormSaturnContext* active_ctx_or_global() {
    StormSaturnContext* c = tls_active_ctx;
    return c ? c : g_active_ctx.load(std::memory_order_acquire);
}

static inline void sync_audio_atomics(StormSaturnContext* ctx) {
    if (!ctx) return;
    ctx->audio_sample_rate_atomic.store(ctx->source_sample_rate, std::memory_order_relaxed);
    ctx->audio_ff_mult_atomic.store(ctx->fast_forward_mult, std::memory_order_relaxed);
    ctx->audio_master_vol_atomic.store(ctx->cfg.master_volume, std::memory_order_relaxed);
    ctx->audio_interp_mode_atomic.store(ctx->cfg.audio_interp_mode, std::memory_order_relaxed);
}

// Lock-free per-context live input state so UI thread never touches core_mu
struct FastInputSlot {
    std::atomic<uintptr_t> owner{0};
    std::atomic<uint32_t> keys[2]{};
    std::atomic<uint64_t> analog[2]{};
};

constexpr size_t kMaxFastInputSlots = 16;
std::array<FastInputSlot, kMaxFastInputSlots> g_fast_inputs{};

inline uint64_t pack_analog(int16_t lx, int16_t ly, uint16_t lt, uint16_t rt) {
    return (static_cast<uint64_t>(static_cast<uint16_t>(lx))) |
           (static_cast<uint64_t>(static_cast<uint16_t>(ly)) << 16) |
           (static_cast<uint64_t>(lt) << 32) |
           (static_cast<uint64_t>(rt) << 48);
}

inline void unpack_analog(uint64_t packed, int16_t& lx, int16_t& ly, uint16_t& lt, uint16_t& rt) {
    lx = static_cast<int16_t>(static_cast<uint16_t>(packed & 0xFFFFu));
    ly = static_cast<int16_t>(static_cast<uint16_t>((packed >> 16) & 0xFFFFu));
    lt = static_cast<uint16_t>((packed >> 32) & 0xFFFFu);
    rt = static_cast<uint16_t>((packed >> 48) & 0xFFFFu);
}

FastInputSlot* register_fast_input(const StormSaturnContext* ctx) {
    const uintptr_t key = reinterpret_cast<uintptr_t>(ctx);
    for (auto& slot : g_fast_inputs) {
        uintptr_t expected = 0;
        if (slot.owner.compare_exchange_strong(expected, key, std::memory_order_acq_rel)) {
            slot.keys[0].store(0, std::memory_order_relaxed);
            slot.keys[1].store(0, std::memory_order_relaxed);
            slot.analog[0].store(0, std::memory_order_relaxed);
            slot.analog[1].store(0, std::memory_order_relaxed);
            return &slot;
        }
    }
    return nullptr;
}

void unregister_fast_input(const StormSaturnContext* ctx) {
    const uintptr_t key = reinterpret_cast<uintptr_t>(ctx);
    for (auto& slot : g_fast_inputs) {
        if (slot.owner.load(std::memory_order_acquire) == key) {
            slot.owner.store(0, std::memory_order_release);
            return;
        }
    }
}

FastInputSlot* find_fast_input(const StormSaturnContext* ctx) {
    const uintptr_t key = reinterpret_cast<uintptr_t>(ctx);
    for (auto& slot : g_fast_inputs) {
        if (slot.owner.load(std::memory_order_acquire) == key) {
            return &slot;
        }
    }
    return nullptr;
}

// Per-context RETRO_ENVIRONMENT_EXEC_MEM_ALLOC tracking
std::mutex g_ctx_jit_mu;
std::unordered_map<const StormSaturnContext*, std::vector<std::pair<void*, size_t>>> g_ctx_jit_blocks;

void track_ctx_exec_mem(const StormSaturnContext* ctx, void* rx, size_t sz) {
    if (!ctx || !rx) return;
    std::lock_guard<std::mutex> lock(g_ctx_jit_mu);
    g_ctx_jit_blocks[ctx].emplace_back(rx, sz);
}

void untrack_and_free_ctx_exec_mem(const StormSaturnContext* ctx, void* rx) {
    if (!ctx || !rx) return;
    size_t sz = 0;
    {
        std::lock_guard<std::mutex> lock(g_ctx_jit_mu);
        auto it = g_ctx_jit_blocks.find(ctx);
        if (it != g_ctx_jit_blocks.end()) {
            auto& vec = it->second;
            for (size_t i = 0; i < vec.size(); ++i) {
                if (vec[i].first == rx) {
                    sz = vec[i].second;
                    vec.erase(vec.begin() + static_cast<ptrdiff_t>(i));
                    break;
                }
            }
        }
    }
    storm_jit_exec_mem_free(rx, sz);
}

void free_all_ctx_exec_mem(const StormSaturnContext* ctx) {
    if (!ctx) return;
    std::vector<std::pair<void*, size_t>> blocks;
    {
        std::lock_guard<std::mutex> lock(g_ctx_jit_mu);
        auto it = g_ctx_jit_blocks.find(ctx);
        if (it != g_ctx_jit_blocks.end()) {
            blocks.swap(it->second);
            g_ctx_jit_blocks.erase(it);
        }
    }
    for (const auto& b : blocks) {
        storm_jit_exec_mem_free(b.first, b.second);
    }
}

struct TlsCtxGuard {
    StormSaturnContext* prev;
    explicit TlsCtxGuard(StormSaturnContext* next) : prev(tls_active_ctx) {
        tls_active_ctx = next;
    }
    ~TlsCtxGuard() {
        tls_active_ctx = prev;
    }
};

static const char* core_filename_for_id(int core_id) {
#ifdef _WIN32
    switch (core_id) {
        case STORM_SATURN_CORE_EMIR:         return "ymir_libretro.dll";
        case STORM_SATURN_CORE_BEETLE:       return "mednafen_saturn_libretro.dll";
        case STORM_SATURN_CORE_YABASANSHIRO: return "yabasanshiro_libretro.dll";
        case STORM_SATURN_CORE_KRONOS:       return "kronos_libretro.dll";
        case STORM_SATURN_CORE_YABAUSE:      return "yabause_libretro.dll";
        default: return nullptr;
    }
#else
    switch (core_id) {
        case STORM_SATURN_CORE_EMIR:         return "libymir_libretro_android.so";
        case STORM_SATURN_CORE_BEETLE:       return "libmednafen_saturn_libretro_android.so";
        case STORM_SATURN_CORE_YABASANSHIRO: return "libyabasanshiro_libretro_android.so";
        case STORM_SATURN_CORE_KRONOS:       return "libkronos_libretro_android.so";
        case STORM_SATURN_CORE_YABAUSE:      return "libyabause_libretro_android.so";
        default: return nullptr;
    }
#endif
}

static const char* fallback_core_name(int core_id) {
    switch (core_id) {
        case STORM_SATURN_CORE_EMIR:         return "STORM Core";
        case STORM_SATURN_CORE_BEETLE:       return "Beetle Saturn";
        case STORM_SATURN_CORE_YABASANSHIRO: return "YabaSanshiro";
        case STORM_SATURN_CORE_KRONOS:       return "Kronos";
        case STORM_SATURN_CORE_YABAUSE:      return "Yabause";
        case STORM_SATURN_CORE_UNIFIED:      return "Unified STORM";
        default: return "Unknown";
    }
}

static bool core_uses_hw_by_default(int core_id) {
    return core_id == STORM_SATURN_CORE_YABASANSHIRO || core_id == STORM_SATURN_CORE_KRONOS;
}

static void* open_dynlib(const std::string& path) {
    if (path.empty()) return nullptr;
#ifdef _WIN32
    int wlen = MultiByteToWideChar(CP_UTF8, 0, path.c_str(), -1, nullptr, 0);
    if (wlen <= 0) return nullptr;
    std::wstring wpath(static_cast<size_t>(wlen), L'\0');
    MultiByteToWideChar(CP_UTF8, 0, path.c_str(), -1, wpath.data(), wlen);
    HMODULE mod = LoadLibraryExW(wpath.c_str(), nullptr, LOAD_WITH_ALTERED_SEARCH_PATH);
    if (!mod) mod = LoadLibraryW(wpath.c_str());
    return reinterpret_cast<void*>(mod);
#else
    return dlopen(path.c_str(), RTLD_NOW | RTLD_LOCAL);
#endif
}

static void close_dynlib(void* handle) {
    if (!handle) return;
#ifdef _WIN32
    FreeLibrary(reinterpret_cast<HMODULE>(handle));
#else
    dlclose(handle);
#endif
}

static void* load_sym(void* handle, const char* name) {
    if (!handle || !name) return nullptr;
#ifdef _WIN32
    return reinterpret_cast<void*>(GetProcAddress(reinterpret_cast<HMODULE>(handle), name));
#else
    return dlsym(handle, name);
#endif
}

template <typename Fn>
static bool bind_sym(void* handle, Fn& fn, const char* name) {
    fn = reinterpret_cast<Fn>(load_sym(handle, name));
    return fn != nullptr;
}

static void log_host_err(const char* msg) {
#ifdef __ANDROID__
    __android_log_print(ANDROID_LOG_ERROR, "StormSaturnCore", "%s", msg ? msg : "unknown error");
#else
    std::fprintf(stderr, "[StormSaturnCore] %s\n", msg ? msg : "unknown error");
#endif
}

static bool has_real_bios_files(const char* system_dir) {
    if (!system_dir || !system_dir[0]) return false;
    static const char* const kBiosNames[] = {
        "sega_101.bin",
        "mpr-17933.bin",
        "saturn_bios.bin",
        "kronos/saturn_bios.bin",
    };
    for (const char* rel : kBiosNames) {
        std::string full = storm_join_path(system_dir, rel);
        if (storm_file_size_utf8(full.c_str()) >= 524288u) {
            return true;
        }
    }
    return false;
}

// Seeds Ymir SMPC persistent state (25-byte struct) when missing or when SMEM/STE clock-set flag is zero,
// bypassing the first-boot Sega Saturn BIOS Date/Time setup loop while syncing the current host timestamp.
static void ensure_smpc_nvram_initialized(const char* save_dir) {
    if (!save_dir || !save_dir[0]) return;
    static const char* const kSmpcFiles[] = {
        "smpc.bin",
        "smpc-jp.bin",
        "smpc-us_eu.bin",
        "smpc-asia.bin",
    };
    for (size_t i = 0; i < sizeof(kSmpcFiles) / sizeof(kSmpcFiles[0]); ++i) {
        std::string path = storm_join_path(save_dir, kSmpcFiles[i]);
        const bool primary = (i == 0);
        std::vector<uint8_t> buf;
        bool exists = storm_file_exists_utf8(path.c_str()) && storm_read_file_bytes(path.c_str(), buf);
        if (!primary && !exists) continue;
        if (exists && buf.size() == 25u && buf[8] != 0u && buf[7] != 0u) {
            continue;
        }
        std::vector<uint8_t> init_buf(25u, 0u);
        if (exists && buf.size() == 25u) {
            init_buf = buf;
        } else {
            // Version = 1 (uint32 LE)
            init_buf[0] = 0x01u;
        }
        if (init_buf[7] == 0u) {
            init_buf[7] = 0x05u; // Initialized Saturn BIOS SMEM state
        }
        init_buf[8] = 0x01u; // STE = 1 (RTC clock already set)
        uint64_t now_ts = static_cast<uint64_t>(std::time(nullptr));
        for (size_t b = 0; b < 8u; ++b) {
            init_buf[17u + b] = static_cast<uint8_t>((now_ts >> (b * 8u)) & 0xFFu);
        }
        storm_write_file_bytes(path.c_str(), init_buf.data(), init_buf.size());
    }
}

static bool load_core_api(LibretroCoreApi& api, const char* cores_dir, int core_id) {
    const char* fname = core_filename_for_id(core_id);
    if (!fname) return false;
    std::string full_path = (cores_dir && cores_dir[0])
        ? storm_join_path(cores_dir, fname)
        : std::string(fname);

    void* h = open_dynlib(full_path);
#ifndef _WIN32
    if (!h) {
        const char* err1 = dlerror();
        std::string msg = "dlopen failed for " + full_path + ": " + (err1 ? err1 : "null");
        log_host_err(msg.c_str());
        h = open_dynlib(fname);
        if (!h) {
            const char* err2 = dlerror();
            std::string msg2 = "fallback dlopen failed for " + std::string(fname) + ": " + (err2 ? err2 : "null");
            log_host_err(msg2.c_str());
        }
    }
#endif
    if (!h) return false;

    api = LibretroCoreApi{};
    api.lib_handle = h;
    api.core_id = core_id;
    api.lib_path = full_path;

    bool ok = true;
    ok &= bind_sym(h, api.retro_api_version, "retro_api_version");
    ok &= bind_sym(h, api.retro_init, "retro_init");
    ok &= bind_sym(h, api.retro_deinit, "retro_deinit");
    ok &= bind_sym(h, api.retro_set_environment, "retro_set_environment");
    ok &= bind_sym(h, api.retro_set_video_refresh, "retro_set_video_refresh");
    ok &= bind_sym(h, api.retro_set_audio_sample, "retro_set_audio_sample");
    ok &= bind_sym(h, api.retro_set_audio_sample_batch, "retro_set_audio_sample_batch");
    ok &= bind_sym(h, api.retro_set_input_poll, "retro_set_input_poll");
    ok &= bind_sym(h, api.retro_set_input_state, "retro_set_input_state");
    ok &= bind_sym(h, api.retro_get_system_info, "retro_get_system_info");
    ok &= bind_sym(h, api.retro_get_system_av_info, "retro_get_system_av_info");
    ok &= bind_sym(h, api.retro_set_controller_port_device, "retro_set_controller_port_device");
    ok &= bind_sym(h, api.retro_reset, "retro_reset");
    ok &= bind_sym(h, api.retro_run, "retro_run");
    ok &= bind_sym(h, api.retro_serialize_size, "retro_serialize_size");
    ok &= bind_sym(h, api.retro_serialize, "retro_serialize");
    ok &= bind_sym(h, api.retro_unserialize, "retro_unserialize");
    ok &= bind_sym(h, api.retro_cheat_reset, "retro_cheat_reset");
    ok &= bind_sym(h, api.retro_cheat_set, "retro_cheat_set");
    ok &= bind_sym(h, api.retro_load_game, "retro_load_game");
    ok &= bind_sym(h, api.retro_unload_game, "retro_unload_game");
    ok &= bind_sym(h, api.retro_get_memory_data, "retro_get_memory_data");
    ok &= bind_sym(h, api.retro_get_memory_size, "retro_get_memory_size");

    if (!ok) {
        close_dynlib(h);
        api = LibretroCoreApi{};
        return false;
    }
    return true;
}

static bool load_core_api_with_fallback(LibretroCoreApi& api, const char* cores_dir, int& core_id, bool has_bios) {
    if (load_core_api(api, cores_dir, core_id)) {
        return true;
    }
    const int candidates_with_bios[] = {
        STORM_SATURN_CORE_EMIR,
        STORM_SATURN_CORE_BEETLE,
        STORM_SATURN_CORE_YABASANSHIRO,
        STORM_SATURN_CORE_YABAUSE,
        STORM_SATURN_CORE_KRONOS,
    };
    const int candidates_hle[] = {
        STORM_SATURN_CORE_YABASANSHIRO,
        STORM_SATURN_CORE_YABAUSE,
        STORM_SATURN_CORE_KRONOS,
    };
    const int* list = has_bios ? candidates_with_bios : candidates_hle;
    const size_t count = has_bios
        ? (sizeof(candidates_with_bios) / sizeof(candidates_with_bios[0]))
        : (sizeof(candidates_hle) / sizeof(candidates_hle[0]));
    for (size_t i = 0; i < count; ++i) {
        if (list[i] == core_id) continue;
        if (load_core_api(api, cores_dir, list[i])) {
            core_id = list[i];
            return true;
        }
    }
    return false;
}

// -----------------------------------------------------------------------------
// Offscreen Hardware OpenGL / GLES3 Context (WGL on Win64, EGL on Android)
// -----------------------------------------------------------------------------
static void copy_rgba_alpha_row(const uint8_t* src, uint32_t* dst, size_t n) {
    size_t i = 0;
#if defined(__aarch64__)
    const uint32x4_t v_alpha = vdupq_n_u32(0xFF000000u);
    for (; i + 4 <= n; i += 4) {
        uint32x4_t v = vld1q_u32(reinterpret_cast<const uint32_t*>(src + i * 4u));
        v = vorrq_u32(v, v_alpha);
        vst1q_u32(dst + i, v);
    }
#elif defined(_M_X64) || defined(__x86_64__)
    const __m128i v_alpha = _mm_set1_epi32(static_cast<int>(0xFF000000u));
    for (; i + 4 <= n; i += 4) {
        __m128i v = _mm_loadu_si128(reinterpret_cast<const __m128i*>(src + i * 4u));
        v = _mm_or_si128(v, v_alpha);
        _mm_storeu_si128(reinterpret_cast<__m128i*>(dst + i), v);
    }
#endif
    for (; i < n; ++i) {
        uint32_t px = 0;
        std::memcpy(&px, src + i * 4u, 4u);
        dst[i] = px | 0xFF000000u;
    }
}

static void copy_rgba_rows(const uint8_t* src, int read_w, int read_h, int dst_w,
                           bool bottom_left_origin, std::vector<uint32_t>& out_rgba) {
    if (!bottom_left_origin && read_w == dst_w) {
        const size_t n = static_cast<size_t>(read_w) * static_cast<size_t>(read_h);
        copy_rgba_alpha_row(src, out_rgba.data(), n);
        return;
    }
    const size_t src_row_bytes = static_cast<size_t>(read_w) * 4u;
    for (int y = 0; y < read_h; ++y) {
        const int src_y = bottom_left_origin ? (read_h - 1 - y) : y;
        const uint8_t* src_row = src + static_cast<size_t>(src_y) * src_row_bytes;
        uint32_t* dst_row = out_rgba.data() + static_cast<size_t>(y) * static_cast<size_t>(dst_w);
        copy_rgba_alpha_row(src_row, dst_row, static_cast<size_t>(read_w));
    }
}

#ifndef GL_READ_FRAMEBUFFER_BINDING
#define GL_READ_FRAMEBUFFER_BINDING 0x8CAA
#endif
#ifndef GL_PIXEL_PACK_BUFFER_BINDING
#define GL_PIXEL_PACK_BUFFER_BINDING 0x88ED
#endif
#ifndef GL_PIXEL_PACK_BUFFER
#define GL_PIXEL_PACK_BUFFER 0x88EB
#endif
#ifndef GL_STREAM_READ
#define GL_STREAM_READ 0x88E1
#endif
#ifndef GL_MAP_READ_BIT
#define GL_MAP_READ_BIT 0x0001
#endif
#ifndef GL_PACK_ROW_LENGTH
#define GL_PACK_ROW_LENGTH 0x0D02
#endif
#ifndef GL_PACK_SKIP_ROWS
#define GL_PACK_SKIP_ROWS 0x0D03
#endif
#ifndef GL_PACK_SKIP_PIXELS
#define GL_PACK_SKIP_PIXELS 0x0D04
#endif

#ifdef _WIN32
#ifndef GL_FRAMEBUFFER
#define GL_FRAMEBUFFER 0x8D40
#define GL_READ_FRAMEBUFFER 0x8CA8
#define GL_DRAW_FRAMEBUFFER 0x8CA9
#define GL_RENDERBUFFER 0x8D41
#define GL_COLOR_ATTACHMENT0 0x8CE0
#define GL_DEPTH_STENCIL_ATTACHMENT 0x821A
#define GL_DEPTH24_STENCIL8 0x88F0
#define GL_FRAMEBUFFER_COMPLETE 0x8CD5
#define GL_CLAMP_TO_EDGE 0x812F
#endif
#ifndef WGL_CONTEXT_MAJOR_VERSION_ARB
#define WGL_CONTEXT_MAJOR_VERSION_ARB 0x2091
#define WGL_CONTEXT_MINOR_VERSION_ARB 0x2092
#define WGL_CONTEXT_PROFILE_MASK_ARB 0x9126
#define WGL_CONTEXT_CORE_PROFILE_BIT_ARB 0x00000001
#define WGL_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB 0x00000002
#endif

typedef HGLRC(WINAPI* PFNWGLCREATECONTEXTATTRIBSARBPROC)(HDC, HGLRC, const int*);
typedef void(APIENTRY* PFNGLGENFRAMEBUFFERS)(GLsizei, GLuint*);
typedef void(APIENTRY* PFNGLDELETEFRAMEBUFFERS)(GLsizei, const GLuint*);
typedef void(APIENTRY* PFNGLBINDFRAMEBUFFER)(GLenum, GLuint);
typedef void(APIENTRY* PFNGLFRAMEBUFFERTEXTURE2D)(GLenum, GLenum, GLenum, GLuint, GLint);
typedef void(APIENTRY* PFNGLGENRENDERBUFFERS)(GLsizei, GLuint*);
typedef void(APIENTRY* PFNGLDELETERENDERBUFFERS)(GLsizei, const GLuint*);
typedef void(APIENTRY* PFNGLBINDRENDERBUFFER)(GLenum, GLuint);
typedef void(APIENTRY* PFNGLRENDERBUFFERSTORAGE)(GLenum, GLenum, GLsizei, GLsizei);
typedef void(APIENTRY* PFNGLFRAMEBUFFERRENDERBUFFER)(GLenum, GLenum, GLenum, GLuint);
typedef GLenum(APIENTRY* PFNGLCHECKFRAMEBUFFERSTATUS)(GLenum);
typedef void(APIENTRY* PFNGLGENBUFFERS)(GLsizei, GLuint*);
typedef void(APIENTRY* PFNGLDELETEBUFFERS)(GLsizei, const GLuint*);
typedef void(APIENTRY* PFNGLBINDBUFFER)(GLenum, GLuint);
typedef void(APIENTRY* PFNGLBUFFERDATA)(GLenum, ptrdiff_t, const void*, GLenum);
typedef void*(APIENTRY* PFNGLMAPBUFFERRANGE)(GLenum, ptrdiff_t, ptrdiff_t, GLbitfield);
typedef GLboolean(APIENTRY* PFNGLUNMAPBUFFER)(GLenum);

struct WinGlFuncs {
    PFNGLGENFRAMEBUFFERS genFramebuffers = nullptr;
    PFNGLDELETEFRAMEBUFFERS deleteFramebuffers = nullptr;
    PFNGLBINDFRAMEBUFFER bindFramebuffer = nullptr;
    PFNGLFRAMEBUFFERTEXTURE2D framebufferTexture2D = nullptr;
    PFNGLGENRENDERBUFFERS genRenderbuffers = nullptr;
    PFNGLDELETERENDERBUFFERS deleteRenderbuffers = nullptr;
    PFNGLBINDRENDERBUFFER bindRenderbuffer = nullptr;
    PFNGLRENDERBUFFERSTORAGE renderbufferStorage = nullptr;
    PFNGLFRAMEBUFFERRENDERBUFFER framebufferRenderbuffer = nullptr;
    PFNGLCHECKFRAMEBUFFERSTATUS checkFramebufferStatus = nullptr;
    PFNGLGENBUFFERS genBuffers = nullptr;
    PFNGLDELETEBUFFERS deleteBuffers = nullptr;
    PFNGLBINDBUFFER bindBuffer = nullptr;
    PFNGLBUFFERDATA bufferData = nullptr;
    PFNGLMAPBUFFERRANGE mapBufferRange = nullptr;
    PFNGLUNMAPBUFFER unmapBuffer = nullptr;
};

static WinGlFuncs g_wgl_ext{};

static retro_proc_address_t RETRO_CALLCONV hw_get_proc_address(const char* sym) {
    if (!sym) return nullptr;
    PROC p = wglGetProcAddress(sym);
    if (p && p != reinterpret_cast<PROC>(1) && p != reinterpret_cast<PROC>(2) &&
        p != reinterpret_cast<PROC>(3) && p != reinterpret_cast<PROC>(-1)) {
        return reinterpret_cast<retro_proc_address_t>(p);
    }
    HMODULE gl = GetModuleHandleA("opengl32.dll");
    if (!gl) gl = LoadLibraryA("opengl32.dll");
    if (gl) {
        return reinterpret_cast<retro_proc_address_t>(GetProcAddress(gl, sym));
    }
    return nullptr;
}

static bool load_win_gl_fbo_funcs() {
    auto load = [](auto& fn, const char* name) {
        fn = reinterpret_cast<std::decay_t<decltype(fn)>>(hw_get_proc_address(name));
        return fn != nullptr;
    };
    bool ok = true;
    ok &= load(g_wgl_ext.genFramebuffers, "glGenFramebuffers");
    ok &= load(g_wgl_ext.deleteFramebuffers, "glDeleteFramebuffers");
    ok &= load(g_wgl_ext.bindFramebuffer, "glBindFramebuffer");
    ok &= load(g_wgl_ext.framebufferTexture2D, "glFramebufferTexture2D");
    ok &= load(g_wgl_ext.genRenderbuffers, "glGenRenderbuffers");
    ok &= load(g_wgl_ext.deleteRenderbuffers, "glDeleteRenderbuffers");
    ok &= load(g_wgl_ext.bindRenderbuffer, "glBindRenderbuffer");
    ok &= load(g_wgl_ext.renderbufferStorage, "glRenderbufferStorage");
    ok &= load(g_wgl_ext.framebufferRenderbuffer, "glFramebufferRenderbuffer");
    ok &= load(g_wgl_ext.checkFramebufferStatus, "glCheckFramebufferStatus");
    load(g_wgl_ext.genBuffers, "glGenBuffers");
    load(g_wgl_ext.deleteBuffers, "glDeleteBuffers");
    load(g_wgl_ext.bindBuffer, "glBindBuffer");
    load(g_wgl_ext.bufferData, "glBufferData");
    load(g_wgl_ext.mapBufferRange, "glMapBufferRange");
    load(g_wgl_ext.unmapBuffer, "glUnmapBuffer");
    return ok;
}

static bool hw_gl_make_current(HwGlContext& ctx) {
    if (!ctx.active) return false;
    const auto tid = std::this_thread::get_id();
    if (ctx.bound_thread_id == tid &&
        wglGetCurrentContext() == static_cast<HGLRC>(ctx.native_context)) {
        return true;
    }
    if (wglMakeCurrent(static_cast<HDC>(ctx.native_display),
                       static_cast<HGLRC>(ctx.native_context)) == TRUE) {
        ctx.bound_thread_id = tid;
        return true;
    }
    return false;
}

static void hw_gl_clear_current(HwGlContext* ctx = nullptr) {
    wglMakeCurrent(nullptr, nullptr);
    if (ctx) {
        ctx->bound_thread_id = std::thread::id{};
    }
}

static bool hw_gl_resize_fbo(HwGlContext& ctx, int w, int h) {
    if (!ctx.active || w <= 0 || h <= 0) return false;
    if (ctx.fbo && ctx.width == w && ctx.height == h) return true;
    hw_gl_make_current(ctx);

    if (!ctx.fbo) g_wgl_ext.genFramebuffers(1, &ctx.fbo);
    if (!ctx.color_tex) glGenTextures(1, &ctx.color_tex);
    if (!ctx.depth_rbo) g_wgl_ext.genRenderbuffers(1, &ctx.depth_rbo);

    glBindTexture(GL_TEXTURE_2D, ctx.color_tex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

    g_wgl_ext.bindRenderbuffer(GL_RENDERBUFFER, ctx.depth_rbo);
    g_wgl_ext.renderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, w, h);

    g_wgl_ext.bindFramebuffer(GL_FRAMEBUFFER, ctx.fbo);
    g_wgl_ext.framebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, ctx.color_tex, 0);
    g_wgl_ext.framebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, ctx.depth_rbo);
    GLenum st = g_wgl_ext.checkFramebufferStatus(GL_FRAMEBUFFER);
    g_wgl_ext.bindFramebuffer(GL_FRAMEBUFFER, 0);

    if (st != GL_FRAMEBUFFER_COMPLETE) return false;
    ctx.width = w;
    ctx.height = h;
    return true;
}

static void hw_gl_destroy(HwGlContext& ctx);

static bool hw_gl_init(HwGlContext& ctx, const retro_hw_render_callback& cb, int init_w, int init_h) {
    HWND hwnd = CreateWindowExA(0, "STATIC", "StormSaturnHWGL", WS_POPUP,
                                0, 0, 64, 64, nullptr, nullptr, GetModuleHandleA(nullptr), nullptr);
    if (!hwnd) return false;
    HDC hdc = GetDC(hwnd);
    if (!hdc) {
        DestroyWindow(hwnd);
        return false;
    }

    PIXELFORMATDESCRIPTOR pfd{};
    pfd.nSize = sizeof(pfd);
    pfd.nVersion = 1;
    pfd.dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER;
    pfd.iPixelType = PFD_TYPE_RGBA;
    pfd.cColorBits = 32;
    pfd.cDepthBits = 24;
    pfd.cStencilBits = 8;
    int pf = ChoosePixelFormat(hdc, &pfd);
    if (pf == 0 || !SetPixelFormat(hdc, pf, &pfd)) {
        ReleaseDC(hwnd, hdc);
        DestroyWindow(hwnd);
        return false;
    }

    HGLRC temp_rc = wglCreateContext(hdc);
    if (!temp_rc || !wglMakeCurrent(hdc, temp_rc)) {
        if (temp_rc) wglDeleteContext(temp_rc);
        ReleaseDC(hwnd, hdc);
        DestroyWindow(hwnd);
        return false;
    }

    auto create_attribs = reinterpret_cast<PFNWGLCREATECONTEXTATTRIBSARBPROC>(
        wglGetProcAddress("wglCreateContextAttribsARB"));
    HGLRC final_rc = temp_rc;
    if (create_attribs) {
        int maj = cb.version_major > 0 ? static_cast<int>(cb.version_major) : 4;
        int min = static_cast<int>(cb.version_minor);
        if (cb.context_type == RETRO_HW_CONTEXT_OPENGL && maj < 3) {
            maj = 4;
            min = 3;
        }
        int profile = (cb.context_type == RETRO_HW_CONTEXT_OPENGL_CORE)
            ? WGL_CONTEXT_CORE_PROFILE_BIT_ARB
            : WGL_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB;
        int attribs[] = {
            WGL_CONTEXT_MAJOR_VERSION_ARB, maj,
            WGL_CONTEXT_MINOR_VERSION_ARB, min,
            WGL_CONTEXT_PROFILE_MASK_ARB, profile,
            0
        };
        HGLRC modern_rc = create_attribs(hdc, nullptr, attribs);
        if (!modern_rc) {
            int fallback_attribs[] = {
                WGL_CONTEXT_MAJOR_VERSION_ARB, 3,
                WGL_CONTEXT_MINOR_VERSION_ARB, 3,
                WGL_CONTEXT_PROFILE_MASK_ARB, WGL_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB,
                0
            };
            modern_rc = create_attribs(hdc, nullptr, fallback_attribs);
        }
        if (modern_rc) {
            wglMakeCurrent(nullptr, nullptr);
            wglDeleteContext(temp_rc);
            final_rc = modern_rc;
            wglMakeCurrent(hdc, final_rc);
        }
    }

    if (!load_win_gl_fbo_funcs()) {
        wglMakeCurrent(nullptr, nullptr);
        wglDeleteContext(final_rc);
        ReleaseDC(hwnd, hdc);
        DestroyWindow(hwnd);
        return false;
    }

    ctx.active = true;
    ctx.is_gles = false;
    ctx.native_window = hwnd;
    ctx.native_display = hdc;
    ctx.native_context = final_rc;
    ctx.pbo_supported = (g_wgl_ext.genBuffers && g_wgl_ext.deleteBuffers &&
                         g_wgl_ext.bindBuffer && g_wgl_ext.bufferData &&
                         g_wgl_ext.mapBufferRange && g_wgl_ext.unmapBuffer);

    if (!hw_gl_resize_fbo(ctx, std::max(352, init_w), std::max(240, init_h))) {
        hw_gl_destroy(ctx);
        return false;
    }
    hw_gl_clear_current(&ctx);
    return true;
}

static void hw_gl_destroy(HwGlContext& ctx) {
    if (!ctx.active) return;
    hw_gl_make_current(ctx);
    if ((ctx.pbo[0] || ctx.pbo[1]) && g_wgl_ext.deleteBuffers) {
        g_wgl_ext.deleteBuffers(2, ctx.pbo);
        ctx.pbo[0] = ctx.pbo[1] = 0;
    }
    if (ctx.fbo && g_wgl_ext.deleteFramebuffers) {
        g_wgl_ext.deleteFramebuffers(1, &ctx.fbo);
    }
    if (ctx.depth_rbo && g_wgl_ext.deleteRenderbuffers) {
        g_wgl_ext.deleteRenderbuffers(1, &ctx.depth_rbo);
    }
    if (ctx.color_tex) {
        glDeleteTextures(1, &ctx.color_tex);
    }
    wglMakeCurrent(nullptr, nullptr);
    if (ctx.native_context) wglDeleteContext(static_cast<HGLRC>(ctx.native_context));
    if (ctx.native_display && ctx.native_window) {
        ReleaseDC(static_cast<HWND>(ctx.native_window), static_cast<HDC>(ctx.native_display));
    }
    if (ctx.native_window) DestroyWindow(static_cast<HWND>(ctx.native_window));
    ctx = HwGlContext{};
}

static inline void gl_bind_read_framebuffer(GLuint fbo) { g_wgl_ext.bindFramebuffer(GL_READ_FRAMEBUFFER, fbo); }
static inline void gl_gen_buffers(GLsizei n, GLuint* ids) { g_wgl_ext.genBuffers(n, ids); }
static inline void gl_bind_pack_buffer(GLuint id) { if (g_wgl_ext.bindBuffer) g_wgl_ext.bindBuffer(GL_PIXEL_PACK_BUFFER, id); }
static inline void gl_pack_buffer_data(size_t bytes) { g_wgl_ext.bufferData(GL_PIXEL_PACK_BUFFER, static_cast<ptrdiff_t>(bytes), nullptr, GL_STREAM_READ); }
static inline void* gl_map_pack_buffer_read(size_t bytes) { return g_wgl_ext.mapBufferRange(GL_PIXEL_PACK_BUFFER, 0, static_cast<ptrdiff_t>(bytes), GL_MAP_READ_BIT); }
static inline void gl_unmap_pack_buffer() { g_wgl_ext.unmapBuffer(GL_PIXEL_PACK_BUFFER); }

#else // ANDROID / POSIX EGL GLES3

static retro_proc_address_t RETRO_CALLCONV hw_get_proc_address(const char* sym) {
    if (!sym) return nullptr;
    void* p = reinterpret_cast<void*>(eglGetProcAddress(sym));
    if (!p) p = dlsym(RTLD_DEFAULT, sym);
    return reinterpret_cast<retro_proc_address_t>(p);
}

static bool hw_gl_make_current(HwGlContext& ctx) {
    if (!ctx.active) return false;
    const auto tid = std::this_thread::get_id();
    if (ctx.bound_thread_id == tid && eglGetCurrentContext() == static_cast<EGLContext>(ctx.native_context)) {
        return true;
    }
    if (eglMakeCurrent(static_cast<EGLDisplay>(ctx.native_display),
                       static_cast<EGLSurface>(ctx.native_surface),
                       static_cast<EGLSurface>(ctx.native_surface),
                       static_cast<EGLContext>(ctx.native_context)) == EGL_TRUE) {
        ctx.bound_thread_id = tid;
        return true;
    }
    return false;
}

static void hw_gl_clear_current(HwGlContext* ctx = nullptr) {
    EGLDisplay dpy = eglGetCurrentDisplay();
    if (dpy != EGL_NO_DISPLAY) {
        eglMakeCurrent(dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    }
    if (ctx) {
        ctx->bound_thread_id = std::thread::id{};
    }
}

static bool hw_gl_resize_fbo(HwGlContext& ctx, int w, int h) {
    if (!ctx.active || w <= 0 || h <= 0) return false;
    if (ctx.fbo && ctx.width == w && ctx.height == h) return true;
    hw_gl_make_current(ctx);

    if (!ctx.fbo) glGenFramebuffers(1, &ctx.fbo);
    if (!ctx.color_tex) glGenTextures(1, &ctx.color_tex);
    if (!ctx.depth_rbo) glGenRenderbuffers(1, &ctx.depth_rbo);

    glBindTexture(GL_TEXTURE_2D, ctx.color_tex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);

    glBindRenderbuffer(GL_RENDERBUFFER, ctx.depth_rbo);
    glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, w, h);

    glBindFramebuffer(GL_FRAMEBUFFER, ctx.fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, ctx.color_tex, 0);
    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, ctx.depth_rbo);
    GLenum st = glCheckFramebufferStatus(GL_FRAMEBUFFER);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);

    if (st != GL_FRAMEBUFFER_COMPLETE) return false;
    ctx.width = w;
    ctx.height = h;
    return true;
}

static void hw_gl_destroy(HwGlContext& ctx);

static bool hw_gl_init(HwGlContext& ctx, const retro_hw_render_callback& cb, int init_w, int init_h) {
    EGLDisplay dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (dpy == EGL_NO_DISPLAY) return false;
    if (!eglInitialize(dpy, nullptr, nullptr)) return false;

    EGLint req_major = 3;
    EGLint req_minor = 0;
    if (cb.context_type == RETRO_HW_CONTEXT_OPENGLES2) {
        req_major = 2;
        req_minor = 0;
    } else if (cb.context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION) {
        if (cb.version_major > 0) req_major = static_cast<EGLint>(cb.version_major);
        req_minor = static_cast<EGLint>(cb.version_minor);
    }

    const EGLint renderable_bit = (req_major >= 3) ? EGL_OPENGL_ES3_BIT : EGL_OPENGL_ES2_BIT;
    const EGLint depth_stencil_candidates[3][2] = {
        { 24, 8 },
        { 16, 0 },
        { 0, 0 },
    };
    EGLConfig config = nullptr;
    EGLint num_cfg = 0;
    for (const auto& ds : depth_stencil_candidates) {
        const EGLint cfg_attribs[] = {
            EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
            EGL_RENDERABLE_TYPE, renderable_bit,
            EGL_RED_SIZE, 8,
            EGL_GREEN_SIZE, 8,
            EGL_BLUE_SIZE, 8,
            EGL_ALPHA_SIZE, 8,
            EGL_DEPTH_SIZE, ds[0],
            EGL_STENCIL_SIZE, ds[1],
            EGL_NONE
        };
        if (eglChooseConfig(dpy, cfg_attribs, &config, 1, &num_cfg) && num_cfg > 0) {
            break;
        }
    }
    if (num_cfg <= 0) {
        return false;
    }

    const EGLint pbuf_attribs[] = {
        EGL_WIDTH, 16,
        EGL_HEIGHT, 16,
        EGL_NONE
    };
    EGLSurface surf = eglCreatePbufferSurface(dpy, config, pbuf_attribs);
    if (surf == EGL_NO_SURFACE) return false;

#ifndef EGL_CONTEXT_MINOR_VERSION_KHR
#define EGL_CONTEXT_MINOR_VERSION_KHR 0x30FB
#endif
    EGLContext egl_ctx = EGL_NO_CONTEXT;
    if (req_minor > 0) {
        const EGLint ver_attribs[] = {
            EGL_CONTEXT_CLIENT_VERSION, req_major,
            EGL_CONTEXT_MINOR_VERSION_KHR, req_minor,
            EGL_NONE
        };
        egl_ctx = eglCreateContext(dpy, config, EGL_NO_CONTEXT, ver_attribs);
    }
    if (egl_ctx == EGL_NO_CONTEXT) {
        const EGLint ctx_attribs[] = {
            EGL_CONTEXT_CLIENT_VERSION, req_major,
            EGL_NONE
        };
        egl_ctx = eglCreateContext(dpy, config, EGL_NO_CONTEXT, ctx_attribs);
    }
    if (egl_ctx == EGL_NO_CONTEXT) {
        eglDestroySurface(dpy, surf);
        return false;
    }

    if (!eglMakeCurrent(dpy, surf, surf, egl_ctx)) {
        eglDestroyContext(dpy, egl_ctx);
        eglDestroySurface(dpy, surf);
        return false;
    }

    ctx.active = true;
    ctx.is_gles = true;
    ctx.native_display = dpy;
    ctx.native_surface = surf;
    ctx.native_context = egl_ctx;
    {
        const char* gl_ver = reinterpret_cast<const char*>(glGetString(GL_VERSION));
        ctx.pbo_supported = (req_major >= 3) && (!gl_ver || std::strstr(gl_ver, "OpenGL ES 2.") == nullptr);
    }

    if (!hw_gl_resize_fbo(ctx, std::max(352, init_w), std::max(240, init_h))) {
        hw_gl_destroy(ctx);
        return false;
    }
    hw_gl_clear_current(&ctx);
    return true;
}

static void hw_gl_destroy(HwGlContext& ctx) {
    if (!ctx.active) return;
    EGLDisplay dpy = static_cast<EGLDisplay>(ctx.native_display);
    hw_gl_make_current(ctx);
    if (ctx.pbo[0] || ctx.pbo[1]) {
        glDeleteBuffers(2, ctx.pbo);
        ctx.pbo[0] = ctx.pbo[1] = 0;
    }
    if (ctx.fbo) glDeleteFramebuffers(1, &ctx.fbo);
    if (ctx.depth_rbo) glDeleteRenderbuffers(1, &ctx.depth_rbo);
    if (ctx.color_tex) glDeleteTextures(1, &ctx.color_tex);
    eglMakeCurrent(dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    if (ctx.native_context) eglDestroyContext(dpy, static_cast<EGLContext>(ctx.native_context));
    if (ctx.native_surface) eglDestroySurface(dpy, static_cast<EGLSurface>(ctx.native_surface));
    ctx = HwGlContext{};
}

static inline void gl_bind_read_framebuffer(GLuint fbo) { glBindFramebuffer(GL_READ_FRAMEBUFFER, fbo); }
static inline void gl_gen_buffers(GLsizei n, GLuint* ids) { glGenBuffers(n, ids); }
static inline void gl_bind_pack_buffer(GLuint id) { glBindBuffer(GL_PIXEL_PACK_BUFFER, id); }
static inline void gl_pack_buffer_data(size_t bytes) { glBufferData(GL_PIXEL_PACK_BUFFER, static_cast<GLsizeiptr>(bytes), nullptr, GL_STREAM_READ); }
static inline void* gl_map_pack_buffer_read(size_t bytes) { return glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, static_cast<GLsizeiptr>(bytes), GL_MAP_READ_BIT); }
static inline void gl_unmap_pack_buffer() { glUnmapBuffer(GL_PIXEL_PACK_BUFFER); }
#endif

static void hw_gl_readback_rgba(HwGlContext& ctx, int w, int h, bool bottom_left_origin, std::vector<uint32_t>& out_rgba) {
    if (!ctx.active || w <= 0 || h <= 0) return;
    hw_gl_make_current(ctx);

    const bool need_resize = (!ctx.fbo || ctx.width <= 0 || ctx.height <= 0 || w > ctx.width || h > ctx.height);
    if (!ctx.fbo || ctx.width <= 0 || ctx.height <= 0) {
        hw_gl_resize_fbo(ctx, std::max(w, ctx.width), std::max(h, ctx.height));
    }

    const int read_w = std::min(w, ctx.width);
    const int read_h = std::min(h, ctx.height);
    const size_t dst_count = static_cast<size_t>(w) * static_cast<size_t>(h);
    if (read_w == w && read_h == h) {
        out_rgba.resize(dst_count);
    } else {
        out_rgba.assign(dst_count, 0xFF000000u);
    }
    if (read_w > 0 && read_h > 0) {
        GLint prev_read_fbo = 0;
        GLint prev_pack_pbo = 0;
        glGetIntegerv(GL_READ_FRAMEBUFFER_BINDING, &prev_read_fbo);
        if (ctx.pbo_supported) {
            glGetIntegerv(GL_PIXEL_PACK_BUFFER_BINDING, &prev_pack_pbo);
        }

        gl_bind_read_framebuffer(ctx.fbo);
        const size_t bytes = static_cast<size_t>(read_w) * static_cast<size_t>(read_h) * 4u;
        glPixelStorei(GL_PACK_ROW_LENGTH, 0);
        glPixelStorei(GL_PACK_SKIP_ROWS, 0);
        glPixelStorei(GL_PACK_SKIP_PIXELS, 0);
        glPixelStorei(GL_PACK_ALIGNMENT, 1);

        auto sync_readback = [&]() {
            if (ctx.pbo_supported) gl_bind_pack_buffer(0);
            ctx.readback_scratch.resize(bytes);
            glReadPixels(0, 0, read_w, read_h, GL_RGBA, GL_UNSIGNED_BYTE, ctx.readback_scratch.data());
            copy_rgba_rows(ctx.readback_scratch.data(), read_w, read_h, w, bottom_left_origin, out_rgba);
        };

        bool use_pbo = ctx.pbo_supported;
        if (use_pbo && (ctx.pbo[0] == 0 || ctx.pbo[1] == 0)) {
            gl_gen_buffers(2, ctx.pbo);
            if (ctx.pbo[0] == 0 || ctx.pbo[1] == 0) {
                use_pbo = false;
                ctx.pbo_supported = false;
            }
        }

        if (use_pbo) {
            if (ctx.pbo_bytes != bytes) {
                ctx.pbo_primed = false;
                ctx.pbo_bytes = bytes;
                for (int i = 0; i < 2; ++i) {
                    gl_bind_pack_buffer(ctx.pbo[i]);
                    gl_pack_buffer_data(bytes);
                }
            }
            const int cur = ctx.pbo_index & 1;
            const int prev = cur ^ 1;

            gl_bind_pack_buffer(ctx.pbo[cur]);
            glReadPixels(0, 0, read_w, read_h, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);

            if (ctx.pbo_primed) {
                gl_bind_pack_buffer(ctx.pbo[prev]);
                const void* mapped = gl_map_pack_buffer_read(bytes);
                if (mapped) {
                    copy_rgba_rows(static_cast<const uint8_t*>(mapped), read_w, read_h, w, bottom_left_origin, out_rgba);
                    gl_unmap_pack_buffer();
                } else {
                    sync_readback();
                }
            } else {
                sync_readback();
                ctx.pbo_primed = true;
            }
            ctx.pbo_index = prev;
        } else {
            sync_readback();
        }

        gl_bind_read_framebuffer(static_cast<GLuint>(prev_read_fbo));
        if (ctx.pbo_supported) {
            gl_bind_pack_buffer(static_cast<GLuint>(prev_pack_pbo));
        }
    }

    if (need_resize) {
        hw_gl_resize_fbo(ctx, std::max(w, ctx.width), std::max(h, ctx.height));
    }
}

static uintptr_t RETRO_CALLCONV hw_get_current_framebuffer() {
    StormSaturnContext* ctx = active_ctx_or_global();
    if (!ctx || !ctx->hw_gl.active) return 0;
    return static_cast<uintptr_t>(ctx->hw_gl.fbo);
}

// -----------------------------------------------------------------------------
// Libretro Variable Mapping (Unified StormSaturnConfig -> Per-Core Native Keys)
// -----------------------------------------------------------------------------
static std::string pick_best_advertised_value(const std::vector<std::string>& vals,
                                              std::initializer_list<const char*> candidates,
                                              const char* fallback) {
    for (const char* cand : candidates) {
        std::string cl = storm_to_lower(cand);
        for (const auto& v : vals) {
            if (storm_to_lower(v) == cl) return v;
        }
    }
    for (const char* cand : candidates) {
        std::string cl = storm_to_lower(cand);
        for (const auto& v : vals) {
            if (storm_to_lower(v).find(cl) != std::string::npos) return v;
        }
    }
    return fallback ? std::string(fallback) : (vals.empty() ? std::string{} : vals[0]);
}

static void record_advertised_variable(StormSaturnContext* ctx, const char* key, const char* pipe_values) {
    if (!ctx || !key || !key[0]) return;
    std::string k(key);
    std::vector<std::string> opts;
    if (pipe_values) {
        const char* sep = std::strstr(pipe_values, "; ");
        const char* p = sep ? (sep + 2) : pipe_values;
        std::string cur;
        for (; *p; ++p) {
            if (*p == '|') {
                if (!cur.empty()) opts.push_back(cur);
                cur.clear();
            } else {
                cur.push_back(*p);
            }
        }
        if (!cur.empty()) opts.push_back(cur);
    }
    if (ctx->advertised_var_values.find(k) == ctx->advertised_var_values.end()) {
        ctx->advertised_var_keys.push_back(k);
    }
    ctx->advertised_var_values[k] = opts;
    if (ctx->core_vars.find(k) == ctx->core_vars.end() && !opts.empty()) {
        ctx->core_vars[k] = opts[0];
    }
}

static void apply_config_to_core_vars(StormSaturnContext* ctx) {
    if (!ctx) return;
    const StormSaturnConfig& cfg = ctx->cfg;
    const CompilerConfig comp = get_compiler_state(ctx);

    const char* res_str_x = "1x";
    const char* res_mode_yab = "original";
    const char* res_mode_kronos = "original";
    switch (cfg.resolution_scale) {
        case 2: res_str_x = "2x"; res_mode_yab = "2x"; res_mode_kronos = "2X"; break;
        case 3: res_str_x = "3x"; res_mode_yab = "720p"; res_mode_kronos = "4X"; break;
        case 4: res_str_x = "4x"; res_mode_yab = "4x"; res_mode_kronos = "4X"; break;
        case 5:
        case 6:
        case 7: res_str_x = "6x"; res_mode_yab = "1080p"; res_mode_kronos = "8X"; break;
        case 8:
        case 12:
        case 16: res_str_x = "8x"; res_mode_yab = "4k"; res_mode_kronos = "8X"; break;
        default:
            if (cfg.resolution_scale >= 8) {
                res_str_x = "8x"; res_mode_yab = "4k"; res_mode_kronos = "8X";
            } else {
                res_str_x = "1x"; res_mode_yab = "original"; res_mode_kronos = "original";
            }
            break;
    }

    const char* ymir_region_str = "auto";
    switch (cfg.region) {
        case STORM_SATURN_REGION_JP: ymir_region_str = "japan"; break;
        case STORM_SATURN_REGION_NA: ymir_region_str = "north_america"; break;
        case STORM_SATURN_REGION_EU: ymir_region_str = "europe"; break;
        default: ymir_region_str = "auto"; break;
    }

    const char* beetle_region_str = "Auto Detect";
    switch (cfg.region) {
        case STORM_SATURN_REGION_JP: beetle_region_str = "Japan"; break;
        case STORM_SATURN_REGION_NA: beetle_region_str = "North America"; break;
        case STORM_SATURN_REGION_EU: beetle_region_str = "Europe"; break;
        case STORM_SATURN_REGION_TW: beetle_region_str = "Asia (NTSC)"; break;
        case STORM_SATURN_REGION_KR: beetle_region_str = "South Korea"; break;
        default: beetle_region_str = "Auto Detect"; break;
    }

    int eff_cart = cfg.cartridge;
    if (eff_cart == STORM_SATURN_CART_AUTO && ctx->disc_info.recommended_cart != STORM_SATURN_CART_AUTO) {
        eff_cart = ctx->disc_info.recommended_cart;
    }

    const bool wx_ok = storm_jit_probe_wx_executable();
    const bool sc_enabled = ctx->storm_compiler_enabled && comp.storm_compiler_enabled;
    const bool sc_safe = (!sc_enabled) || (comp.compiler_mode == STORM_COMPILER_SAFE_INTERPRETER);
    const bool sc_turbo = sc_enabled && (comp.compiler_mode >= STORM_COMPILER_TURBO_COMPILER);
    const bool sc_perf = sc_turbo || (sc_enabled && (ctx->perf_mode == STORM_PERF_PERFORMANCE || ctx->perf_mode == STORM_PERF_AUTO));
    const bool sc_battery = ctx->perf_mode == STORM_PERF_BATTERY;
    const bool enable_jit = wx_ok && !sc_safe;
    const bool eff_threaded_vdp = (cfg.threaded_vdp || comp.threaded_vdp) && !sc_battery;
    const bool eff_threaded_scsp = (comp.threaded_scsp != 0) && !sc_battery;
    const int eff_overclock = ctx->hardcore_mode ? 100 : std::clamp(ctx->sh2_overclock_pct, 50, 200);
    const bool eff_sh2_cache = cfg.sh2_cache_emulation || sc_safe;
    const char* eff_sys_dir = !comp.active_system_dir.empty() ? comp.active_system_dir.c_str() : cfg.system_dir;
    const bool has_real_bios = has_real_bios_files(eff_sys_dir) || has_real_bios_files(cfg.system_dir);
    const bool force_hle = !has_real_bios;
    const char* ymir_clock_str = ymir_nearest_clock_str(eff_overclock);
    const char* cd_speed_str = (comp.fast_cd || sc_turbo) ? "8x"
                             : (sc_safe ? "2x" : "4x");
    const char* beetle_cache_str = sc_safe ? "full"
                                 : (sc_turbo ? "disabled" : "data");
    const char* beetle_interleave_str = sc_safe ? "off" : "16";
    const bool yab_frameskip = !sc_safe && (cfg.frame_skip > 0 || ctx->perf_mode == STORM_PERF_PERFORMANCE || sc_turbo);

    std::unordered_map<std::string, std::string> next_vars = ctx->core_vars;

    next_vars["ymir_threaded_vdp1"] = eff_threaded_vdp ? "enabled" : "disabled";
    next_vars["ymir_threaded_vdp2"] = eff_threaded_vdp ? "enabled" : "disabled";
    next_vars["ymir_threaded_scsp"] = eff_threaded_scsp ? "enabled" : "disabled";
    next_vars["ymir_transparent_meshes"] = cfg.transparent_mesh ? "enabled" : "disabled";
    next_vars["ymir_region"] = ymir_region_str;
    next_vars["ymir_rtc_mode"] = "host";
    next_vars["ymir_cdblock_lle"] = "disabled";
    next_vars["ymir_sh2_cache"] = eff_sh2_cache ? "enabled" : "disabled";
    next_vars["ymir_sh2_clock"] = ymir_clock_str;
    next_vars["ymir_cd_speed"] = cd_speed_str;
    next_vars["ymir_deinterlace"] = cfg.deinterlace ? "enabled" : "disabled";
    next_vars["ymir_video_deinterlace"] = cfg.deinterlace ? "enabled" : "disabled";
    next_vars["ymir_threaded_deinterlacer"] = (eff_threaded_vdp && cfg.deinterlace) ? "enabled" : "disabled";

    next_vars["beetle_saturn_region"] = beetle_region_str;
    next_vars["beetle_saturn_autortc"] = "enabled";
    next_vars["beetle_saturn_autortc_lang"] = "english";
    next_vars["beetle_saturn_initial_scanline"] = std::to_string(std::clamp(cfg.first_scanline, 0, 40));
    next_vars["beetle_saturn_last_scanline"] = std::to_string(std::clamp(cfg.last_scanline, 210, 239));
    next_vars["beetle_saturn_horizontal_overscan"] = (cfg.overscan_crop > 0) ? "60" : "0";
    next_vars["beetle_saturn_deinterlacer"] = cfg.deinterlace ? "bob" : "weave";
    next_vars["beetle_saturn_mesh_transparency"] = cfg.transparent_mesh ? "enabled" : "disabled";
    next_vars["beetle_saturn_cpucache_emumode"] = beetle_cache_str;
#ifdef ANDROID
    next_vars["beetle_saturn_cdimagecache"] = "disabled";
#else
    next_vars["beetle_saturn_cdimagecache"] = "enabled";
#endif
    next_vars["beetle_saturn_save_method"] = "srm";
    next_vars["beetle_saturn_sh2_jit"] = enable_jit ? "enabled" : "disabled";
    next_vars["beetle_saturn_jit_scsp"] = enable_jit ? "enabled" : "disabled";
    next_vars["beetle_saturn_jit_scu"] = enable_jit ? "enabled" : "disabled";
    next_vars["beetle_saturn_sh2_interleave"] = beetle_interleave_str;
    next_vars["beetle_saturn_midsync"] = "disabled";
    next_vars["beetle_saturn_horizontal_blend"] = "disabled";

    next_vars["yabasanshiro_force_hle_bios"] = force_hle ? "enabled" : "disabled";
    next_vars["yabasanshiro_system_language"] = "english";
#ifdef ANDROID
    next_vars["yabasanshiro_polygon_mode"] = "perspective_correction";
    const bool allow_compute_rbg = false;
#else
    next_vars["yabasanshiro_polygon_mode"] = "perspective_correction";
    const bool allow_compute_rbg = comp.rbg_compute;
#endif
    next_vars["yabasanshiro_rbg_use_compute_shader"] = allow_compute_rbg ? "enabled" : "disabled";
    next_vars["yabasanshiro_resolution_mode"] = res_mode_yab;
    next_vars["yabasanshiro_rbg_resolution_mode"] = res_mode_yab;
    next_vars["yabasanshiro_frameskip"] = yab_frameskip ? "enabled" : "disabled";
    next_vars["yabasanshiro_sh2coretype"] = enable_jit ? "dynarec" : "interpreter";
    next_vars["yabasanshiro_multithread"] = eff_threaded_vdp ? "enabled" : "disabled";

    next_vars["kronos_videocoretype"] = allow_compute_rbg ? "opengl_compute" : "opengl";
    next_vars["kronos_resolution_mode"] = res_mode_kronos;
    next_vars["kronos_meshmode"] = cfg.transparent_mesh ? "enabled" : "disabled";
    next_vars["kronos_force_hle_bios"] = force_hle ? "enabled" : "disabled";
    next_vars["kronos_skipframe"] = std::to_string(std::clamp(cfg.frame_skip, 0, 5));
    next_vars["kronos_usecache"] = eff_sh2_cache ? "enabled" : "disabled";
    next_vars["kronos_use_beetle_saves"] = "enabled";
    next_vars["kronos_multithread"] = eff_threaded_vdp ? "enabled" : "disabled";

    next_vars["yabause_force_hle_bios"] = force_hle ? "enabled" : "disabled";
    next_vars["yabause_frameskip"] = cfg.frame_skip > 0 ? "enabled" : "disabled";
#ifdef ANDROID
    const char* yab_threads = eff_threaded_vdp ? "2" : "1";
#else
    const char* yab_threads = eff_threaded_vdp ? (sc_perf ? "4" : "2") : "1";
#endif
    next_vars["yabause_numthreads"] = yab_threads;

    auto map_cart_str = [&](const char* none_v, const char* bkr_v, const char* ram1_v,
                            const char* ram4_v, const char* kof_v, const char* ult_v, const char* auto_v) -> const char* {
        switch (eff_cart) {
            case STORM_SATURN_CART_NONE:         return none_v;
            case STORM_SATURN_CART_BACKUP_RAM:   return bkr_v;
            case STORM_SATURN_CART_EXT_RAM_1MB:  return ram1_v;
            case STORM_SATURN_CART_EXT_RAM_4MB:  return ram4_v;
            case STORM_SATURN_CART_ROM_KOF95:    return kof_v;
            case STORM_SATURN_CART_ROM_ULTRAMAN: return ult_v;
            default:                             return auto_v;
        }
    };
    next_vars["ymir_cartridge"] = map_cart_str("none", "auto", "dram_8mbit", "dram_32mbit", "rom_kof95", "rom_ultraman", "auto");
    next_vars["beetle_saturn_cart"] = map_cart_str(
        "None", "Backup Memory", "Extended RAM (1MB)", "Extended RAM (4MB)",
        "The King of Fighters '95", "Ultraman: Hikari no Kyojin Densetsu", "Auto Detect");
    next_vars["yabasanshiro_addon_cart"] = map_cart_str("none", "512K_backup_ram", "1M_extended_ram", "4M_extended_ram", "none", "none", "4M_extended_ram");
    next_vars["kronos_addon_cartridge"] = map_cart_str("none", "512K_backup_ram", "1M_extended_ram", "4M_extended_ram", "none", "none", "4M_extended_ram");
    next_vars["yabause_addon_cartridge"] = map_cart_str("none", "none", "1M_ram", "4M_ram", "none", "none", "4M_ram");

    // Dynamically reconcile with any advertised core option keys & exact enum strings
    for (const auto& k : ctx->advertised_var_keys) {
        const auto& vals = ctx->advertised_var_values[k];
        if (vals.empty()) continue;
        std::string kl = storm_to_lower(k);

        if (kl.find("cart") != std::string::npos) {
            if (eff_cart == STORM_SATURN_CART_NONE) {
                next_vars[k] = pick_best_advertised_value(vals, {"none", "disabled"}, nullptr);
            } else if (eff_cart == STORM_SATURN_CART_BACKUP_RAM) {
                next_vars[k] = pick_best_advertised_value(vals, {"backup memory", "512k_backup_ram", "backup", "512k", "auto", "none"}, nullptr);
            } else if (eff_cart == STORM_SATURN_CART_EXT_RAM_1MB) {
                next_vars[k] = pick_best_advertised_value(vals, {"1m_extended_ram", "extended ram (1mb)", "dram_8mbit", "1m_ram", "extram1", "1mb", "8m"}, nullptr);
            } else if (eff_cart == STORM_SATURN_CART_EXT_RAM_4MB) {
                next_vars[k] = pick_best_advertised_value(vals, {"4m_extended_ram", "extended ram (4mb)", "dram_32mbit", "4m_ram", "extram4", "4mb", "32m"}, nullptr);
            } else if (eff_cart == STORM_SATURN_CART_ROM_KOF95) {
                next_vars[k] = pick_best_advertised_value(vals, {"rom_kof95", "the king of fighters '95", "kof95", "kof", "none"}, nullptr);
            } else if (eff_cart == STORM_SATURN_CART_ROM_ULTRAMAN) {
                next_vars[k] = pick_best_advertised_value(vals, {"rom_ultraman", "ultraman: hikari no kyojin densetsu", "ultraman", "none"}, nullptr);
            } else {
                next_vars[k] = pick_best_advertised_value(vals, {"auto", "auto detect", "autodetect", "4m_extended_ram", "4m_ram"}, nullptr);
            }
        } else if (kl == "kronos_resolution_mode") {
            next_vars[k] = pick_best_advertised_value(vals, {res_mode_kronos, "original"}, nullptr);
        } else if (kl == "kronos_videocoretype") {
            next_vars[k] = pick_best_advertised_value(vals, {allow_compute_rbg ? "opengl_compute" : "opengl", "opengl"}, nullptr);
        } else if (kl == "kronos_use_beetle_saves") {
            next_vars[k] = pick_best_advertised_value(vals, {"enabled", "on"}, nullptr);
        } else if (kl.find("resolution") != std::string::npos) {
            next_vars[k] = pick_best_advertised_value(vals, {res_mode_yab, res_str_x, res_mode_kronos, "original", "1x"}, nullptr);
        } else if (kl.find("region") != std::string::npos && kl.find("stv") == std::string::npos) {
            if (cfg.region == STORM_SATURN_REGION_JP) {
                next_vars[k] = pick_best_advertised_value(vals, {"japan", "jp"}, nullptr);
            } else if (cfg.region == STORM_SATURN_REGION_NA) {
                next_vars[k] = pick_best_advertised_value(vals, {"north_america", "north america", "usa", "us", "na"}, nullptr);
            } else if (cfg.region == STORM_SATURN_REGION_EU) {
                next_vars[k] = pick_best_advertised_value(vals, {"europe", "eu", "pal"}, nullptr);
            } else if (cfg.region == STORM_SATURN_REGION_TW) {
                next_vars[k] = pick_best_advertised_value(vals, {"asia (ntsc)", "taiwan", "tw", "auto", "auto detect"}, nullptr);
            } else if (cfg.region == STORM_SATURN_REGION_KR) {
                next_vars[k] = pick_best_advertised_value(vals, {"south korea", "korea", "kr", "auto", "auto detect"}, nullptr);
            } else {
                next_vars[k] = pick_best_advertised_value(vals, {"auto", "auto detect", "autodetect"}, nullptr);
            }
        } else if (kl.find("hle") != std::string::npos && kl.find("bios") != std::string::npos) {
            next_vars[k] = pick_best_advertised_value(vals, {force_hle ? "enabled" : "disabled",
                                                                  force_hle ? "on" : "off"}, nullptr);
        } else if (kl == "ymir_rtc_mode") {
            next_vars[k] = pick_best_advertised_value(vals, {"host", "virtual"}, nullptr);
        } else if (kl == "ymir_cdblock_lle") {
            next_vars[k] = pick_best_advertised_value(vals, {"disabled", "off"}, nullptr);
        } else if (kl == "ymir_sh2_clock") {
            next_vars[k] = pick_best_advertised_value(vals, {ymir_clock_str, "100"}, nullptr);
        } else if (kl == "ymir_cd_speed") {
            next_vars[k] = pick_best_advertised_value(vals, {cd_speed_str, "8x", "4x", "2x", "1x"}, nullptr);
        } else if (kl == "ymir_threaded_scsp") {
            next_vars[k] = pick_best_advertised_value(vals, {eff_threaded_scsp ? "enabled" : "disabled"}, nullptr);
        } else if (kl == "beetle_saturn_autortc") {
            next_vars[k] = pick_best_advertised_value(vals, {"enabled", "on"}, nullptr);
        } else if (kl == "beetle_saturn_autortc_lang" || kl == "yabasanshiro_system_language") {
            next_vars[k] = pick_best_advertised_value(vals, {"english", "japanese"}, nullptr);
        } else if (kl == "beetle_saturn_sh2_jit" || kl == "beetle_saturn_jit_scsp" || kl == "beetle_saturn_jit_scu") {
            next_vars[k] = pick_best_advertised_value(vals, {enable_jit ? "enabled" : "disabled"}, nullptr);
        } else if (kl == "beetle_saturn_sh2_interleave") {
            next_vars[k] = pick_best_advertised_value(vals, {beetle_interleave_str, "16", "8", "off"}, nullptr);
        } else if (kl == "beetle_saturn_midsync") {
            next_vars[k] = pick_best_advertised_value(vals, {"disabled", "off"}, nullptr);
        } else if (kl == "beetle_saturn_horizontal_blend") {
            next_vars[k] = pick_best_advertised_value(vals, {"disabled", "off"}, nullptr);
        } else if (kl == "beetle_saturn_cdimagecache") {
#ifdef ANDROID
            next_vars[k] = pick_best_advertised_value(vals, {"disabled", "off"}, nullptr);
#else
            next_vars[k] = pick_best_advertised_value(vals, {"enabled", "on"}, nullptr);
#endif
        } else if (kl == "beetle_saturn_save_method") {
            next_vars[k] = pick_best_advertised_value(vals, {"srm", "libretro"}, nullptr);
        } else if (kl == "ymir_threaded_deinterlacer") {
            next_vars[k] = pick_best_advertised_value(vals, {(eff_threaded_vdp && cfg.deinterlace) ? "enabled" : "disabled"}, nullptr);
        } else if (kl.find("deinterlace") != std::string::npos) {
            next_vars[k] = pick_best_advertised_value(vals, {cfg.deinterlace ? "enabled" : "disabled",
                                                                  cfg.deinterlace ? "bob" : "weave"}, nullptr);
        } else if (kl.find("mesh") != std::string::npos) {
            next_vars[k] = pick_best_advertised_value(vals, {cfg.transparent_mesh ? "enabled" : "disabled",
                                                                  cfg.transparent_mesh ? "improved" : "original"}, nullptr);
        } else if (kl == "yabasanshiro_polygon_mode") {
#ifdef ANDROID
            // Mali/Adreno GLES3 drops VDP1 sprites when gpu_tesselation is forced; keep perspective_correction
            next_vars[k] = pick_best_advertised_value(vals, {"perspective_correction", "cpu_tesselation"}, nullptr);
#else
            next_vars[k] = pick_best_advertised_value(vals, {cfg.transparent_mesh ? "gpu_tesselation" : "perspective_correction"}, nullptr);
#endif
        } else if (kl == "yabasanshiro_rbg_use_compute_shader") {
            next_vars[k] = pick_best_advertised_value(vals, {allow_compute_rbg ? "enabled" : "disabled"}, nullptr);
        } else if ((kl.find("sh2") != std::string::npos && kl.find("cache") != std::string::npos) || kl == "kronos_usecache") {
            next_vars[k] = pick_best_advertised_value(vals, {eff_sh2_cache ? "enabled" : "disabled"}, nullptr);
        } else if (kl.find("cpucache") != std::string::npos) {
            next_vars[k] = pick_best_advertised_value(vals, {beetle_cache_str, "data", "full", "disabled"}, nullptr);
        } else if (kl == "ymir_threaded_vdp1" || kl == "ymir_threaded_vdp2") {
            next_vars[k] = pick_best_advertised_value(vals, {eff_threaded_vdp ? "enabled" : "disabled"}, nullptr);
        } else if (kl == "yabasanshiro_multithread" || kl == "kronos_multithread") {
            next_vars[k] = pick_best_advertised_value(vals, {eff_threaded_vdp ? "enabled" : "disabled"}, nullptr);
        } else if (kl == "yabasanshiro_sh2coretype") {
            next_vars[k] = pick_best_advertised_value(vals, {enable_jit ? "dynarec" : "interpreter", "interpreter"}, nullptr);
        } else if (kl == "yabause_numthreads") {
            next_vars[k] = pick_best_advertised_value(vals, {yab_threads}, nullptr);
        } else if (kl == "beetle_saturn_initial_scanline") {
            std::string sl = std::to_string(std::clamp(cfg.first_scanline, 0, 40));
            next_vars[k] = pick_best_advertised_value(vals, {sl.c_str()}, nullptr);
        } else if (kl == "beetle_saturn_last_scanline") {
            std::string sl = std::to_string(std::clamp(cfg.last_scanline, 210, 239));
            next_vars[k] = pick_best_advertised_value(vals, {sl.c_str()}, nullptr);
        } else if (kl == "beetle_saturn_horizontal_overscan") {
            next_vars[k] = pick_best_advertised_value(vals, {(cfg.overscan_crop > 0) ? "60" : "0"}, nullptr);
        } else if (kl == "yabasanshiro_frameskip") {
            next_vars[k] = pick_best_advertised_value(vals, {yab_frameskip ? "enabled" : "disabled"}, nullptr);
        } else if (kl.find("frameskip") != std::string::npos || kl == "kronos_skipframe") {
            std::string fs = std::to_string(std::clamp(cfg.frame_skip, 0, 5));
            next_vars[k] = pick_best_advertised_value(vals, {fs.c_str(), cfg.frame_skip > 0 ? "enabled" : "disabled"}, nullptr);
        }
    }

    if (next_vars != ctx->core_vars) {
        ctx->core_vars.swap(next_vars);
        ctx->vars_dirty = true;
    }
}

// -----------------------------------------------------------------------------
// Libretro Callbacks
// -----------------------------------------------------------------------------
static void RETRO_CALLCONV storm_retro_log(enum retro_log_level level, const char* fmt, ...) {
    if (!fmt) return;
#ifdef __ANDROID__
    if (level < RETRO_LOG_INFO) return;
    int prio = (level >= RETRO_LOG_ERROR) ? ANDROID_LOG_ERROR
             : (level == RETRO_LOG_WARN) ? ANDROID_LOG_WARN
             : ANDROID_LOG_INFO;
    va_list ap;
    va_start(ap, fmt);
    __android_log_vprint(prio, "StormSaturnCore", fmt, ap);
    va_end(ap);
#else
    if (level < RETRO_LOG_ERROR) return;
    va_list ap;
    va_start(ap, fmt);
    std::vfprintf(stderr, fmt, ap);
    va_end(ap);
#endif
}

static bool RETRO_CALLCONV storm_retro_env(unsigned cmd, void* data) {
    StormSaturnContext* ctx = active_ctx_or_global();
    if (!ctx) return false;

    // Handle exact cmd before masking RETRO_ENVIRONMENT_EXPERIMENTAL (44 collides with SET_SERIALIZATION_QUIRKS)
    switch (cmd) {
        case RETRO_ENVIRONMENT_SET_HW_SHARED_CONTEXT:
            return false;
        default:
            break;
    }

    const unsigned base_cmd = cmd & ~RETRO_ENVIRONMENT_EXPERIMENTAL;

    switch (base_cmd) {
        case RETRO_ENVIRONMENT_SET_ROTATION: {
            if (!data) return false;
            unsigned rot = *static_cast<const unsigned*>(data);
            ctx->rotation_deg = static_cast<int>((rot & 3u) * 90u);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_OVERSCAN: {
            if (data) *static_cast<bool*>(data) = (ctx->cfg.overscan_crop == 0);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_CAN_DUPE: {
            if (data) *static_cast<bool*>(data) = true;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_MESSAGE: {
            return true;
        }
        case RETRO_ENVIRONMENT_SHUTDOWN: {
            return true;
        }
        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL: {
            return true;
        }
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: {
            if (!data) return false;
            const CompilerConfig comp = get_compiler_state(ctx);
            if (!comp.active_system_dir.empty()) {
                ctx->active_system_dir = comp.active_system_dir;
                *static_cast<const char**>(data) = ctx->active_system_dir.c_str();
            } else {
                ctx->active_system_dir.clear();
                *static_cast<const char**>(data) = ctx->cfg.system_dir[0] ? ctx->cfg.system_dir : ".";
            }
            return true;
        }
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
        case RETRO_ENVIRONMENT_GET_CORE_ASSETS_DIRECTORY: {
            if (!data) return false;
            *static_cast<const char**>(data) = ctx->cfg.save_dir[0]
                ? ctx->cfg.save_dir
                : (ctx->cfg.system_dir[0] ? ctx->cfg.system_dir : ".");
            return true;
        }
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: {
            if (!data) return false;
            enum retro_pixel_format fmt = *static_cast<const enum retro_pixel_format*>(data);
            if (fmt == RETRO_PIXEL_FORMAT_XRGB8888 ||
                fmt == RETRO_PIXEL_FORMAT_RGB565 ||
                fmt == RETRO_PIXEL_FORMAT_0RGB1555) {
                ctx->pixel_format = static_cast<unsigned>(fmt);
                return true;
            }
            return false;
        }
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:
        case (RETRO_ENVIRONMENT_SET_SUPPORT_ACHIEVEMENTS & ~RETRO_ENVIRONMENT_EXPERIMENTAL):
        case RETRO_ENVIRONMENT_SET_SUBSYSTEM_INFO: {
            return true;
        }
        case RETRO_ENVIRONMENT_SET_SERIALIZATION_QUIRKS: {
            return true;
        }
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME: {
            if (data) ctx->support_no_game = *static_cast<const bool*>(data);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_DISK_CONTROL_INTERFACE_VERSION: {
            if (data) *static_cast<unsigned*>(data) = 1;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_INTERFACE: {
            if (!data) return false;
            ctx->disk_cb = *static_cast<const struct retro_disk_control_callback*>(data);
            ctx->has_disk_cb = true;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_EXT_INTERFACE: {
            if (!data) return false;
            ctx->disk_ext_cb = *static_cast<const struct retro_disk_control_ext_callback*>(data);
            ctx->has_disk_ext_cb = true;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_HW_RENDER: {
            if (!data) return false;
            auto* cb = static_cast<struct retro_hw_render_callback*>(data);
            bool supported = false;
#ifdef ANDROID
            supported = (cb->context_type == RETRO_HW_CONTEXT_OPENGLES3 ||
                         cb->context_type == RETRO_HW_CONTEXT_OPENGLES2 ||
                         cb->context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION);
#else
            supported = (cb->context_type == RETRO_HW_CONTEXT_OPENGL ||
                         cb->context_type == RETRO_HW_CONTEXT_OPENGL_CORE);
#endif
            if (!supported) return false;
            cb->get_current_framebuffer = hw_get_current_framebuffer;
            cb->get_proc_address = hw_get_proc_address;
            ctx->hw_cb = *cb;
            ctx->hw_render_requested = true;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER: {
            if (!data) return false;
#ifdef ANDROID
            *static_cast<unsigned*>(data) = RETRO_HW_CONTEXT_OPENGLES3;
#else
            *static_cast<unsigned*>(data) = RETRO_HW_CONTEXT_OPENGL_CORE;
#endif
            return true;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            if (!data) return true;
            auto* var = static_cast<struct retro_variable*>(data);
            if (!var->key) return false;
            auto it = ctx->core_vars.find(var->key);
            if (it != ctx->core_vars.end()) {
                var->value = it->second.c_str();
                return true;
            }
            var->value = nullptr;
            return false;
        }
        case RETRO_ENVIRONMENT_SET_VARIABLES: {
            if (!data) return true;
            const auto* vars = static_cast<const struct retro_variable*>(data);
            for (size_t i = 0; vars[i].key != nullptr; ++i) {
                record_advertised_variable(ctx, vars[i].key, vars[i].value);
            }
            apply_config_to_core_vars(ctx);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: {
            if (!data) return false;
            *static_cast<bool*>(data) = ctx->vars_dirty;
            ctx->vars_dirty = false;
            return true;
        }
        case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: {
            if (data) *static_cast<unsigned*>(data) = 2;
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_INTL: {
            if (!data) return true;
            const struct retro_core_option_definition* defs = (base_cmd == RETRO_ENVIRONMENT_SET_CORE_OPTIONS)
                ? static_cast<const struct retro_core_option_definition*>(data)
                : static_cast<const struct retro_core_options_intl*>(data)->us;
            if (!defs) return true;
            for (size_t i = 0; defs[i].key != nullptr; ++i) {
                std::vector<std::string> vals;
                for (size_t v = 0; v < RETRO_NUM_CORE_OPTION_VALUES_MAX && defs[i].values[v].value != nullptr; ++v) {
                    vals.emplace_back(defs[i].values[v].value);
                }
                std::string k(defs[i].key);
                if (ctx->advertised_var_values.find(k) == ctx->advertised_var_values.end()) {
                    ctx->advertised_var_keys.push_back(k);
                }
                ctx->advertised_var_values[k] = vals;
                if (ctx->core_vars.find(k) == ctx->core_vars.end() && defs[i].default_value) {
                    ctx->core_vars[k] = defs[i].default_value;
                }
            }
            apply_config_to_core_vars(ctx);
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL: {
            if (!data) return true;
            const struct retro_core_options_v2* v2 = (base_cmd == RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2)
                ? static_cast<const struct retro_core_options_v2*>(data)
                : static_cast<const struct retro_core_options_v2_intl*>(data)->us;
            if (!v2 || !v2->definitions) return true;
            for (size_t i = 0; v2->definitions[i].key != nullptr; ++i) {
                const auto& def = v2->definitions[i];
                std::vector<std::string> vals;
                for (size_t v = 0; v < RETRO_NUM_CORE_OPTION_VALUES_MAX && def.values[v].value != nullptr; ++v) {
                    vals.emplace_back(def.values[v].value);
                }
                std::string k(def.key);
                if (ctx->advertised_var_values.find(k) == ctx->advertised_var_values.end()) {
                    ctx->advertised_var_keys.push_back(k);
                }
                ctx->advertised_var_values[k] = vals;
                if (ctx->core_vars.find(k) == ctx->core_vars.end() && def.default_value) {
                    ctx->core_vars[k] = def.default_value;
                }
            }
            apply_config_to_core_vars(ctx);
            return true;
        }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_UPDATE_DISPLAY_CALLBACK: {
            return true;
        }
        case (RETRO_ENVIRONMENT_SET_MEMORY_MAPS & ~RETRO_ENVIRONMENT_EXPERIMENTAL): {
            if (!data) return false;
            const auto* mmap = static_cast<const struct retro_memory_map*>(data);
            ctx->mem_descs.clear();
            if (mmap->descriptors && mmap->num_descriptors > 0) {
                ctx->mem_descs.assign(mmap->descriptors, mmap->descriptors + mmap->num_descriptors);
            }
            return true;
        }
        case RETRO_ENVIRONMENT_SET_GEOMETRY: {
            if (!data) return false;
            const auto* geom = static_cast<const struct retro_game_geometry*>(data);
            if (geom->base_width > 0 && geom->base_height > 0) {
                ctx->frame_w = static_cast<int>(geom->base_width);
                ctx->frame_h = static_cast<int>(geom->base_height);
            }
            if (geom->aspect_ratio > 0.1f) {
                ctx->frame_aspect = geom->aspect_ratio;
            }
            if (ctx->hw_gl.active && geom->max_width > 0 && geom->max_height > 0) {
                hw_gl_resize_fbo(ctx->hw_gl,
                                 std::max(static_cast<int>(geom->max_width), ctx->hw_gl.width),
                                 std::max(static_cast<int>(geom->max_height), ctx->hw_gl.height));
            }
            return true;
        }
        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO: {
            if (!data) return false;
            const auto* av = static_cast<const struct retro_system_av_info*>(data);
            if (av->geometry.base_width > 0 && av->geometry.base_height > 0) {
                ctx->frame_w = static_cast<int>(av->geometry.base_width);
                ctx->frame_h = static_cast<int>(av->geometry.base_height);
            }
            if (av->geometry.aspect_ratio > 0.1f) ctx->frame_aspect = av->geometry.aspect_ratio;
            if (av->timing.fps > 1.0) ctx->frame_fps = static_cast<float>(av->timing.fps);
            if (av->timing.sample_rate > 1000.0) {
                ctx->source_sample_rate = av->timing.sample_rate;
                sync_audio_atomics(ctx);
            }
            return true;
        }
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE: {
            if (!data) return false;
            static_cast<struct retro_log_callback*>(data)->log = storm_retro_log;
            return true;
        }
        case (RETRO_ENVIRONMENT_GET_INPUT_BITMASKS & ~RETRO_ENVIRONMENT_EXPERIMENTAL): {
            return true;
        }
        case RETRO_ENVIRONMENT_GET_LANGUAGE: {
            if (data) *static_cast<unsigned*>(data) = RETRO_LANGUAGE_ENGLISH;
            return true;
        }
        case (RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE & ~RETRO_ENVIRONMENT_EXPERIMENTAL): {
            if (data) {
                const int mask = (ctx->suppress_video_frame ? 0 : 1) |
                                 (ctx->suppress_audio_frame.load(std::memory_order_acquire) ? 0 : 2) |
                                 (ctx->audio_ff_mult_atomic.load(std::memory_order_relaxed) > 1.05f ? 4 : 0);
                *static_cast<int*>(data) = mask;
            }
            return true;
        }
        case (RETRO_ENVIRONMENT_GET_FASTFORWARDING & ~RETRO_ENVIRONMENT_EXPERIMENTAL): {
            if (data) *static_cast<bool*>(data) = (ctx->audio_ff_mult_atomic.load(std::memory_order_relaxed) > 1.05f);
            return true;
        }
        case RETRO_ENVIRONMENT_GET_JIT_CAPABLE: {
            if (data) *static_cast<bool*>(data) = storm_jit_probe_wx_executable();
            return true;
        }
        case RETRO_ENVIRONMENT_EXEC_MEM_ALLOC: {
            if (!data) return false;
            auto* req = static_cast<struct retro_exec_mem_alloc*>(data);
            if (req->size == 0) {
                const bool ok = storm_jit_probe_wx_executable();
                req->mode = ok ? RETRO_EXEC_MEM_MODE_RWX : RETRO_EXEC_MEM_MODE_UNAVAILABLE;
                req->rx = nullptr;
                req->rw = nullptr;
                return ok;
            }
            unsigned mode = RETRO_EXEC_MEM_MODE_UNAVAILABLE;
            void* rw = nullptr;
            void* rx = storm_jit_exec_mem_alloc(req->size, &mode, &rw);
            if (!rx) return false;
            req->mode = mode;
            req->rx = rx;
            req->rw = rw;
            track_ctx_exec_mem(ctx, rx, req->size);
            return true;
        }
        case RETRO_ENVIRONMENT_EXEC_MEM_FREE: {
            if (!data) return false;
            const auto* req = static_cast<const struct retro_exec_mem_free*>(data);
            untrack_and_free_ctx_exec_mem(ctx, req->rx);
            return true;
        }
        default:
            return false;
    }
}

static void publish_front_frame(StormSaturnContext* ctx) {
    std::lock_guard<std::mutex> flk(ctx->frame_mu);
    ctx->frame_front_rgba.swap(ctx->frame_rgba);
    ctx->front_w = ctx->frame_w;
    ctx->front_h = ctx->frame_h;
    ctx->front_fps = ctx->frame_fps;
    ctx->front_aspect = ctx->frame_aspect;
    pp_bump_frame_seq();
}

struct ColorExpandLuts {
    uint32_t r5[32]{};
    uint32_t g5[32]{};
    uint32_t g6[64]{};
    uint32_t b5_alpha[32]{};

    ColorExpandLuts() {
        for (uint32_t i = 0; i < 32; ++i) {
            const uint32_t v5 = (i << 3) | (i >> 2);
            r5[i] = v5;
            g5[i] = v5 << 8;
            b5_alpha[i] = (v5 << 16) | 0xFF000000u;
        }
        for (uint32_t i = 0; i < 64; ++i) {
            const uint32_t v6 = (i << 2) | (i >> 4);
            g6[i] = v6 << 8;
        }
    }
};

static const ColorExpandLuts& get_color_expand_luts() {
    static const ColorExpandLuts kLuts;
    return kLuts;
}

#if defined(_M_X64) || defined(__x86_64__)
static bool cpu_has_ssse3() {
#if defined(__SSSE3__)
    return true;
#elif defined(_MSC_VER)
    static const bool has = []() {
        int info[4]{};
        __cpuid(info, 1);
        return (info[2] & (1 << 9)) != 0;
    }();
    return has;
#else
    return false;
#endif
}

static void convert_xrgb8888_row_x64(const uint32_t* row, uint32_t* dst, int count, bool set_opaque_alpha) {
    int x = 0;
#if defined(_MSC_VER) || defined(__SSSE3__)
    if (cpu_has_ssse3()) {
        const __m128i shuf = _mm_setr_epi8(2, 1, 0, 3, 6, 5, 4, 7, 10, 9, 8, 11, 14, 13, 12, 15);
        const __m128i v_alpha = _mm_set1_epi32(set_opaque_alpha ? static_cast<int>(0xFF000000u) : 0);
        for (; x + 4 <= count; x += 4) {
            __m128i v = _mm_loadu_si128(reinterpret_cast<const __m128i*>(row + x));
            v = _mm_shuffle_epi8(v, shuf);
            if (set_opaque_alpha) {
                v = _mm_or_si128(v, v_alpha);
            }
            _mm_storeu_si128(reinterpret_cast<__m128i*>(dst + x), v);
        }
    } else
#endif
    {
        const __m128i v_alpha = _mm_set1_epi32(static_cast<int>(0xFF000000u));
        const __m128i v_gmask = _mm_set1_epi32(set_opaque_alpha ? 0x0000FF00 : static_cast<int>(0xFF00FF00u));
        const __m128i v_bmask = _mm_set1_epi32(0x000000FF);
        for (; x + 4 <= count; x += 4) {
            __m128i v = _mm_loadu_si128(reinterpret_cast<const __m128i*>(row + x));
            __m128i r = _mm_and_si128(_mm_srli_epi32(v, 16), v_bmask);
            __m128i b = _mm_slli_epi32(_mm_and_si128(v, v_bmask), 16);
            __m128i g = _mm_and_si128(v, v_gmask);
            __m128i out = _mm_or_si128(_mm_or_si128(r, b), g);
            if (set_opaque_alpha) {
                out = _mm_or_si128(out, v_alpha);
            }
            _mm_storeu_si128(reinterpret_cast<__m128i*>(dst + x), out);
        }
    }
    const uint32_t alpha_or = set_opaque_alpha ? 0xFF000000u : 0u;
    const uint32_t keep_mask = set_opaque_alpha ? 0x0000FF00u : 0xFF00FF00u;
    for (; x < count; ++x) {
        uint32_t px = row[x];
        dst[x] = ((px >> 16) & 0xFFu) | (px & keep_mask) | ((px & 0xFFu) << 16) | alpha_or;
    }
}
#endif

static void RETRO_CALLCONV storm_video_refresh(const void* data, unsigned width, unsigned height, size_t pitch) {
    StormSaturnContext* ctx = active_ctx_or_global();
    if (!ctx) return;
    if (ctx->suppress_video_frame) {
        ctx->frame_duped = true;
        return;
    }
    if (!data) {
        ctx->frame_duped = true;
        return;
    }
    if (width == 0 || height == 0) return;

    ctx->frame_duped = false;
    const int w = static_cast<int>(width);
    const int h = static_cast<int>(height);
    ctx->frame_w = w;
    ctx->frame_h = h;

    if (data == RETRO_HW_FRAME_BUFFER_VALID) {
        if (ctx->hw_gl.active) {
            hw_gl_readback_rgba(ctx->hw_gl, w, h, ctx->hw_cb.bottom_left_origin, ctx->frame_rgba);
            publish_front_frame(ctx);
        }
        return;
    }

    ctx->frame_rgba.resize(static_cast<size_t>(w) * static_cast<size_t>(h));
    const uint8_t* src_bytes = static_cast<const uint8_t*>(data);

    if (ctx->pixel_format == RETRO_PIXEL_FORMAT_XRGB8888) {
#if defined(__aarch64__)
        const uint8x16_t v_alpha = vdupq_n_u8(0xFFu);
        for (int y = 0; y < h; ++y) {
            const uint8_t* row_b = src_bytes + static_cast<size_t>(y) * pitch;
            uint8_t* dst_b = reinterpret_cast<uint8_t*>(ctx->frame_rgba.data() + static_cast<size_t>(y) * w);
            int x = 0;
            for (; x + 16 <= w; x += 16) {
                uint8x16x4_t px = vld4q_u8(row_b + x * 4);
                uint8x16x4_t out_px;
                out_px.val[0] = px.val[2];
                out_px.val[1] = px.val[1];
                out_px.val[2] = px.val[0];
                out_px.val[3] = v_alpha;
                vst4q_u8(dst_b + x * 4, out_px);
            }
            const uint32_t* row = reinterpret_cast<const uint32_t*>(row_b);
            uint32_t* dst = reinterpret_cast<uint32_t*>(dst_b);
            for (; x < w; ++x) {
                uint32_t px = row[x];
                dst[x] = ((px >> 16) & 0xFFu) | (px & 0x0000FF00u) | ((px & 0xFFu) << 16) | 0xFF000000u;
            }
        }
#elif defined(_M_X64) || defined(__x86_64__)
        for (int y = 0; y < h; ++y) {
            const uint32_t* row = reinterpret_cast<const uint32_t*>(src_bytes + static_cast<size_t>(y) * pitch);
            uint32_t* dst = ctx->frame_rgba.data() + static_cast<size_t>(y) * w;
            convert_xrgb8888_row_x64(row, dst, w, true);
        }
#else
        for (int y = 0; y < h; ++y) {
            const uint32_t* row = reinterpret_cast<const uint32_t*>(src_bytes + static_cast<size_t>(y) * pitch);
            uint32_t* dst = ctx->frame_rgba.data() + static_cast<size_t>(y) * w;
            for (int x = 0; x < w; ++x) {
                uint32_t px = row[x];
                dst[x] = ((px >> 16) & 0xFFu) | (px & 0x0000FF00u) | ((px & 0xFFu) << 16) | 0xFF000000u;
            }
        }
#endif
    } else if (ctx->pixel_format == RETRO_PIXEL_FORMAT_RGB565) {
        const auto& luts = get_color_expand_luts();
        for (int y = 0; y < h; ++y) {
            const uint16_t* row = reinterpret_cast<const uint16_t*>(src_bytes + static_cast<size_t>(y) * pitch);
            uint32_t* dst = ctx->frame_rgba.data() + static_cast<size_t>(y) * w;
            for (int x = 0; x < w; ++x) {
                const uint16_t c = row[x];
                dst[x] = luts.r5[(c >> 11) & 0x1Fu] | luts.g6[(c >> 5) & 0x3Fu] | luts.b5_alpha[c & 0x1Fu];
            }
        }
    } else { // RETRO_PIXEL_FORMAT_0RGB1555
        const auto& luts = get_color_expand_luts();
        for (int y = 0; y < h; ++y) {
            const uint16_t* row = reinterpret_cast<const uint16_t*>(src_bytes + static_cast<size_t>(y) * pitch);
            uint32_t* dst = ctx->frame_rgba.data() + static_cast<size_t>(y) * w;
            for (int x = 0; x < w; ++x) {
                const uint16_t c = row[x];
                dst[x] = luts.r5[(c >> 10) & 0x1Fu] | luts.g5[(c >> 5) & 0x1Fu] | luts.b5_alpha[c & 0x1Fu];
            }
        }
    }
    publish_front_frame(ctx);
}

static void flush_audio_batch_scratch_locked(StormSaturnContext* ctx) {
    if (!ctx || ctx->audio_batch_scratch.empty()) return;
    const int frames = static_cast<int>(ctx->audio_batch_scratch.size() / 2u);
    if (frames > 0) {
        ctx->audio.push_source_frames(
            ctx->audio_batch_scratch.data(),
            frames,
            ctx->audio_sample_rate_atomic.load(std::memory_order_relaxed),
            ctx->audio_master_vol_atomic.load(std::memory_order_relaxed),
            ctx->audio_interp_mode_atomic.load(std::memory_order_relaxed),
            ctx->audio_ff_mult_atomic.load(std::memory_order_relaxed));
    }
    ctx->audio_batch_scratch.clear();
}

static void RETRO_CALLCONV storm_audio_sample(int16_t left, int16_t right) {
    StormSaturnContext* ctx = active_ctx_or_global();
    if (!ctx || ctx->suppress_audio_frame.load(std::memory_order_acquire)) return;
    std::lock_guard<std::mutex> alk(ctx->audio_producer_mu);
    ctx->audio_batch_scratch.push_back(left);
    ctx->audio_batch_scratch.push_back(right);
}

static size_t RETRO_CALLCONV storm_audio_sample_batch(const int16_t* data, size_t frames) {
    StormSaturnContext* ctx = active_ctx_or_global();
    if (!ctx || ctx->suppress_audio_frame.load(std::memory_order_acquire) || !data || frames == 0) return frames;
    std::lock_guard<std::mutex> alk(ctx->audio_producer_mu);
    flush_audio_batch_scratch_locked(ctx);
    ctx->audio.push_source_frames(
        data,
        static_cast<int>(frames),
        ctx->audio_sample_rate_atomic.load(std::memory_order_relaxed),
        ctx->audio_master_vol_atomic.load(std::memory_order_relaxed),
        ctx->audio_interp_mode_atomic.load(std::memory_order_relaxed),
        ctx->audio_ff_mult_atomic.load(std::memory_order_relaxed));
    ctx->audio_batch_cb_count.fetch_add(1u, std::memory_order_relaxed);
    return frames;
}

static void RETRO_CALLCONV storm_input_poll() {
    // State is pushed via storm_saturn_set_keys / storm_saturn_set_analog
}

static int16_t RETRO_CALLCONV storm_input_state(unsigned port, unsigned device, unsigned index, unsigned id) {
    StormSaturnContext* ctx = active_ctx_or_global();
    if (!ctx || port > 1) return 0;

    uint32_t m = 0;
    int16_t lx = 0, ly = 0;
    uint16_t lt = 0, rt = 0;
    if (FastInputSlot* slot = find_fast_input(ctx)) {
        m = slot->keys[port].load(std::memory_order_relaxed);
        unpack_analog(slot->analog[port].load(std::memory_order_relaxed), lx, ly, lt, rt);
    } else {
        m = ctx->pad_mask[port];
        lx = ctx->analog_lx[port];
        ly = ctx->analog_ly[port];
        lt = ctx->analog_ltrig[port];
        rt = ctx->analog_rtrig[port];
    }
    const unsigned base_dev = device & RETRO_DEVICE_MASK;

    if (base_dev == RETRO_DEVICE_JOYPAD) {
        // Libretro Saturn RetroPad convention across Beetle/YabaSanshiro/Ymir:
        // JOYPAD_B->Saturn A, JOYPAD_A->Saturn B, JOYPAD_Y->Saturn X, JOYPAD_X->Saturn Y,
        // JOYPAD_L2->L, JOYPAD_R2->R. Beetle/Ymir map JOYPAD_R->C and JOYPAD_L->Z,
        // whereas YabaSanshiro/Yabause map JOYPAD_L->C and JOYPAD_R->Z.
        const bool yaba_cz_order =
            (ctx->disc_info.active_core_id == STORM_SATURN_CORE_YABASANSHIRO ||
             ctx->disc_info.active_core_id == STORM_SATURN_CORE_YABAUSE);
        const uint32_t mask_joypad_r = yaba_cz_order ? STORM_SATURN_KEY_Z : STORM_SATURN_KEY_C;
        const uint32_t mask_joypad_l = yaba_cz_order ? STORM_SATURN_KEY_C : STORM_SATURN_KEY_Z;

        auto map_mask = [&]() -> int16_t {
            int16_t bits = 0;
            if (m & STORM_SATURN_KEY_A)     bits |= (1 << RETRO_DEVICE_ID_JOYPAD_B);
            if (m & STORM_SATURN_KEY_X)     bits |= (1 << RETRO_DEVICE_ID_JOYPAD_Y);
            if (m & STORM_SATURN_KEY_START) bits |= (1 << RETRO_DEVICE_ID_JOYPAD_START);
            if (m & STORM_SATURN_KEY_UP)    bits |= (1 << RETRO_DEVICE_ID_JOYPAD_UP);
            if (m & STORM_SATURN_KEY_DOWN)  bits |= (1 << RETRO_DEVICE_ID_JOYPAD_DOWN);
            if (m & STORM_SATURN_KEY_LEFT)  bits |= (1 << RETRO_DEVICE_ID_JOYPAD_LEFT);
            if (m & STORM_SATURN_KEY_RIGHT) bits |= (1 << RETRO_DEVICE_ID_JOYPAD_RIGHT);
            if (m & STORM_SATURN_KEY_B)     bits |= (1 << RETRO_DEVICE_ID_JOYPAD_A);
            if (m & mask_joypad_r)          bits |= (1 << RETRO_DEVICE_ID_JOYPAD_R);
            if (m & STORM_SATURN_KEY_Y)     bits |= (1 << RETRO_DEVICE_ID_JOYPAD_X);
            if (m & mask_joypad_l)          bits |= (1 << RETRO_DEVICE_ID_JOYPAD_L);
            if (m & STORM_SATURN_KEY_L)     bits |= (1 << RETRO_DEVICE_ID_JOYPAD_L2);
            if (m & STORM_SATURN_KEY_R)     bits |= (1 << RETRO_DEVICE_ID_JOYPAD_R2);
            return bits;
        };

        if (id == RETRO_DEVICE_ID_JOYPAD_MASK) {
            return map_mask();
        }
        switch (id) {
            case RETRO_DEVICE_ID_JOYPAD_B:      return (m & STORM_SATURN_KEY_A) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_Y:      return (m & STORM_SATURN_KEY_X) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_SELECT: return 0;
            case RETRO_DEVICE_ID_JOYPAD_START:  return (m & STORM_SATURN_KEY_START) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_UP:     return (m & STORM_SATURN_KEY_UP) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_DOWN:   return (m & STORM_SATURN_KEY_DOWN) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_LEFT:   return (m & STORM_SATURN_KEY_LEFT) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_RIGHT:  return (m & STORM_SATURN_KEY_RIGHT) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_A:      return (m & STORM_SATURN_KEY_B) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_X:      return (m & STORM_SATURN_KEY_Y) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_L:      return (m & mask_joypad_l) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_R:      return (m & mask_joypad_r) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_L2:     return (m & STORM_SATURN_KEY_L) ? 1 : 0;
            case RETRO_DEVICE_ID_JOYPAD_R2:     return (m & STORM_SATURN_KEY_R) ? 1 : 0;
            default: return 0;
        }
    }

    if (base_dev == RETRO_DEVICE_ANALOG) {
        if (index == RETRO_DEVICE_INDEX_ANALOG_LEFT) {
            if (id == RETRO_DEVICE_ID_ANALOG_X) return lx;
            if (id == RETRO_DEVICE_ID_ANALOG_Y) return ly;
        } else if (index == RETRO_DEVICE_INDEX_ANALOG_BUTTON) {
            if (id == RETRO_DEVICE_ID_JOYPAD_L2) return static_cast<int16_t>(std::min<uint16_t>(lt, 32767));
            if (id == RETRO_DEVICE_ID_JOYPAD_R2) return static_cast<int16_t>(std::min<uint16_t>(rt, 32767));
        }
    }

    return 0;
}

// -----------------------------------------------------------------------------
// Saturn Memory Map & Descriptor Lookup (Work RAM Low 0x00200000 + High 0x06000000)
// -----------------------------------------------------------------------------
static const retro_memory_descriptor* find_descriptor_for_bus_addr(const StormSaturnContext* ctx,
                                                                   uint32_t real_address,
                                                                   size_t* out_offset) {
    if (!ctx || ctx->mem_descs.empty()) return nullptr;
    for (const auto& desc : ctx->mem_descs) {
        if (!desc.ptr || desc.len == 0) continue;
        if (desc.select == 0) {
            if (real_address >= desc.start && real_address < desc.start + desc.len) {
                *out_offset = real_address - desc.start;
                return &desc;
            }
        } else {
            if ((real_address & desc.select) == (desc.start & desc.select)) {
                uint32_t reduced = real_address & ~static_cast<uint32_t>(desc.select);
                uint32_t disconnect_mask = static_cast<uint32_t>(desc.disconnect);
                while (disconnect_mask) {
                    uint32_t tmp = (disconnect_mask - 1u) & ~disconnect_mask;
                    reduced = (reduced & tmp) | ((reduced >> 1) & ~tmp);
                    disconnect_mask = (disconnect_mask & (disconnect_mask - 1u)) >> 1;
                }
                if (reduced < desc.len) {
                    *out_offset = reduced;
                    return &desc;
                }
            }
        }
    }
    return nullptr;
}

static uint8_t read_desc_byte(const retro_memory_descriptor* desc, size_t offset) {
    const uint8_t* base = static_cast<const uint8_t*>(desc->ptr) + desc->offset;
    size_t eff_off = offset;
    if (!(desc->flags & RETRO_MEMDESC_BIGENDIAN)) {
        if ((desc->flags & RETRO_MEMDESC_MINSIZE_4) && ((offset ^ 3u) < desc->len)) {
            eff_off = offset ^ 3u;
        } else if ((desc->flags & RETRO_MEMDESC_MINSIZE_2) && ((offset ^ 1u) < desc->len)) {
            eff_off = offset ^ 1u;
        }
    }
    return base[eff_off];
}

static void write_desc_byte(const retro_memory_descriptor* desc, size_t offset, uint8_t val) {
    uint8_t* base = static_cast<uint8_t*>(desc->ptr) + desc->offset;
    size_t eff_off = offset;
    if (!(desc->flags & RETRO_MEMDESC_BIGENDIAN)) {
        if ((desc->flags & RETRO_MEMDESC_MINSIZE_4) && ((offset ^ 3u) < desc->len)) {
            eff_off = offset ^ 3u;
        } else if ((desc->flags & RETRO_MEMDESC_MINSIZE_2) && ((offset ^ 1u) < desc->len)) {
            eff_off = offset ^ 1u;
        }
    }
    base[eff_off] = val;
}

static size_t sysram_effective_offset(const StormSaturnContext* ctx, size_t off, size_t sys_len) {
    // Keep Big-Endian SH-2 byte ordering consistent with memory descriptors
    if (ctx && ctx->cfg.core_id == STORM_SATURN_CORE_BEETLE && (off ^ 1u) < sys_len) {
        return off ^ 1u;
    }
    return off;
}

static bool map_bus_addr_to_sysram_offset(const StormSaturnContext* ctx, uint32_t addr, size_t sys_len, size_t& out_off) {
    uint32_t phys = addr & 0x1FFFFFFFu;
    if (sys_len >= 2u * 1024u * 1024u) {
        if (phys >= 0x00200000u && phys <= 0x002FFFFFu) {
            out_off = sysram_effective_offset(ctx, static_cast<size_t>(phys - 0x00200000u), sys_len);
            return true;
        }
        if (phys >= 0x06000000u && phys <= 0x060FFFFFu) {
            out_off = sysram_effective_offset(ctx, 0x100000u + static_cast<size_t>(phys - 0x06000000u), sys_len);
            return true;
        }
    } else if (phys >= 0x06000000u && static_cast<size_t>(phys - 0x06000000u) < sys_len) {
        out_off = sysram_effective_offset(ctx, static_cast<size_t>(phys - 0x06000000u), sys_len);
        return true;
    }
    return false;
}

static size_t descriptor_contiguous_span(const retro_memory_descriptor* desc, uint32_t addr, size_t off) {
    if (!desc || off >= desc->len) return 0;
    size_t span = desc->len - off;
    const uint32_t mask = static_cast<uint32_t>(desc->select) | static_cast<uint32_t>(desc->disconnect);
    if (mask != 0) {
        const uint32_t block_size = mask & (~mask + 1u);
        const size_t rem_in_block = static_cast<size_t>(block_size - (addr & (block_size - 1u)));
        span = std::min(span, rem_in_block);
    }
    return std::max<size_t>(span, 1u);
}

static size_t read_saturn_bus_bytes(const StormSaturnContext* ctx, uint32_t bus_addr, uint8_t* dst, size_t len) {
    if (!ctx || !dst || len == 0 || !ctx->game_loaded) return 0;
    size_t copied = 0;

    const uint8_t* sys_ptr = nullptr;
    size_t sys_len = 0;
    if (ctx->api.retro_get_memory_data && ctx->api.retro_get_memory_size) {
        sys_ptr = static_cast<const uint8_t*>(ctx->api.retro_get_memory_data(RETRO_MEMORY_SYSTEM_RAM));
        sys_len = ctx->api.retro_get_memory_size(RETRO_MEMORY_SYSTEM_RAM);
    }

    for (size_t i = 0; i < len;) {
        uint32_t addr = bus_addr + static_cast<uint32_t>(i);
        size_t off = 0;
        const auto* desc = find_descriptor_for_bus_addr(ctx, addr, &off);
        uint32_t eff_addr = addr;
        if (!desc) {
            eff_addr = addr ^ 0x20000000u;
            desc = find_descriptor_for_bus_addr(ctx, eff_addr, &off);
        }
        if (desc) {
            const size_t span = descriptor_contiguous_span(desc, eff_addr, off);
            const size_t chunk = std::min(len - i, span);
            const bool word_swapped = !(desc->flags & RETRO_MEMDESC_BIGENDIAN) &&
                                      (desc->flags & (RETRO_MEMDESC_MINSIZE_2 | RETRO_MEMDESC_MINSIZE_4));
            if (!word_swapped) {
                const uint8_t* base = static_cast<const uint8_t*>(desc->ptr) + desc->offset;
                std::memcpy(dst + i, base + off, chunk);
            } else {
                for (size_t k = 0; k < chunk; ++k) {
                    dst[i + k] = read_desc_byte(desc, off + k);
                }
            }
            copied += chunk;
            i += chunk;
            continue;
        }

        size_t sys_off = 0;
        if (sys_ptr && sys_len > 0 && map_bus_addr_to_sysram_offset(ctx, addr, sys_len, sys_off)) {
            dst[i] = sys_ptr[sys_off];
            ++copied;
        } else {
            dst[i] = 0;
        }
        ++i;
    }
    return copied;
}

static size_t write_saturn_bus_bytes(StormSaturnContext* ctx, uint32_t bus_addr, const uint8_t* src, size_t len) {
    if (!ctx || !src || len == 0 || !ctx->game_loaded) return 0;
    size_t written = 0;

    for (size_t i = 0; i < len; ++i) {
        uint32_t addr = bus_addr + static_cast<uint32_t>(i);
        size_t off = 0;
        const auto* desc = find_descriptor_for_bus_addr(ctx, addr, &off);
        if (!desc) {
            desc = find_descriptor_for_bus_addr(ctx, addr ^ 0x20000000u, &off);
        }
        if (desc) {
            write_desc_byte(desc, off, src[i]);
            ++written;
            continue;
        }
        if (ctx->api.retro_get_memory_data && ctx->api.retro_get_memory_size) {
            uint8_t* sys_ptr = static_cast<uint8_t*>(ctx->api.retro_get_memory_data(RETRO_MEMORY_SYSTEM_RAM));
            size_t sys_len = ctx->api.retro_get_memory_size(RETRO_MEMORY_SYSTEM_RAM);
            size_t sys_off = 0;
            if (sys_ptr && sys_len > 0 && map_bus_addr_to_sysram_offset(ctx, addr, sys_len, sys_off)) {
                sys_ptr[sys_off] = src[i];
                ++written;
                continue;
            }
        }
    }
    return written;
}

static bool get_region_snapshot(const StormSaturnContext* ctx, int region, std::vector<uint8_t>& out) {
    out.clear();
    if (!ctx || !ctx->game_loaded) return false;
    if (region == STORM_MEM_WORK_RAM_HIGH) {
        out.resize(1024u * 1024u);
        return read_saturn_bus_bytes(ctx, 0x06000000u, out.data(), out.size()) > 0;
    }
    if (region == STORM_MEM_WORK_RAM_LOW) {
        out.resize(1024u * 1024u);
        return read_saturn_bus_bytes(ctx, 0x00200000u, out.data(), out.size()) > 0;
    }
    if (region == STORM_MEM_ALL_WORK_RAM) {
        out.resize(2u * 1024u * 1024u);
        size_t a = read_saturn_bus_bytes(ctx, 0x00200000u, out.data(), 1024u * 1024u);
        size_t b = read_saturn_bus_bytes(ctx, 0x06000000u, out.data() + 1024u * 1024u, 1024u * 1024u);
        return (a + b) > 0;
    }
    if (region == STORM_MEM_BACKUP_RAM && ctx->api.retro_get_memory_data && ctx->api.retro_get_memory_size) {
        const uint8_t* ptr = static_cast<const uint8_t*>(ctx->api.retro_get_memory_data(RETRO_MEMORY_SAVE_RAM));
        size_t sz = ctx->api.retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
        if (ptr && sz > 0) {
            out.assign(ptr, ptr + sz);
            return true;
        }
    }
    return false;
}

static void unload_game_and_core_locked(StormSaturnContext* ctx) {
    if (!ctx) return;
    TlsCtxGuard guard(ctx);
    ctx->suppress_audio_frame.store(true, std::memory_order_release);

    if (ctx->hw_context_initialized && ctx->hw_cb.context_destroy) {
        hw_gl_make_current(ctx->hw_gl);
        ctx->hw_cb.context_destroy();
    }
    if (ctx->game_loaded && ctx->api.retro_unload_game) {
        if (ctx->hw_gl.active) {
            hw_gl_make_current(ctx->hw_gl);
        }
        ctx->api.retro_unload_game();
    }
    StormSaturnContext* expected = ctx;
    g_active_ctx.compare_exchange_strong(expected, nullptr, std::memory_order_acq_rel);
    ctx->game_loaded = false;
    hw_gl_destroy(ctx->hw_gl);
    hw_gl_clear_current(&ctx->hw_gl);
    ctx->hw_context_initialized = false;
    ctx->hw_render_requested = false;

    if (ctx->api.retro_deinit) {
        ctx->api.retro_deinit();
    }
    free_all_ctx_exec_mem(ctx);
    if (ctx->api.lib_handle) {
        close_dynlib(ctx->api.lib_handle);
    }
    ctx->api = LibretroCoreApi{};
    ctx->mem_descs.clear();
    ctx->advertised_var_keys.clear();
    ctx->advertised_var_values.clear();
    ctx->core_vars.clear();
    ctx->has_disk_cb = false;
    ctx->has_disk_ext_cb = false;
    ctx->loaded_disc_path.clear();
    if (!ctx->temp_generated_cue_path.empty()) {
        std::remove(ctx->temp_generated_cue_path.c_str());
        ctx->temp_generated_cue_path.clear();
    }
    ctx->disc_playlist.clear();
    ctx->disc_index = 0;
    {
        std::lock_guard<std::mutex> alk(ctx->audio_producer_mu);
        ctx->audio_batch_scratch.clear();
        ctx->audio.reset();
    }
    ctx->audio_batch_cb_count.store(0u, std::memory_order_relaxed);
    ctx->suppress_audio_frame.store(false, std::memory_order_release);
    ctx->rewind.reset();
    storm::pp_set_fast_forward(1.0f);
}

static void update_controller_ports_locked(StormSaturnContext* ctx) {
    if (!ctx || !ctx->api.retro_set_controller_port_device) return;
    TlsCtxGuard guard(ctx);
    for (unsigned p = 0; p < 2; ++p) {
        int pad_type = (p == 0) ? ctx->cfg.pad_type_p1 : ctx->cfg.pad_type_p2;
        unsigned dev = RETRO_DEVICE_JOYPAD;
        if (pad_type == STORM_SATURN_PAD_ANALOG_3D) {
            dev = (ctx->cfg.core_id == STORM_SATURN_CORE_BEETLE)
                ? RETRO_DEVICE_SUBCLASS(RETRO_DEVICE_ANALOG, 1)
                : RETRO_DEVICE_ANALOG;
        }
        ctx->api.retro_set_controller_port_device(p, dev);
    }
}

} // namespace

StormRaState* ra_state_from_ctx(const StormSaturnContext* ctx) {
    return ctx ? ctx->ra : nullptr;
}

std::recursive_mutex& core_mutex_from_ctx(const StormSaturnContext* ctx) {
    return const_cast<StormSaturnContext*>(ctx)->core_mu;
}

bool is_hardcore_from_ctx(const StormSaturnContext* ctx) {
    return ctx ? ctx->hardcore_mode : false;
}

uint32_t ra_peek_core_memory(const StormSaturnContext* ctx, uint32_t address, uint8_t* buffer, uint32_t num_bytes) {
    if (!ctx || !buffer || num_bytes == 0 || !ctx->game_loaded) return 0;

    // rcheevos RC_CONSOLE_SATURN linear mapping:
    // 0x000000..0x0FFFFF -> Work RAM Low  (0x00200000..0x002FFFFF)
    // 0x100000..0x1FFFFF -> Work RAM High (0x06000000..0x060FFFFF)
    if (address < 0x100000u) {
        uint32_t max_len = std::min<uint32_t>(num_bytes, 0x100000u - address);
        return static_cast<uint32_t>(read_saturn_bus_bytes(ctx, 0x00200000u + address, buffer, max_len));
    }
    if (address < 0x200000u) {
        uint32_t off = address - 0x100000u;
        uint32_t max_len = std::min<uint32_t>(num_bytes, 0x100000u - off);
        return static_cast<uint32_t>(read_saturn_bus_bytes(ctx, 0x06000000u + off, buffer, max_len));
    }
    return 0;
}

} // namespace storm

extern "C" {

STORM_SATURN_API const char* storm_saturn_version(void) {
    return STORM_SATURN_VERSION_STRING;
}

STORM_SATURN_API StormSaturnContext* storm_saturn_create(void) {
    auto* ctx = new StormSaturnContext();
    storm_saturn_get_default_config(&ctx->cfg);
    storm::sync_audio_atomics(ctx);
    storm::register_fast_input(ctx);
    storm::set_compiler_state(ctx, storm::CompilerConfig{});
    ctx->ra = storm::ra_create();
    ctx->rewind.configure(ctx->cfg.rewind_enabled != 0, ctx->cfg.rewind_buffer_mb, ctx->cfg.rewind_interval);
    return ctx;
}

STORM_SATURN_API void storm_saturn_destroy(StormSaturnContext* ctx) {
    if (!ctx) return;
    {
        std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
        storm::unload_game_and_core_locked(ctx);
        if (ctx->ra) {
            storm::ra_destroy(ctx->ra);
            ctx->ra = nullptr;
        }
    }
    StormSaturnContext* expected = ctx;
    storm::g_active_ctx.compare_exchange_strong(expected, nullptr, std::memory_order_acq_rel);
    storm::unregister_fast_input(ctx);
    storm::erase_compiler_state(ctx);
    storm::perf_shutdown();
    delete ctx;
}

STORM_SATURN_API void storm_saturn_reset(StormSaturnContext* ctx) {
    if (!ctx) return;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (!ctx->game_loaded || !ctx->api.retro_reset) return;
    storm::TlsCtxGuard guard(ctx);
    storm::g_active_ctx.store(ctx, std::memory_order_release);
    ctx->api.retro_reset();
    {
        std::lock_guard<std::mutex> alk(ctx->audio_producer_mu);
        ctx->audio_batch_scratch.clear();
        ctx->audio.reset();
    }
    ctx->rewind.reset();
    storm_saturn_ra_reset(ctx);
}

STORM_SATURN_API void storm_saturn_get_default_config(StormSaturnConfig* out_cfg) {
    if (!out_cfg) return;
    std::memset(out_cfg, 0, sizeof(*out_cfg));
    out_cfg->core_id = STORM_SATURN_CORE_EMIR;
    out_cfg->resolution_scale = 1;
    out_cfg->region = STORM_SATURN_REGION_AUTO;
    out_cfg->cartridge = STORM_SATURN_CART_AUTO;
    out_cfg->pad_type_p1 = STORM_SATURN_PAD_STANDARD_6BTN;
    out_cfg->pad_type_p2 = STORM_SATURN_PAD_STANDARD_6BTN;
    out_cfg->hle_bios_fallback = 1;
    out_cfg->deinterlace = 1;
    out_cfg->transparent_mesh = 1;
    out_cfg->sh2_cache_emulation = 0;
    out_cfg->threaded_vdp = 1;
    out_cfg->overscan_crop = 0;
    out_cfg->first_scanline = 0;
    out_cfg->last_scanline = 239;
    out_cfg->widescreen_16_9 = 0;
    out_cfg->frame_skip = 0;
    out_cfg->video_filter = STORM_VIDEO_FILTER_BILINEAR;
    out_cfg->depth_3d_mode = STORM_3D_MODE_OFF;
    out_cfg->depth_3d_strength = 45;
    out_cfg->master_volume = 1.0f;
    out_cfg->audio_interp_mode = 2; // Hermite
    out_cfg->rewind_enabled = 1;
    out_cfg->rewind_buffer_mb = 64;
    out_cfg->rewind_interval = 30;
}

STORM_SATURN_API int storm_saturn_set_config(StormSaturnContext* ctx, const StormSaturnConfig* cfg) {
    if (!ctx || !cfg) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);

    bool pad_changed = (ctx->cfg.pad_type_p1 != cfg->pad_type_p1) || (ctx->cfg.pad_type_p2 != cfg->pad_type_p2);
    ctx->cfg = *cfg;
    ctx->cfg.resolution_scale = std::clamp(ctx->cfg.resolution_scale, 1, 16);
    ctx->cfg.master_volume = std::clamp(ctx->cfg.master_volume, 0.0f, 2.0f);
    ctx->cfg.depth_3d_mode = std::clamp(ctx->cfg.depth_3d_mode, 0, 7);
    ctx->cfg.depth_3d_strength = std::clamp(ctx->cfg.depth_3d_strength, 0, 100);
    ctx->cfg.rewind_buffer_mb = std::clamp(ctx->cfg.rewind_buffer_mb, 16, 256);
    if (ctx->cfg.rewind_interval <= 0) ctx->cfg.rewind_interval = 30;

    ctx->rewind.configure(ctx->cfg.rewind_enabled != 0 && !ctx->hardcore_mode,
                          ctx->cfg.rewind_buffer_mb,
                          ctx->cfg.rewind_interval);

    auto& pp = storm::post_process_state();
    pp.depth_3d_mode.store(ctx->cfg.depth_3d_mode, std::memory_order_relaxed);
    pp.depth_3d_factor.store(static_cast<float>(ctx->cfg.depth_3d_strength) / 100.0f, std::memory_order_relaxed);
    if (ctx->cfg.video_filter == STORM_VIDEO_FILTER_FSR1) {
        pp.fsr_mode.store(1, std::memory_order_relaxed);
    } else if (ctx->cfg.video_filter == STORM_VIDEO_FILTER_FSR3) {
        pp.fsr_mode.store(2, std::memory_order_relaxed);
    }

    storm::CompilerConfig comp = storm::get_compiler_state(ctx);
    comp.requested_core_id = ctx->cfg.core_id;
    storm::set_compiler_state(ctx, comp);

    storm::apply_config_to_core_vars(ctx);
    storm::sync_audio_atomics(ctx);
    if (ctx->game_loaded && pad_changed) {
        storm::update_controller_ports_locked(ctx);
    }
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_set_compiler_options(StormSaturnContext* ctx,
                                                       int storm_compiler_enabled,
                                                       int perf_mode,
                                                       int sh2_overclock_pct) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);

    const int clamped_oc = std::clamp(sh2_overclock_pct, 50, 200);
    if (ctx->hardcore_mode && clamped_oc != 100) {
        return STORM_ERR_HARDCORE_BLOCKED;
    }

    ctx->storm_compiler_enabled = (storm_compiler_enabled != 0);
    ctx->perf_mode = std::clamp<int>(perf_mode, STORM_PERF_AUTO, STORM_PERF_PERFORMANCE);
    ctx->sh2_overclock_pct = ctx->hardcore_mode ? 100 : clamped_oc;

    storm::CompilerConfig comp = storm::get_compiler_state(ctx);
    comp.storm_compiler_enabled = ctx->storm_compiler_enabled;
    comp.sh2_overclock_pct = ctx->sh2_overclock_pct;
    comp.hardcore_mode = ctx->hardcore_mode;
    if (!ctx->storm_compiler_enabled) {
        comp.compiler_mode = STORM_COMPILER_SAFE_INTERPRETER;
    } else if (ctx->perf_mode == STORM_PERF_PERFORMANCE) {
        comp.compiler_mode = (clamped_oc > 100) ? STORM_COMPILER_EXTREME_OVERCLOCK : STORM_COMPILER_TURBO_COMPILER;
        comp.threaded_vdp = 1;
        comp.threaded_scsp = 1;
        comp.fast_cd = 1;
    } else if (ctx->perf_mode == STORM_PERF_BATTERY) {
        comp.compiler_mode = STORM_COMPILER_BALANCED_JIT;
        comp.threaded_vdp = 0;
        comp.threaded_scsp = 0;
        comp.fast_cd = 0;
    } else {
        comp.compiler_mode = STORM_COMPILER_BALANCED_JIT;
        comp.threaded_vdp = 1;
        comp.threaded_scsp = 1;
    }
    storm::set_compiler_state(ctx, comp);

    auto& pp = storm::post_process_state();
    pp.storm_compiler_enabled.store(ctx->storm_compiler_enabled, std::memory_order_relaxed);

#ifdef ANDROID
    if (ctx->storm_compiler_enabled && ctx->perf_mode == STORM_PERF_PERFORMANCE) {
        setpriority(PRIO_PROCESS, 0, -4);
    } else if (ctx->perf_mode == STORM_PERF_BATTERY) {
        setpriority(PRIO_PROCESS, 0, 2);
    } else {
        setpriority(PRIO_PROCESS, 0, 0);
    }
#endif

    storm::apply_config_to_core_vars(ctx);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_set_console_model(StormSaturnContext* ctx, int32_t console_model) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    storm::CompilerConfig comp = storm::get_compiler_state(ctx);
    comp.console_model = std::clamp<int32_t>(console_model, STORM_SATURN_CONSOLE_SEGA_SATURN, STORM_SATURN_CONSOLE_SEGA_STV);
    storm::set_compiler_state(ctx, comp);
    storm::apply_config_to_core_vars(ctx);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_set_compiler_config(StormSaturnContext* ctx,
                                                       int32_t compiler_mode,
                                                       int32_t cache_mb,
                                                       int32_t sh2_overclock_pct,
                                                       int32_t threaded_vdp,
                                                       int32_t threaded_scsp,
                                                       int32_t rbg_compute,
                                                       int32_t fast_cd,
                                                       int32_t exec_profile) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);

    const int32_t clamped_oc = std::clamp<int32_t>(sh2_overclock_pct, 50, 200);
    if (ctx->hardcore_mode && clamped_oc != 100) {
        return STORM_ERR_HARDCORE_BLOCKED;
    }

    storm::CompilerConfig comp = storm::get_compiler_state(ctx);
    comp.compiler_mode = std::clamp<int32_t>(compiler_mode, STORM_COMPILER_SAFE_INTERPRETER, STORM_COMPILER_EXTREME_OVERCLOCK);
    comp.cache_mb = std::clamp<int32_t>(cache_mb, 16, 512);
    comp.sh2_overclock_pct = ctx->hardcore_mode ? 100 : clamped_oc;
    comp.threaded_vdp = threaded_vdp ? 1 : 0;
    comp.threaded_scsp = threaded_scsp ? 1 : 0;
    comp.rbg_compute = rbg_compute ? 1 : 0;
    comp.fast_cd = fast_cd ? 1 : 0;
    comp.exec_profile = std::clamp<int32_t>(exec_profile, STORM_SATURN_EXEC_AUTO_HYBRID, STORM_SATURN_EXEC_YMIR_THREADED);
    comp.hardcore_mode = ctx->hardcore_mode;
    comp.storm_compiler_enabled = (comp.compiler_mode != STORM_COMPILER_SAFE_INTERPRETER);
    storm::set_compiler_state(ctx, comp);

    storm::storm_jit_set_cache_budget_mb(comp.cache_mb);

    ctx->storm_compiler_enabled = comp.storm_compiler_enabled;
    ctx->sh2_overclock_pct = comp.sh2_overclock_pct;
    ctx->cfg.threaded_vdp = comp.threaded_vdp;
    ctx->perf_mode = (comp.compiler_mode >= STORM_COMPILER_TURBO_COMPILER) ? STORM_PERF_PERFORMANCE
                   : (comp.compiler_mode == STORM_COMPILER_SAFE_INTERPRETER ? STORM_PERF_BATTERY : STORM_PERF_BALANCED);

    auto& pp = storm::post_process_state();
    pp.storm_compiler_enabled.store(ctx->storm_compiler_enabled, std::memory_order_relaxed);

#ifdef ANDROID
    if (comp.compiler_mode >= STORM_COMPILER_TURBO_COMPILER) {
        setpriority(PRIO_PROCESS, 0, -4);
    } else if (comp.compiler_mode == STORM_COMPILER_SAFE_INTERPRETER) {
        setpriority(PRIO_PROCESS, 0, 2);
    } else {
        setpriority(PRIO_PROCESS, 0, 0);
    }
#endif

    storm::apply_config_to_core_vars(ctx);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_get_compiler_telemetry(StormSaturnContext* ctx, char* out_buf, int32_t out_cap) {
    if (!ctx || !out_buf || out_cap <= 0) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    const storm::CompilerConfig comp = storm::get_compiler_state(ctx);
    const bool wx_ok = storm::storm_jit_probe_wx_executable();
    const int32_t active_id = ctx->game_loaded ? ctx->disc_info.active_core_id : ctx->cfg.core_id;
    const std::string tel = storm::format_compiler_telemetry(active_id, comp, wx_ok, ctx->game_loaded);
    std::snprintf(out_buf, static_cast<size_t>(out_cap), "%s", tel.c_str());
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_vk_configure_driver(int32_t mode,
                                                       const char* driver_path,
                                                       const char* hook_dir,
                                                       const char* tmp_dir) {
#ifdef ANDROID
    const std::string dpath = driver_path ? driver_path : "";
    const std::string hdir = hook_dir ? hook_dir : "";
    const std::string tdir = tmp_dir ? tmp_dir : "";
    return storm::vk_configure_driver(mode, dpath, hdir, tdir) ? STORM_OK : STORM_ERR_GENERIC;
#else
    (void)mode;
    (void)driver_path;
    (void)hook_dir;
    (void)tmp_dir;
    return STORM_OK;
#endif
}

STORM_SATURN_API int storm_saturn_is_core_available(const char* cores_dir, int core_id) {
    if (core_id == STORM_SATURN_CORE_UNIFIED) {
        for (int id = STORM_SATURN_CORE_EMIR; id <= STORM_SATURN_CORE_YABAUSE; ++id) {
            if (storm_saturn_is_core_available(cores_dir, id) == 1) return 1;
        }
        return 0;
    }
    const char* fname = storm::core_filename_for_id(core_id);
    if (!fname) return 0;
    std::string full_path = (cores_dir && cores_dir[0])
        ? storm::storm_join_path(cores_dir, fname)
        : std::string(fname);
    return storm::storm_file_exists_utf8(full_path.c_str()) ? 1 : 0;
}

STORM_SATURN_API int storm_saturn_get_core_info(const char* cores_dir, int core_id,
                                                 char* out_name, int name_cap,
                                                 char* out_version, int ver_cap,
                                                 int* out_hw_render) {
    if (core_id == STORM_SATURN_CORE_UNIFIED) {
        if (out_name && name_cap > 0) std::snprintf(out_name, static_cast<size_t>(name_cap), "%s", "Unified STORM");
        if (out_version && ver_cap > 0) std::snprintf(out_version, static_cast<size_t>(ver_cap), "%s", STORM_SATURN_VERSION_STRING);
        if (out_hw_render) *out_hw_render = 0;
        return storm_saturn_is_core_available(cores_dir, STORM_SATURN_CORE_UNIFIED) ? STORM_OK : STORM_ERR_CORE_LOAD;
    }
    const char* fb_name = storm::fallback_core_name(core_id);
    if (out_name && name_cap > 0) std::snprintf(out_name, static_cast<size_t>(name_cap), "%s", fb_name);
    if (out_version && ver_cap > 0) std::snprintf(out_version, static_cast<size_t>(ver_cap), "%s", "");
    if (out_hw_render) *out_hw_render = storm::core_uses_hw_by_default(core_id) ? 1 : 0;

    storm::LibretroCoreApi api{};
    if (!storm::load_core_api(api, cores_dir, core_id)) {
        return STORM_ERR_CORE_LOAD;
    }

    struct retro_system_info sinfo{};
    api.retro_get_system_info(&sinfo);
    if (out_name && name_cap > 0 && sinfo.library_name) {
        std::snprintf(out_name, static_cast<size_t>(name_cap), "%s", sinfo.library_name);
    }
    if (out_version && ver_cap > 0 && sinfo.library_version) {
        const char* v = sinfo.library_version;
        while (*v == 'v' || *v == 'V') ++v;
        std::snprintf(out_version, static_cast<size_t>(ver_cap), "%s", v);
    }
    storm::close_dynlib(api.lib_handle);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_load_game(StormSaturnContext* ctx, const char* disc_path) {
    if (!ctx || !disc_path || !disc_path[0]) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);

    storm::unload_game_and_core_locked(ctx);

    if (ctx->cfg.save_dir[0]) {
        storm::storm_mkdir_utf8(ctx->cfg.save_dir);
        storm::ensure_smpc_nvram_initialized(ctx->cfg.save_dir);
    }

    int bios_sync_rc = STORM_ERR_BIOS_MISSING;
    StormSaturnBiosStatus bios_st{};
    if (ctx->cfg.system_dir[0]) {
        bios_sync_rc = storm_saturn_sync_bios_aliases(ctx->cfg.system_dir);
        storm_saturn_inspect_bios(ctx->cfg.system_dir, &bios_st);
    }

    storm::inspect_saturn_disc(disc_path, &ctx->disc_info, false);
    const std::string ext = storm::storm_ext_lower(disc_path);
    const bool is_chd = (ext == ".chd");
    const bool is_stv = storm::is_stv_disc_or_rom(disc_path, &ctx->disc_info);

    storm::CompilerConfig comp = storm::get_compiler_state(ctx);
    const std::string vsat_path = storm::find_vsaturn_bios_file(ctx->cfg.system_dir);
    if (comp.console_model == STORM_SATURN_CONSOLE_VICTOR_VSATURN && !vsat_path.empty()) {
        comp.active_system_dir = storm::prepare_vsaturn_session_dir(ctx->cfg.system_dir, ctx->cfg.save_dir, vsat_path);
    } else {
        comp.active_system_dir.clear();
    }
    storm::set_compiler_state(ctx, comp);

    const bool has_real_bios = (bios_sync_rc != STORM_ERR_BIOS_MISSING) ||
                               storm::has_real_bios_files(ctx->cfg.system_dir) ||
                               !comp.active_system_dir.empty();

    storm::DiscPlanInput plan_in{};
    plan_in.requested_core_id = (comp.requested_core_id >= 0) ? comp.requested_core_id : ctx->cfg.core_id;
    plan_in.exec_profile = comp.exec_profile;
    plan_in.console_model = comp.console_model;
    plan_in.internal_resolution = ctx->cfg.resolution_scale;
    plan_in.widescreen_16_9 = (ctx->cfg.widescreen_16_9 != 0);
    plan_in.force_hle_bios = (ctx->cfg.hle_bios_fallback != 0) && !has_real_bios;
    plan_in.has_jp_bios = (bios_st.has_jp_bios != 0);
    plan_in.has_us_eu_bios = (bios_st.has_us_eu_bios != 0);
    plan_in.has_generic_bios = (bios_st.has_generic_bios != 0);
    plan_in.has_vsaturn_bios = !vsat_path.empty();
    plan_in.has_stv_bios = (bios_st.has_stv_bios != 0);
    plan_in.is_stv_disc = is_stv;
    plan_in.is_chd = is_chd;
    plan_in.wx_jit_capable = storm::storm_jit_probe_wx_executable();
    plan_in.disc_region = ctx->disc_info.region;
    plan_in.disc_format = ctx->disc_info.format;

    const storm::CoreFallbackPlan plan = storm::plan_core_fallback(plan_in);
    bool any_core_opened = false;
    bool loaded_ok = false;
    int32_t loaded_core_id = ctx->cfg.core_id;

    for (size_t ci = 0; ci < plan.core_chain.size(); ++ci) {
        const int32_t cand_core = plan.core_chain[ci];
        if (!has_real_bios &&
            (cand_core == STORM_SATURN_CORE_EMIR || cand_core == STORM_SATURN_CORE_BEETLE) &&
            (ci + 1 < plan.core_chain.size())) {
            continue;
        }
        if (is_chd && cand_core == STORM_SATURN_CORE_YABAUSE && (ci + 1 < plan.core_chain.size())) {
            continue;
        }
        if (!storm::load_core_api(ctx->api, ctx->cfg.cores_dir, cand_core)) {
            continue;
        }
        any_core_opened = true;
        loaded_core_id = cand_core;
        ctx->cfg.core_id = cand_core;

        storm::TlsCtxGuard guard(ctx);
        ctx->audio_batch_cb_count.store(0u, std::memory_order_relaxed);
        ctx->suppress_audio_frame.store(false, std::memory_order_release);
        storm::g_active_ctx.store(ctx, std::memory_order_release);
        storm::sync_audio_atomics(ctx);

        struct retro_system_info sinfo{};
        ctx->api.retro_get_system_info(&sinfo);
        ctx->core_name = sinfo.library_name ? sinfo.library_name : storm::fallback_core_name(cand_core);
        const char* raw_ver = sinfo.library_version ? sinfo.library_version : "";
        while (*raw_ver == 'v' || *raw_ver == 'V') ++raw_ver;
        ctx->core_version = raw_ver;

        ctx->disc_info.active_core_id = cand_core;
        std::snprintf(ctx->disc_info.active_core_name, sizeof(ctx->disc_info.active_core_name), "%s", ctx->core_name.c_str());
        std::snprintf(ctx->disc_info.active_core_version, sizeof(ctx->disc_info.active_core_version), "%s", ctx->core_version.c_str());

        if (ext == ".m3u") {
            ctx->disc_playlist = storm::parse_m3u_playlist(disc_path);
        } else {
            ctx->disc_playlist.clear();
            ctx->disc_playlist.emplace_back(disc_path);
        }
        ctx->disc_index = 0;
        ctx->loaded_disc_path = disc_path;

        auto bind_callbacks = [&]() {
            ctx->api.retro_set_environment(storm::storm_retro_env);
            ctx->api.retro_set_video_refresh(storm::storm_video_refresh);
            ctx->api.retro_set_audio_sample(storm::storm_audio_sample);
            ctx->api.retro_set_audio_sample_batch(storm::storm_audio_sample_batch);
            ctx->api.retro_set_input_poll(storm::storm_input_poll);
            ctx->api.retro_set_input_state(storm::storm_input_state);
        };

        bind_callbacks();
        storm::apply_config_to_core_vars(ctx);
        ctx->api.retro_init();
        storm::apply_config_to_core_vars(ctx);
        ctx->vars_dirty = true;

        struct retro_game_info ginfo{};
        ginfo.path = disc_path;
        std::vector<uint8_t> rom_buf;
        if (!sinfo.need_fullpath) {
            const uint64_t disc_sz = storm::storm_file_size_utf8(disc_path);
            if (disc_sz > 0 && disc_sz <= 64ULL * 1024ULL * 1024ULL && storm::storm_read_file_bytes(disc_path, rom_buf)) {
                ginfo.data = rom_buf.data();
                ginfo.size = rom_buf.size();
            }
        }

        loaded_ok = ctx->api.retro_load_game(&ginfo);
        if (!loaded_ok && (ext == ".iso" || ext == ".bin" || ext == ".mdf")) {
            std::string orig(disc_path);
            const size_t slash = orig.find_last_of("/\\");
            const std::string dir = (slash == std::string::npos) ? std::string(".") : orig.substr(0, slash);
            const std::string base = (slash == std::string::npos) ? orig : orig.substr(slash + 1);
            std::string generated_cue = storm::storm_join_path(dir, "." + base + ".storm_mount.cue");
            const uint64_t img_sz = storm::storm_file_size_utf8(disc_path);
            const char* mode_str = (img_sz > 0 && (img_sz % 2352 == 0) && (img_sz % 2048 != 0))
                ? "MODE1/2352"
                : "MODE1/2048";
            const std::string cue_body = "FILE \"" + base + "\" BINARY\n"
                                         "  TRACK 01 " + mode_str + "\n"
                                         "    INDEX 01 00:00:00\n";
            bool wrote_cue = storm::storm_write_file_bytes(generated_cue.c_str(), cue_body.data(), cue_body.size());
            if (!wrote_cue) {
                std::string sanitize_base;
                sanitize_base.reserve(base.size());
                for (unsigned char ch : base) {
                    if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z') ||
                        (ch >= '0' && ch <= '9') || ch == '_' || ch == '-' || ch == '.') {
                        sanitize_base.push_back(static_cast<char>(ch));
                    } else {
                        sanitize_base.push_back('_');
                    }
                }
                if (sanitize_base.empty()) sanitize_base = "disc";
                const std::string cue_name = sanitize_base + ".storm_mount.cue";
                const std::string full_cue_body = "FILE \"" + orig + "\" BINARY\n"
                                                  "  TRACK 01 " + mode_str + "\n"
                                                  "    INDEX 01 00:00:00\n";
                const char* fallback_dirs[] = {
                    ctx->cfg.save_dir,
                    comp.active_system_dir.c_str(),
                    ctx->active_system_dir.c_str(),
                    ctx->cfg.system_dir,
                };
                for (const char* fdir : fallback_dirs) {
                    if (!fdir || !fdir[0]) continue;
                    storm::storm_mkdir_utf8(fdir);
                    std::string cand_cue = storm::storm_join_path(fdir, cue_name);
                    if (storm::storm_write_file_bytes(cand_cue.c_str(), full_cue_body.data(), full_cue_body.size())) {
                        generated_cue = std::move(cand_cue);
                        wrote_cue = true;
                        break;
                    }
                }
            }
            if (wrote_cue) {
                if (ctx->api.retro_deinit) {
                    ctx->api.retro_deinit();
                }
                bind_callbacks();
                storm::apply_config_to_core_vars(ctx);
                ctx->api.retro_init();
                storm::apply_config_to_core_vars(ctx);
                ctx->vars_dirty = true;

                struct retro_game_info cue_ginfo{};
                cue_ginfo.path = generated_cue.c_str();
                loaded_ok = ctx->api.retro_load_game(&cue_ginfo);
                if (loaded_ok) {
                    ctx->temp_generated_cue_path = generated_cue;
                } else {
                    std::remove(generated_cue.c_str());
                }
            }
        }

        if (loaded_ok) {
            break;
        }
        storm::unload_game_and_core_locked(ctx);
    }

    if (!any_core_opened) {
        storm::log_host_err("Failed to load core shared library");
        return STORM_ERR_CORE_LOAD;
    }

    if (!loaded_ok) {
        std::string err = std::string("retro_load_game returned false for disc: ") + disc_path;
        storm::log_host_err(err.c_str());
        storm::unload_game_and_core_locked(ctx);
        if (!has_real_bios && !ctx->cfg.hle_bios_fallback) {
            return STORM_ERR_BIOS_MISSING;
        }
        return STORM_ERR_ROM_LOAD;
    }

    ctx->cfg.core_id = loaded_core_id;
    storm::TlsCtxGuard guard(ctx);

    struct retro_system_av_info av{};
    ctx->api.retro_get_system_av_info(&av);
    if (av.geometry.base_width > 0 && av.geometry.base_height > 0) {
        ctx->frame_w = static_cast<int>(av.geometry.base_width);
        ctx->frame_h = static_cast<int>(av.geometry.base_height);
    }
    if (av.geometry.aspect_ratio > 0.1f) ctx->frame_aspect = av.geometry.aspect_ratio;
    if (av.timing.fps > 1.0) ctx->frame_fps = static_cast<float>(av.timing.fps);
    if (av.timing.sample_rate > 1000.0) ctx->source_sample_rate = av.timing.sample_rate;
    storm::sync_audio_atomics(ctx);
    {
        std::lock_guard<std::mutex> flk(ctx->frame_mu);
        ctx->front_w = ctx->frame_w;
        ctx->front_h = ctx->frame_h;
        ctx->front_fps = ctx->frame_fps;
        ctx->front_aspect = ctx->frame_aspect;
    }

    if (ctx->hw_render_requested) {
        int max_w = std::max(ctx->frame_w * std::max(1, ctx->cfg.resolution_scale), static_cast<int>(av.geometry.max_width));
        int max_h = std::max(ctx->frame_h * std::max(1, ctx->cfg.resolution_scale), static_cast<int>(av.geometry.max_height));
        if (!storm::hw_gl_init(ctx->hw_gl, ctx->hw_cb, max_w, max_h)) {
            storm::unload_game_and_core_locked(ctx);
            return STORM_ERR_CORE_LOAD;
        }
        if (ctx->hw_cb.context_reset) {
            storm::hw_gl_make_current(ctx->hw_gl);
            ctx->hw_cb.context_reset();
        }
        storm::hw_gl_clear_current();
        ctx->hw_context_initialized = true;
    }

    storm::update_controller_ports_locked(ctx);
    ctx->game_loaded = true;
    ctx->rewind.reset();
    storm_saturn_ra_reset(ctx);
    return STORM_OK;
}

STORM_SATURN_API void storm_saturn_unload_game(StormSaturnContext* ctx) {
    if (!ctx) return;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    storm::unload_game_and_core_locked(ctx);
}

STORM_SATURN_API int storm_saturn_get_disc_info(const StormSaturnContext* ctx, StormSaturnDiscInfo* out_info) {
    if (!ctx || !out_info) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    *out_info = ctx->disc_info;
    return ctx->game_loaded ? STORM_OK : STORM_ERR_ROM_LOAD;
}

STORM_SATURN_API int storm_saturn_disc_get_count(const StormSaturnContext* ctx) {
    if (!ctx) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    if (ctx->has_disk_ext_cb && ctx->disk_ext_cb.get_num_images) {
        return static_cast<int>(ctx->disk_ext_cb.get_num_images());
    }
    if (ctx->has_disk_cb && ctx->disk_cb.get_num_images) {
        return static_cast<int>(ctx->disk_cb.get_num_images());
    }
    return static_cast<int>(ctx->disc_playlist.size());
}

STORM_SATURN_API int storm_saturn_disc_get_index(const StormSaturnContext* ctx) {
    if (!ctx) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    if (ctx->has_disk_ext_cb && ctx->disk_ext_cb.get_image_index) {
        return static_cast<int>(ctx->disk_ext_cb.get_image_index());
    }
    if (ctx->has_disk_cb && ctx->disk_cb.get_image_index) {
        return static_cast<int>(ctx->disk_cb.get_image_index());
    }
    return ctx->disc_index;
}

STORM_SATURN_API int storm_saturn_disc_swap(StormSaturnContext* ctx, int new_index) {
    if (!ctx || new_index < 0) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (!ctx->game_loaded) return STORM_ERR_ROM_LOAD;
    storm::TlsCtxGuard guard(ctx);

    bool ok = false;
    if (ctx->has_disk_ext_cb && ctx->disk_ext_cb.set_eject_state && ctx->disk_ext_cb.set_image_index) {
        ctx->disk_ext_cb.set_eject_state(true);
        ok = ctx->disk_ext_cb.set_image_index(static_cast<unsigned>(new_index));
        ctx->disk_ext_cb.set_eject_state(false);
    } else if (ctx->has_disk_cb && ctx->disk_cb.set_eject_state && ctx->disk_cb.set_image_index) {
        ctx->disk_cb.set_eject_state(true);
        ok = ctx->disk_cb.set_image_index(static_cast<unsigned>(new_index));
        ctx->disk_cb.set_eject_state(false);
    }

    if (!ok) return STORM_ERR_GENERIC;
    ctx->disc_index = new_index;
    ctx->disc_info.disc_number = new_index + 1;
    return STORM_OK;
}

STORM_SATURN_API void storm_saturn_set_keys(StormSaturnContext* ctx, int port, uint32_t mask) {
    if (!ctx || port < 0 || port > 1) return;
    if (storm::FastInputSlot* slot = storm::find_fast_input(ctx)) {
        slot->keys[port].store(mask, std::memory_order_relaxed);
    } else {
        ctx->pad_mask[port] = mask;
    }
}

STORM_SATURN_API void storm_saturn_set_analog(StormSaturnContext* ctx, int port,
                                              int16_t lx, int16_t ly,
                                              uint16_t l_trig, uint16_t r_trig) {
    if (!ctx || port < 0 || port > 1) return;
    if (storm::FastInputSlot* slot = storm::find_fast_input(ctx)) {
        slot->analog[port].store(storm::pack_analog(lx, ly, l_trig, r_trig), std::memory_order_relaxed);
    } else {
        ctx->analog_lx[port] = lx;
        ctx->analog_ly[port] = ly;
        ctx->analog_ltrig[port] = l_trig;
        ctx->analog_rtrig[port] = r_trig;
    }
}

STORM_SATURN_API int storm_saturn_run_frames(StormSaturnContext* ctx, int count, int skip_intermediate_video) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (!ctx->game_loaded || !ctx->api.retro_run) return STORM_ERR_ROM_LOAD;

    const int clamped_count = std::clamp(count, 1, 16);
    storm::TlsCtxGuard guard(ctx);
    const bool pin_big = (ctx->perf_mode != STORM_PERF_BATTERY);
    const int64_t target_frame_ns = (ctx->front_fps > 45.0f && ctx->front_fps < 70.0f)
        ? static_cast<int64_t>(1000000000.0 / static_cast<double>(ctx->front_fps))
        : 16666667LL;
    storm::perf_begin_frame(pin_big, target_frame_ns);
    const auto frame_t0 = std::chrono::steady_clock::now();
    if (ctx->hw_gl.active) {
        storm::hw_gl_make_current(ctx->hw_gl);
    }

    struct SuppressGuard {
        StormSaturnContext* c;
        ~SuppressGuard() {
            c->suppress_video_frame = false;
            c->suppress_audio_frame.store(false, std::memory_order_release);
        }
    } suppress_guard{ctx};

    storm::g_active_ctx.store(ctx, std::memory_order_release);
    for (int i = 0; i < clamped_count; ++i) {
        const bool is_last = (i + 1 == clamped_count);
        const bool suppress_step = (skip_intermediate_video != 0) && !is_last;
        ctx->suppress_video_frame = suppress_step;
        ctx->suppress_audio_frame.store((ctx->fast_forward_mult > 2.0f), std::memory_order_release);

        {
            std::lock_guard<std::mutex> alk(ctx->audio_producer_mu);
            ctx->audio_batch_scratch.clear();
        }
        ctx->api.retro_run();
        {
            std::lock_guard<std::mutex> alk(ctx->audio_producer_mu);
            if (!ctx->suppress_audio_frame.load(std::memory_order_acquire)) {
                storm::flush_audio_batch_scratch_locked(ctx);
            } else {
                ctx->audio_batch_scratch.clear();
            }
        }

        // RetroAchievements per-frame evaluation (skip intermediate suppressed steps, run on final step)
        if (ctx->ra && !suppress_step) {
            storm::ra_do_frame(ctx->ra, ctx);
        }

        // Rewind capture (blocked in Hardcore mode and skipped during Fast-Forward)
        if (ctx->fast_forward_mult <= 1.05f &&
            !ctx->hardcore_mode &&
            ctx->rewind.should_capture_frame() &&
            ctx->api.retro_serialize_size && ctx->api.retro_serialize) {
            size_t sz = ctx->api.retro_serialize_size();
            if (sz > 0 && sz <= 32u * 1024u * 1024u) {
                ctx->rewind_scratch.resize(sz);
                if (ctx->api.retro_serialize(ctx->rewind_scratch.data(), sz)) {
                    ctx->rewind.push_state(ctx->rewind_scratch);
                }
            }
        }
    }

    const auto frame_t1 = std::chrono::steady_clock::now();
    const int64_t elapsed_ns = std::chrono::duration_cast<std::chrono::nanoseconds>(frame_t1 - frame_t0).count();
    if (clamped_count == 1) {
        storm::perf_end_frame(elapsed_ns);
    }
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_run_frame(StormSaturnContext* ctx) {
    return storm_saturn_run_frames(ctx, 1, 0);
}

STORM_SATURN_API void storm_saturn_set_fast_forward(StormSaturnContext* ctx, float mult) {
    if (!ctx) return;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode && mult < 1.0f) {
        mult = 1.0f; // Block slowdown in Hardcore mode
    }
    ctx->fast_forward_mult = std::clamp(mult, 0.25f, 16.0f);
    storm::sync_audio_atomics(ctx);
    storm::pp_set_fast_forward(ctx->fast_forward_mult);
    if (ctx->fast_forward_mult > 2.0f) {
        ctx->audio.flush_ring();
    }
}

STORM_SATURN_API int storm_saturn_get_video_info(const StormSaturnContext* ctx, int* out_w, int* out_h, float* out_fps, float* out_aspect) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::mutex> lock(const_cast<StormSaturnContext*>(ctx)->frame_mu);
    if (out_w) *out_w = ctx->front_w;
    if (out_h) *out_h = ctx->front_h;
    if (out_fps) *out_fps = ctx->front_fps;
    if (out_aspect) *out_aspect = ctx->front_aspect;
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_copy_frame(StormSaturnContext* ctx, uint32_t* dst, int dst_stride_px, int pixel_format) {
    if (!ctx || !dst) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::mutex> lock(ctx->frame_mu);
    if (ctx->frame_front_rgba.empty() || ctx->front_w <= 0 || ctx->front_h <= 0) return STORM_ERR_GENERIC;

    const int w = ctx->front_w;
    const int h = ctx->front_h;
    const int stride = (dst_stride_px > 0) ? dst_stride_px : w;
    if (stride < w) return STORM_ERR_INVALID_ARG;
    if (ctx->frame_front_rgba.size() < static_cast<size_t>(w) * static_cast<size_t>(h)) return STORM_ERR_GENERIC;

    auto copy_rgba_to_bgra = [](const uint32_t* src_row, uint32_t* dst_row, int count) {
#if defined(_M_X64) || defined(__x86_64__)
        storm::convert_xrgb8888_row_x64(src_row, dst_row, count, false);
#elif defined(__aarch64__)
        const uint8_t* src_b = reinterpret_cast<const uint8_t*>(src_row);
        uint8_t* dst_b = reinterpret_cast<uint8_t*>(dst_row);
        int x = 0;
        for (; x + 16 <= count; x += 16) {
            uint8x16x4_t px = vld4q_u8(src_b + x * 4);
            uint8x16x4_t out_px;
            out_px.val[0] = px.val[2];
            out_px.val[1] = px.val[1];
            out_px.val[2] = px.val[0];
            out_px.val[3] = px.val[3];
            vst4q_u8(dst_b + x * 4, out_px);
        }
        for (; x < count; ++x) {
            uint32_t px = src_row[x];
            dst_row[x] = ((px & 0xFFu) << 16) | (px & 0xFF00FF00u) | ((px >> 16) & 0xFFu);
        }
#else
        for (int x = 0; x < count; ++x) {
            uint32_t px = src_row[x];
            dst_row[x] = ((px & 0xFFu) << 16) | (px & 0xFF00FF00u) | ((px >> 16) & 0xFFu);
        }
#endif
    };

    if (stride == w) {
        if (pixel_format == STORM_PIXEL_FORMAT_BGRA8888) {
            copy_rgba_to_bgra(ctx->frame_front_rgba.data(), dst, w * h);
        } else {
            std::memcpy(dst, ctx->frame_front_rgba.data(), static_cast<size_t>(w) * static_cast<size_t>(h) * 4u);
        }
        return STORM_OK;
    }

    for (int y = 0; y < h; ++y) {
        const uint32_t* src_row = ctx->frame_front_rgba.data() + static_cast<size_t>(y) * w;
        uint32_t* dst_row = dst + static_cast<size_t>(y) * stride;
        if (pixel_format == STORM_PIXEL_FORMAT_BGRA8888) {
            copy_rgba_to_bgra(src_row, dst_row, w);
        } else {
            std::memcpy(dst_row, src_row, static_cast<size_t>(w) * 4u);
        }
    }
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_get_raw_frame_rgba(const StormSaturnContext* ctx, const uint32_t** out_ptr, int* out_w, int* out_h) {
    if (!ctx || !out_ptr || !out_w || !out_h) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    if (ctx->frame_rgba.empty()) {
        *out_ptr = nullptr;
        *out_w = 0;
        *out_h = 0;
        return STORM_ERR_GENERIC;
    }
    *out_ptr = ctx->frame_rgba.data();
    *out_w = ctx->frame_w;
    *out_h = ctx->frame_h;
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_acquire_front_frame(StormSaturnContext* ctx,
                                                      const uint32_t** out_rgba,
                                                      int* out_w,
                                                      int* out_h,
                                                      float* out_fps,
                                                      float* out_aspect) {
    if (!ctx || !out_rgba) return STORM_ERR_INVALID_ARG;
    *out_rgba = nullptr;
    if (out_w) *out_w = 0;
    if (out_h) *out_h = 0;
    if (out_fps) *out_fps = 59.826f;
    if (out_aspect) *out_aspect = 4.0f / 3.0f;

    std::unique_lock<std::mutex> lock(ctx->frame_mu);
    if (ctx->frame_front_rgba.empty() || ctx->front_w <= 0 || ctx->front_h <= 0 ||
        ctx->frame_front_rgba.size() < static_cast<size_t>(ctx->front_w) * static_cast<size_t>(ctx->front_h)) {
        return STORM_ERR_GENERIC;
    }
    *out_rgba = ctx->frame_front_rgba.data();
    if (out_w) *out_w = ctx->front_w;
    if (out_h) *out_h = ctx->front_h;
    if (out_fps) *out_fps = ctx->front_fps;
    if (out_aspect) *out_aspect = ctx->front_aspect;
    lock.release();
    return STORM_OK;
}

STORM_SATURN_API void storm_saturn_release_front_frame(StormSaturnContext* ctx) {
    if (!ctx) return;
    ctx->frame_mu.unlock();
}

STORM_SATURN_API int storm_saturn_read_audio(StormSaturnContext* ctx, int16_t* dst_interleaved, int max_frames) {
    if (!ctx || !dst_interleaved || max_frames <= 0) return 0;
    return ctx->audio.read_frames(dst_interleaved, max_frames);
}

STORM_SATURN_API int storm_saturn_get_audio_sample_rate(const StormSaturnContext* ctx) {
    if (!ctx) return 48000;
    const int sr = ctx->audio.output_sample_rate.load(std::memory_order_relaxed);
    return (sr > 8000 && sr < 192000) ? sr : 48000;
}

STORM_SATURN_API int storm_saturn_save_state_file(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0]) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (!ctx->game_loaded || !ctx->api.retro_serialize_size || !ctx->api.retro_serialize) return STORM_ERR_ROM_LOAD;

    storm::TlsCtxGuard guard(ctx);
    size_t sz = ctx->api.retro_serialize_size();
    if (sz == 0) return STORM_ERR_GENERIC;
    std::vector<uint8_t> buf(sz);
    if (!ctx->api.retro_serialize(buf.data(), sz)) return STORM_ERR_GENERIC;
    return storm::storm_write_file_bytes(path, buf.data(), buf.size()) ? STORM_OK : STORM_ERR_GENERIC;
}

STORM_SATURN_API int storm_saturn_load_state_file(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0]) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode) return STORM_ERR_HARDCORE_BLOCKED;
    if (!ctx->game_loaded || !ctx->api.retro_unserialize) return STORM_ERR_ROM_LOAD;

    std::vector<uint8_t> buf;
    if (!storm::storm_read_file_bytes(path, buf)) return STORM_ERR_GENERIC;
    storm::TlsCtxGuard guard(ctx);
    return ctx->api.retro_unserialize(buf.data(), buf.size()) ? STORM_OK : STORM_ERR_GENERIC;
}

static bool is_saturn_bup_packed_32k(const std::vector<uint8_t>& buf) {
    static constexpr char kHeader[] = "BackUpRam Format";
    return buf.size() == 32768u && std::memcmp(buf.data(), kHeader, 16) == 0;
}

static bool is_saturn_bup_interleaved_prefix(const std::vector<uint8_t>& buf) {
    static constexpr char kHeader[] = "BackUpRam Format";
    if (buf.size() < 65536u) return false;
    for (size_t i = 0; i < 16u; ++i) {
        if (buf[i * 2u + 1u] != static_cast<uint8_t>(kHeader[i])) return false;
    }
    return true;
}

static bool is_saturn_bup_interleaved_64k(const std::vector<uint8_t>& buf) {
    return buf.size() == 65536u && is_saturn_bup_interleaved_prefix(buf);
}

static std::string yabasanshiro_backup_ram_path(const StormSaturnContext* ctx) {
    if (!ctx) return "";
    const char* base = ctx->cfg.save_dir[0]
        ? ctx->cfg.save_dir
        : (ctx->cfg.system_dir[0] ? ctx->cfg.system_dir : ".");
    return storm::storm_join_path(storm::storm_join_path(base, "yabasanshiro"), "backup.bin");
}

STORM_SATURN_API int storm_saturn_save_backup_ram(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0]) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (!ctx->game_loaded) return STORM_ERR_ROM_LOAD;

    const void* ptr = ctx->api.retro_get_memory_data ? ctx->api.retro_get_memory_data(RETRO_MEMORY_SAVE_RAM) : nullptr;
    size_t sz = ctx->api.retro_get_memory_size ? ctx->api.retro_get_memory_size(RETRO_MEMORY_SAVE_RAM) : 0;
    if (ptr && sz > 0) {
        return storm::storm_write_file_bytes(path, ptr, sz) ? STORM_OK : STORM_ERR_GENERIC;
    }

    if (ctx->disc_info.active_core_id == STORM_SATURN_CORE_YABASANSHIRO) {
        const std::string yab_bup = yabasanshiro_backup_ram_path(ctx);
        FILE* f = storm::storm_fopen_utf8(yab_bup.c_str(), "rb");
        if (!f) return STORM_ERR_GENERIC;
        std::vector<uint8_t> raw64k(65536u, 0);
        const size_t nread = std::fread(raw64k.data(), 1u, raw64k.size(), f);
        std::fclose(f);
        if (nread < 65536u || !is_saturn_bup_interleaved_prefix(raw64k)) {
            return STORM_ERR_GENERIC;
        }
        std::vector<uint8_t> packed32k(32768u);
        for (size_t i = 0; i < 32768u; ++i) {
            packed32k[i] = raw64k[i * 2u + 1u];
        }
        return storm::storm_write_file_bytes(path, packed32k.data(), packed32k.size()) ? STORM_OK : STORM_ERR_GENERIC;
    }

    return STORM_ERR_GENERIC;
}

STORM_SATURN_API int storm_saturn_load_backup_ram(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0]) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (!ctx->game_loaded) return STORM_ERR_ROM_LOAD;

    std::vector<uint8_t> buf;
    if (!storm::storm_read_file_bytes(path, buf) || buf.empty()) return STORM_ERR_GENERIC;

    void* ptr = ctx->api.retro_get_memory_data ? ctx->api.retro_get_memory_data(RETRO_MEMORY_SAVE_RAM) : nullptr;
    size_t sz = ctx->api.retro_get_memory_size ? ctx->api.retro_get_memory_size(RETRO_MEMORY_SAVE_RAM) : 0;
    if (ptr && sz > 0) {
        auto* dst = static_cast<uint8_t*>(ptr);
        if (sz == 32768u) {
            if (buf.size() == 524288u || buf.size() == 4194304u) {
                return STORM_ERR_INVALID_ARG;
            }
            if (is_saturn_bup_interleaved_prefix(buf)) {
                for (size_t i = 0; i < 32768u; ++i) {
                    dst[i] = buf[i * 2u + 1u];
                }
                return STORM_OK;
            }
        } else if (sz == 65536u && is_saturn_bup_packed_32k(buf)) {
            for (size_t i = 0; i < 32768u; ++i) {
                dst[i * 2u] = 0xFFu;
                dst[i * 2u + 1u] = buf[i];
            }
            return STORM_OK;
        }
        std::memcpy(dst, buf.data(), std::min(sz, buf.size()));
        return STORM_OK;
    }

    if (ctx->disc_info.active_core_id == STORM_SATURN_CORE_YABASANSHIRO) {
        if (buf.size() == 524288u || buf.size() == 4194304u) {
            return STORM_ERR_INVALID_ARG;
        }
        std::vector<uint8_t> interleaved64k(65536u);
        if (is_saturn_bup_packed_32k(buf)) {
            for (size_t i = 0; i < 32768u; ++i) {
                interleaved64k[i * 2u] = 0xFFu;
                interleaved64k[i * 2u + 1u] = buf[i];
            }
        } else if (is_saturn_bup_interleaved_prefix(buf)) {
            std::memcpy(interleaved64k.data(), buf.data(), 65536u);
        } else {
            return STORM_ERR_INVALID_ARG;
        }

        const std::string yab_bup = yabasanshiro_backup_ram_path(ctx);
        const size_t slash = yab_bup.find_last_of("/\\");
        if (slash != std::string::npos) {
            storm::storm_mkdir_utf8(yab_bup.substr(0, slash).c_str());
        }
        // Prefer in-place update so YabaSanshiro's MAP_SHARED mmap sees new data without unlinking.
        FILE* f = storm::storm_fopen_utf8(yab_bup.c_str(), "r+b");
        if (f) {
            std::fseek(f, 0, SEEK_END);
            const long cur_sz = std::ftell(f);
            std::fseek(f, 0, SEEK_SET);
            const size_t wrote = std::fwrite(interleaved64k.data(), 1u, interleaved64k.size(), f);
            bool pad_ok = true;
            if (cur_sz > 65536L) {
                std::vector<uint8_t> pad(4096u);
                for (size_t j = 0; j < pad.size(); j += 2u) {
                    pad[j] = 0xFFu;
                    pad[j + 1u] = 0x00u;
                }
                long rem = cur_sz - 65536L;
                while (rem > 0) {
                    const size_t chunk = static_cast<size_t>(std::min<long>(rem, static_cast<long>(pad.size())));
                    if (std::fwrite(pad.data(), 1u, chunk, f) != chunk) {
                        pad_ok = false;
                        break;
                    }
                    rem -= static_cast<long>(chunk);
                }
            }
            std::fflush(f);
            std::fclose(f);
            return (wrote == interleaved64k.size() && pad_ok) ? STORM_OK : STORM_ERR_GENERIC;
        }
        return storm::storm_write_file_bytes(yab_bup.c_str(), interleaved64k.data(), interleaved64k.size())
            ? STORM_OK
            : STORM_ERR_GENERIC;
    }

    return STORM_ERR_GENERIC;
}

STORM_SATURN_API int storm_saturn_rewind_step(StormSaturnContext* ctx) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode) return STORM_ERR_HARDCORE_BLOCKED;
    if (!ctx->game_loaded || !ctx->api.retro_unserialize) return STORM_ERR_ROM_LOAD;

    std::vector<uint8_t> state;
    if (!ctx->rewind.pop_state(state)) return STORM_ERR_GENERIC;
    storm::TlsCtxGuard guard(ctx);
    return ctx->api.retro_unserialize(state.data(), state.size()) ? STORM_OK : STORM_ERR_GENERIC;
}

STORM_SATURN_API int storm_saturn_rewind_available_frames(const StormSaturnContext* ctx) {
    if (!ctx) return 0;
    return ctx->rewind.enabled() ? ctx->rewind.available_frames() : 0;
}

STORM_SATURN_API void storm_saturn_cheats_clear(StormSaturnContext* ctx) {
    if (!ctx) return;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    ctx->cheats.clear();
    if (ctx->game_loaded && ctx->api.retro_cheat_reset) {
        storm::TlsCtxGuard guard(ctx);
        ctx->api.retro_cheat_reset();
    }
}

STORM_SATURN_API int storm_saturn_cheat_add(StormSaturnContext* ctx, const char* name, const char* code, int enabled) {
    if (!ctx || !code) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode) return STORM_ERR_HARDCORE_BLOCKED;

    storm::CheatEntry entry;
    entry.name = name ? name : "";
    entry.raw_code = code;
    entry.enabled = (enabled != 0);
    entry.lines = storm::parse_and_normalize_cheat_lines(code);

    unsigned idx = static_cast<unsigned>(ctx->cheats.size());
    if (ctx->game_loaded && ctx->api.retro_cheat_set) {
        storm::TlsCtxGuard guard(ctx);
        for (const auto& ln : entry.lines) {
            ctx->api.retro_cheat_set(idx++, entry.enabled, ln.code.c_str());
        }
    }
    ctx->cheats.push_back(std::move(entry));
    return STORM_OK;
}

STORM_SATURN_API size_t storm_saturn_read_memory(const StormSaturnContext* ctx, int region, uint32_t addr, uint8_t* dst, size_t len) {
    if (!ctx || !dst || len == 0) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    if (!ctx->game_loaded) return 0;

    if (region == STORM_MEM_WORK_RAM_HIGH) {
        if (addr >= 0x100000u) return 0;
        size_t max_len = std::min<size_t>(len, 0x100000u - addr);
        return storm::read_saturn_bus_bytes(ctx, 0x06000000u + addr, dst, max_len);
    }
    if (region == STORM_MEM_WORK_RAM_LOW) {
        if (addr >= 0x100000u) return 0;
        size_t max_len = std::min<size_t>(len, 0x100000u - addr);
        return storm::read_saturn_bus_bytes(ctx, 0x00200000u + addr, dst, max_len);
    }
    if (region == STORM_MEM_ALL_WORK_RAM) {
        size_t copied = 0;
        if (addr < 0x100000u) {
            size_t part1 = std::min<size_t>(len, 0x100000u - addr);
            copied += storm::read_saturn_bus_bytes(ctx, 0x00200000u + addr, dst, part1);
            if (copied < len) {
                size_t part2 = std::min<size_t>(len - copied, 0x100000u);
                copied += storm::read_saturn_bus_bytes(ctx, 0x06000000u, dst + copied, part2);
            }
            return copied;
        } else if (addr < 0x200000u) {
            uint32_t off = addr - 0x100000u;
            size_t part = std::min<size_t>(len, 0x100000u - off);
            return storm::read_saturn_bus_bytes(ctx, 0x06000000u + off, dst, part);
        }
        return 0;
    }
    if (region == STORM_MEM_BACKUP_RAM && ctx->api.retro_get_memory_data && ctx->api.retro_get_memory_size) {
        const uint8_t* ptr = static_cast<const uint8_t*>(ctx->api.retro_get_memory_data(RETRO_MEMORY_SAVE_RAM));
        size_t sz = ctx->api.retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
        if (!ptr || addr >= sz) return 0;
        size_t n = std::min<size_t>(len, sz - addr);
        std::memcpy(dst, ptr + addr, n);
        return n;
    }
    return 0;
}

STORM_SATURN_API int storm_saturn_write_memory(StormSaturnContext* ctx, int region, uint32_t addr, const uint8_t* src, size_t len) {
    if (!ctx || !src || len == 0) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode) return STORM_ERR_HARDCORE_BLOCKED;
    if (!ctx->game_loaded) return STORM_ERR_ROM_LOAD;

    if (region == STORM_MEM_WORK_RAM_HIGH) {
        if (addr >= 0x100000u) return STORM_ERR_INVALID_ARG;
        size_t max_len = std::min<size_t>(len, 0x100000u - addr);
        return storm::write_saturn_bus_bytes(ctx, 0x06000000u + addr, src, max_len) > 0 ? STORM_OK : STORM_ERR_GENERIC;
    }
    if (region == STORM_MEM_WORK_RAM_LOW) {
        if (addr >= 0x100000u) return STORM_ERR_INVALID_ARG;
        size_t max_len = std::min<size_t>(len, 0x100000u - addr);
        return storm::write_saturn_bus_bytes(ctx, 0x00200000u + addr, src, max_len) > 0 ? STORM_OK : STORM_ERR_GENERIC;
    }
    if (region == STORM_MEM_ALL_WORK_RAM) {
        size_t written = 0;
        if (addr < 0x100000u) {
            size_t part1 = std::min<size_t>(len, 0x100000u - addr);
            written += storm::write_saturn_bus_bytes(ctx, 0x00200000u + addr, src, part1);
            if (part1 < len) {
                size_t part2 = std::min<size_t>(len - part1, 0x100000u);
                written += storm::write_saturn_bus_bytes(ctx, 0x06000000u, src + part1, part2);
            }
            return written > 0 ? STORM_OK : STORM_ERR_GENERIC;
        } else if (addr < 0x200000u) {
            uint32_t off = addr - 0x100000u;
            size_t part = std::min<size_t>(len, 0x100000u - off);
            return storm::write_saturn_bus_bytes(ctx, 0x06000000u + off, src, part) > 0 ? STORM_OK : STORM_ERR_GENERIC;
        }
        return STORM_ERR_INVALID_ARG;
    }
    if (region == STORM_MEM_BACKUP_RAM && ctx->api.retro_get_memory_data && ctx->api.retro_get_memory_size) {
        uint8_t* ptr = static_cast<uint8_t*>(ctx->api.retro_get_memory_data(RETRO_MEMORY_SAVE_RAM));
        size_t sz = ctx->api.retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
        if (!ptr || addr >= sz) return STORM_ERR_INVALID_ARG;
        size_t n = std::min<size_t>(len, sz - addr);
        std::memcpy(ptr + addr, src, n);
        return STORM_OK;
    }
    return STORM_ERR_INVALID_ARG;
}

STORM_SATURN_API int storm_saturn_mem_search_reset(StormSaturnContext* ctx, int region, int value_size_bytes) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    std::vector<uint8_t> snap;
    if (!storm::get_region_snapshot(ctx, region, snap)) return STORM_ERR_ROM_LOAD;
    ctx->mem_search.reset(region, value_size_bytes, snap.data(), snap.size());
    return ctx->mem_search.count();
}

STORM_SATURN_API int storm_saturn_mem_search_filter(StormSaturnContext* ctx, int cmp_op, uint32_t target_value) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    std::vector<uint8_t> snap;
    if (!storm::get_region_snapshot(ctx, ctx->mem_search.region(), snap)) return 0;
    return ctx->mem_search.filter(cmp_op, target_value, snap.data(), snap.size());
}

STORM_SATURN_API int storm_saturn_mem_search_get_results(const StormSaturnContext* ctx, uint32_t* out_addrs, uint32_t* out_vals, int max_count) {
    if (!ctx || !out_addrs || !out_vals || max_count <= 0) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    std::vector<uint8_t> snap;
    storm::get_region_snapshot(ctx, ctx->mem_search.region(), snap);
    return ctx->mem_search.get_results(out_addrs, out_vals, max_count, snap.data(), snap.size());
}

STORM_SATURN_API int storm_saturn_get_loaded_ra_hash(const StormSaturnContext* ctx, char* out_hash_33) {
    if (!ctx || !out_hash_33) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    std::snprintf(out_hash_33, 33, "%s", ctx->disc_info.ra_hash);
    return ctx->disc_info.ra_hash[0] ? STORM_OK : STORM_ERR_ROM_LOAD;
}

STORM_SATURN_API int storm_saturn_set_hardcore_mode(StormSaturnContext* ctx, int enabled) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    bool want = (enabled != 0);
    if (want && !ctx->hardcore_mode) {
        ctx->hardcore_mode = true;
        ctx->sh2_overclock_pct = 100;
        ctx->fast_forward_mult = std::max(1.0f, ctx->fast_forward_mult);
        storm::sync_audio_atomics(ctx);
        storm::pp_set_fast_forward(ctx->fast_forward_mult);
        storm::CompilerConfig comp = storm::get_compiler_state(ctx);
        comp.hardcore_mode = true;
        comp.sh2_overclock_pct = 100;
        storm::set_compiler_state(ctx, comp);
        storm::apply_config_to_core_vars(ctx);
        ctx->cheats.clear();
        if (ctx->game_loaded && ctx->api.retro_cheat_reset) {
            storm::TlsCtxGuard guard(ctx);
            ctx->api.retro_cheat_reset();
        }
        ctx->rewind.configure(false, ctx->cfg.rewind_buffer_mb, ctx->cfg.rewind_interval);
        if (ctx->game_loaded && ctx->api.retro_reset) {
            storm::TlsCtxGuard guard(ctx);
            storm::g_active_ctx.store(ctx, std::memory_order_release);
            ctx->api.retro_reset();
            {
                std::lock_guard<std::mutex> alk(ctx->audio_producer_mu);
                ctx->audio_batch_scratch.clear();
                ctx->audio.reset();
            }
        }
        storm_saturn_ra_reset(ctx);
    } else if (!want) {
        ctx->hardcore_mode = false;
        storm::CompilerConfig comp = storm::get_compiler_state(ctx);
        comp.hardcore_mode = false;
        storm::set_compiler_state(ctx, comp);
        ctx->rewind.configure(ctx->cfg.rewind_enabled != 0, ctx->cfg.rewind_buffer_mb, ctx->cfg.rewind_interval);
    }
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_get_hardcore_mode(const StormSaturnContext* ctx) {
    if (!ctx) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    return ctx->hardcore_mode ? 1 : 0;
}

} // extern "C"
