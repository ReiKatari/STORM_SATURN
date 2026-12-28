#ifdef ANDROID

#include <jni.h>
#include <android/native_window_jni.h>
#include "storm_saturn_core.h"
#include "storm_internal.hpp"
#include "storm_postprocess.hpp"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

namespace storm {
bool android_audio_start(StormSaturnContext* ctx);
bool android_audio_start_with_latency(StormSaturnContext* ctx, int latency_mode);
void android_audio_stop();
void android_audio_pause(bool paused);
void android_audio_check_health();

bool gles_init();
void gles_set_program_cache_dir(const std::string& dir);
void gles_resize(int w, int h);
void gles_render(const uint32_t* rgba, int w, int h, int vp_x, int vp_y, int vp_w, int vp_h, int filter_mode);
void gles_destroy();

bool librashader_is_available();
void librashader_set_preset(const std::string& path);
void librashader_set_param(const std::string& name, float value);
void librashader_clear_params();

bool vk_configure_driver(int mode, const std::string& driver_path,
                         const std::string& hook_dir, const std::string& tmp_dir);
void vk_set_pipeline_cache_file(const std::string& path);
bool vk_probe_full_info(uint32_t& out_vendor_id,
                        std::string& out_device_name,
                        std::string& out_device_api_ver,
                        std::string& out_instance_api_ver,
                        std::string& out_driver_info);
bool vk_probe_info(std::string& out_device_name, std::string& out_device_api_ver, std::string& out_instance_api_ver);
bool vk_probe_support(std::string& device_name);
bool vk_supports_custom_driver();
void vk_set_adreno_turbo(bool enabled);
bool vk_init(ANativeWindow* window, const std::string& custom_driver_path,
             const std::string& native_lib_dir, const std::string& tmp_dir);
void vk_resize(int w, int h);
bool vk_render(const uint32_t* rgba, int w, int h, int vp_x, int vp_y, int vp_w, int vp_h, bool linear_filter);
void vk_destroy();
bool vk_get_extent(int& out_w, int& out_h);
} // namespace storm

namespace {

static std::mutex g_vk_surf_mu;
static int g_vk_surface_w = 0;
static int g_vk_surface_h = 0;

static std::mutex g_gl_surf_mu;
static int g_gl_surface_w = 0;
static int g_gl_surface_h = 0;

static std::mutex g_vk_frame_mu;
static std::vector<uint32_t> g_vk_frame_staging;
static const StormSaturnContext* g_vk_last_ctx = nullptr;
static uint64_t g_vk_last_seq = 0;
static int g_vk_last_fw = 0;
static int g_vk_last_fh = 0;
static float g_vk_last_aspect = 4.0f / 3.0f;

static std::mutex g_gl_frame_mu;
static std::vector<uint32_t> g_gl_frame_staging;
static const StormSaturnContext* g_gl_last_ctx = nullptr;
static uint64_t g_gl_last_seq = 0;
static int g_gl_last_fw = 0;
static int g_gl_last_fh = 0;
static float g_gl_last_aspect = 4.0f / 3.0f;
static int g_gl_last_sw = 0;
static int g_gl_last_sh = 0;

static std::mutex g_custom_vp_mu;
static int g_custom_vp_x = 0;
static int g_custom_vp_y = 0;
static int g_custom_vp_w = 0;
static int g_custom_vp_h = 0;
static int g_custom_vp_root_w = 0;
static int g_custom_vp_root_h = 0;

static bool snapshot_frame_rgba(StormSaturnContext* ctx,
                                std::vector<uint32_t>& staging,
                                int& out_w, int& out_h,
                                float& out_fps, float& out_aspect) {
    if (!ctx) return false;
    int fw = 0, fh = 0;
    float fps = 59.826f, aspect = 4.0f / 3.0f;
    if (storm_saturn_get_video_info(ctx, &fw, &fh, &fps, &aspect) != STORM_OK || fw <= 0 || fh <= 0) {
        return false;
    }
    staging.resize(static_cast<size_t>(fw) * static_cast<size_t>(fh));
    if (storm_saturn_copy_frame(ctx, staging.data(), fw, STORM_PIXEL_FORMAT_RGBA8888) != STORM_OK) {
        return false;
    }
    out_w = fw;
    out_h = fh;
    out_fps = fps;
    out_aspect = aspect;
    return true;
}

static jstring safe_new_string_utf(JNIEnv* env, const char* src) {
    if (!src) return env->NewStringUTF("");
    std::string clean;
    const unsigned char* s = reinterpret_cast<const unsigned char*>(src);
    clean.reserve(std::strlen(src));
    while (*s) {
        unsigned char c = *s;
        if (c < 0x80u) {
            clean.push_back(static_cast<char>(c));
            ++s;
        } else if ((c & 0xE0u) == 0xC0u) {
            if (c >= 0xC2u && c <= 0xDFu && (s[1] & 0xC0u) == 0x80u) {
                clean.push_back(static_cast<char>(s[0]));
                clean.push_back(static_cast<char>(s[1]));
                s += 2;
            } else {
                clean.push_back('?');
                ++s;
            }
        } else if ((c & 0xF0u) == 0xE0u) {
            bool ok = (s[1] & 0xC0u) == 0x80u && (s[2] & 0xC0u) == 0x80u;
            if (ok && c == 0xE0u && s[1] < 0xA0u) ok = false;
            if (ok && c == 0xEDu && s[1] > 0x9Fu) ok = false;
            if (ok) {
                clean.push_back(static_cast<char>(s[0]));
                clean.push_back(static_cast<char>(s[1]));
                clean.push_back(static_cast<char>(s[2]));
                s += 3;
            } else {
                clean.push_back('?');
                ++s;
            }
        } else if ((c & 0xF8u) == 0xF0u) {
            bool ok = (c <= 0xF4u) &&
                      (s[1] & 0xC0u) == 0x80u &&
                      (s[2] & 0xC0u) == 0x80u &&
                      (s[3] & 0xC0u) == 0x80u;
            if (ok && c == 0xF0u && s[1] < 0x90u) ok = false;
            if (ok && c == 0xF4u && s[1] > 0x8Fu) ok = false;
            if (ok) {
                clean.push_back(static_cast<char>(s[0]));
                clean.push_back(static_cast<char>(s[1]));
                clean.push_back(static_cast<char>(s[2]));
                clean.push_back(static_cast<char>(s[3]));
                s += 4;
            } else {
                clean.push_back('?');
                ++s;
            }
        } else {
            clean.push_back('?');
            ++s;
        }
    }
    return env->NewStringUTF(clean.c_str());
}

static std::string jstr_to_std(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    if (!c) return {};
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

static jobjectArray make_string_array(JNIEnv* env, const std::vector<std::string>& items) {
    jclass cls = env->FindClass("java/lang/String");
    if (!cls) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(items.size()), cls, nullptr);
    if (!arr) return nullptr;
    for (size_t i = 0; i < items.size(); ++i) {
        jstring js = safe_new_string_utf(env, items[i].c_str());
        env->SetObjectArrayElement(arr, static_cast<jsize>(i), js);
        if (js) env->DeleteLocalRef(js);
    }
    return arr;
}

static void compute_viewport(int surf_w, int surf_h, int frame_w, int frame_h, float frame_aspect, int aspect_mode,
                             int& out_x, int& out_y, int& out_w, int& out_h) {
    if (surf_w <= 0 || surf_h <= 0) {
        out_x = out_y = 0;
        out_w = out_h = 1;
        return;
    }

    {
        std::lock_guard<std::mutex> vp_lock(g_custom_vp_mu);
        if (g_custom_vp_w > 0 && g_custom_vp_h > 0) {
            int scaled_x = g_custom_vp_x;
            int scaled_y = g_custom_vp_y;
            int scaled_w = g_custom_vp_w;
            int scaled_h = g_custom_vp_h;
            if (g_custom_vp_root_w > 0 && g_custom_vp_root_h > 0 &&
                ((g_custom_vp_root_w > g_custom_vp_root_h) != (surf_w > surf_h))) {
                scaled_w = 0;
            } else if (g_custom_vp_root_w > 0 && g_custom_vp_root_h > 0 &&
                (g_custom_vp_root_w != surf_w || g_custom_vp_root_h != surf_h)) {
                const double sx = static_cast<double>(surf_w) / static_cast<double>(g_custom_vp_root_w);
                const double sy = static_cast<double>(surf_h) / static_cast<double>(g_custom_vp_root_h);
                scaled_x = static_cast<int>(std::lround(static_cast<double>(g_custom_vp_x) * sx));
                scaled_y = static_cast<int>(std::lround(static_cast<double>(g_custom_vp_y) * sy));
                scaled_w = static_cast<int>(std::lround(static_cast<double>(g_custom_vp_w) * sx));
                scaled_h = static_cast<int>(std::lround(static_cast<double>(g_custom_vp_h) * sy));
            }
            if (scaled_w > 0) {
                out_x = std::clamp(scaled_x, 0, surf_w - 1);
                out_y = std::clamp(scaled_y, 0, surf_h - 1);
                out_w = std::clamp(scaled_w, 1, surf_w - out_x);
                out_h = std::clamp(scaled_h, 1, surf_h - out_y);
                return;
            }
        }
    }

    // Matches Kotlin SaturnAspectRatio ordinals:
    // 0 = RATIO_4_3, 1 = RATIO_16_9, 2 = RATIO_16_10, 3 = INTEGER, 4 = STRETCH, 5 = CUSTOM
    if (aspect_mode == 4) { // STRETCH full surface
        out_x = 0; out_y = 0; out_w = surf_w; out_h = surf_h;
        return;
    }

    const float base_aspect = (frame_aspect > 0.1f)
        ? frame_aspect
        : (static_cast<float>(std::max(1, frame_w)) / static_cast<float>(std::max(1, frame_h)));
    float target_aspect = base_aspect;
    if (aspect_mode == 1) {
        target_aspect = 16.0f / 9.0f;
    } else if (aspect_mode == 2) {
        target_aspect = 16.0f / 10.0f;
    }

    if (aspect_mode == 3 && frame_w > 0 && frame_h > 0 && surf_w >= frame_w && surf_h >= frame_h) {
        int ideal_w = std::max(frame_w, static_cast<int>(static_cast<float>(frame_h) * target_aspect + 0.5f));
        int scale = std::min(surf_w / std::max(1, ideal_w), surf_h / std::max(1, frame_h));
        if (scale >= 1) {
            out_w = std::min(surf_w, ideal_w * scale);
            out_h = std::min(surf_h, frame_h * scale);
            out_x = (surf_w - out_w) / 2;
            out_y = (surf_h - out_h) / 2;
            return;
        }
    }

    float surf_aspect = static_cast<float>(surf_w) / static_cast<float>(surf_h);
    if (surf_aspect > target_aspect) {
        out_h = surf_h;
        out_w = std::max(1, static_cast<int>(static_cast<float>(surf_h) * target_aspect + 0.5f));
        out_x = (surf_w - out_w) / 2;
        out_y = 0;
    } else {
        out_w = surf_w;
        out_h = std::max(1, static_cast<int>(static_cast<float>(surf_w) / target_aspect + 0.5f));
        out_x = 0;
        out_y = (surf_h - out_h) / 2;
    }
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVersion(JNIEnv* env, jobject) {
    return safe_new_string_utf(env, storm_saturn_version());
}

JNIEXPORT jlong JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeCreate(JNIEnv*, jobject) {
    return reinterpret_cast<jlong>(storm_saturn_create());
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    storm::android_audio_stop();
    storm_saturn_destroy(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeReset(JNIEnv*, jobject, jlong handle) {
    storm_saturn_reset(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeConfigure(
    JNIEnv* env, jobject, jlong handle,
    jint coreId, jint resolutionScale, jint region, jint cartridge, jint padTypeP1,
    jboolean hleBiosFallback, jboolean deinterlace, jboolean transparentMesh, jboolean sh2Cache, jboolean threadedVdp,
    jint overscanCrop, jint firstScanline, jint lastScanline, jboolean widescreen169,
    jint frameSkip, jint videoFilter, jint depth3dMode, jint depth3dStrength,
    jfloat masterVolume, jint audioInterpMode, jboolean rewindEnabled, jint rewindBufferMb,
    jstring coresDir, jstring systemDir, jstring saveDir
) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return STORM_ERR_INVALID_ARG;

    StormSaturnConfig cfg{};
    storm_saturn_get_default_config(&cfg);
    cfg.core_id = coreId;
    cfg.resolution_scale = resolutionScale;
    cfg.region = region;
    cfg.cartridge = cartridge;
    cfg.pad_type_p1 = padTypeP1 & 0xFF;
    cfg.pad_type_p2 = (padTypeP1 >> 8) & 0xFF;
    cfg.hle_bios_fallback = hleBiosFallback ? 1 : 0;
    cfg.deinterlace = deinterlace ? 1 : 0;
    cfg.transparent_mesh = transparentMesh ? 1 : 0;
    cfg.sh2_cache_emulation = sh2Cache ? 1 : 0;
    cfg.threaded_vdp = threadedVdp ? 1 : 0;
    cfg.overscan_crop = overscanCrop;
    cfg.first_scanline = firstScanline;
    cfg.last_scanline = lastScanline;
    cfg.widescreen_16_9 = widescreen169 ? 1 : 0;
    cfg.frame_skip = frameSkip;
    cfg.video_filter = videoFilter;
    cfg.depth_3d_mode = depth3dMode;
    cfg.depth_3d_strength = depth3dStrength;
    cfg.master_volume = masterVolume;
    cfg.audio_interp_mode = audioInterpMode;
    cfg.rewind_enabled = rewindEnabled ? 1 : 0;
    cfg.rewind_buffer_mb = rewindBufferMb;

    std::string cdir = jstr_to_std(env, coresDir);
    std::string sdir = jstr_to_std(env, systemDir);
    std::string svdir = jstr_to_std(env, saveDir);
    std::snprintf(cfg.cores_dir, sizeof(cfg.cores_dir), "%s", cdir.c_str());
    std::snprintf(cfg.system_dir, sizeof(cfg.system_dir), "%s", sdir.c_str());
    std::snprintf(cfg.save_dir, sizeof(cfg.save_dir), "%s", svdir.c_str());

    return storm_saturn_set_config(ctx, &cfg);
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeIsCoreAvailable(JNIEnv* env, jobject, jstring coresDir, jint coreId) {
    std::string cdir = jstr_to_std(env, coresDir);
    return storm_saturn_is_core_available(cdir.c_str(), coreId) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetCoreInfo(JNIEnv* env, jobject, jstring coresDir, jint coreId) {
    std::string cdir = jstr_to_std(env, coresDir);
    char name[128]{};
    char ver[64]{};
    int hw = 0;
    storm_saturn_get_core_info(cdir.c_str(), coreId, name, sizeof(name), ver, sizeof(ver), &hw);
    return make_string_array(env, { name, ver, hw ? "1" : "0" });
}

JNIEXPORT jintArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeInspectBios(JNIEnv* env, jobject, jstring systemDir) {
    std::string sdir = jstr_to_std(env, systemDir);
    StormSaturnBiosStatus st{};
    storm_saturn_inspect_bios(sdir.c_str(), &st);
    jint vals[8] = {
        st.has_jp_bios, st.jp_md5_valid, st.has_us_eu_bios, st.us_eu_md5_valid,
        st.has_generic_bios, st.has_kof95_rom, st.has_ultraman_rom, st.has_stv_bios
    };
    jintArray arr = env->NewIntArray(8);
    if (arr) env->SetIntArrayRegion(arr, 0, 8, vals);
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSyncBiosAliases(JNIEnv* env, jobject, jstring systemDir) {
    std::string sdir = jstr_to_std(env, systemDir);
    return storm_saturn_sync_bios_aliases(sdir.c_str());
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeLoadGame(JNIEnv* env, jobject, jlong handle, jstring discPath) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx || !discPath) return STORM_ERR_INVALID_ARG;
    std::string p = jstr_to_std(env, discPath);
    return storm_saturn_load_game(ctx, p.c_str());
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeUnloadGame(JNIEnv*, jobject, jlong handle) {
    storm::android_audio_stop();
    storm_saturn_unload_game(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeInspectDisc(JNIEnv* env, jobject, jstring discPath) {
    std::string p = jstr_to_std(env, discPath);
    StormSaturnDiscInfo info{};
    storm_saturn_inspect_disc(p.c_str(), &info);
    return make_string_array(env, {
        info.title,
        info.product_id,
        info.version,
        info.release_date,
        info.region,
        info.maker,
        info.format,
        std::to_string(info.disc_number),
        std::to_string(info.disc_total),
        info.ra_hash,
        std::to_string(info.recommended_cart),
        std::to_string(info.supports_3d_pad)
    });
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeDiscGetCount(JNIEnv*, jobject, jlong handle) {
    return storm_saturn_disc_get_count(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeDiscGetIndex(JNIEnv*, jobject, jlong handle) {
    return storm_saturn_disc_get_index(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeDiscSwap(JNIEnv*, jobject, jlong handle, jint newIndex) {
    return storm_saturn_disc_swap(reinterpret_cast<StormSaturnContext*>(handle), newIndex);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetKeys(JNIEnv*, jobject, jlong handle, jint port, jint mask) {
    storm_saturn_set_keys(reinterpret_cast<StormSaturnContext*>(handle), port, static_cast<uint32_t>(mask));
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetAnalog(JNIEnv*, jobject, jlong handle, jint port, jint lx, jint ly, jint lTrig, jint rTrig) {
    storm_saturn_set_analog(reinterpret_cast<StormSaturnContext*>(handle), port,
                            static_cast<int16_t>(lx), static_cast<int16_t>(ly),
                            static_cast<uint16_t>(lTrig), static_cast<uint16_t>(rTrig));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRunFrame(JNIEnv*, jobject, jlong handle) {
    return storm_saturn_run_frame(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRunFrames(JNIEnv*, jobject, jlong handle, jint count, jint skipIntermediateVideo) {
    return storm_saturn_run_frames(reinterpret_cast<StormSaturnContext*>(handle), count, skipIntermediateVideo);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetFastForward(JNIEnv*, jobject, jlong handle, jfloat mult) {
    storm::pp_set_fast_forward(mult);
    storm_saturn_set_fast_forward(reinterpret_cast<StormSaturnContext*>(handle), mult);
}

JNIEXPORT jfloatArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetVideoInfo(JNIEnv* env, jobject, jlong handle) {
    int w = 0, h = 0;
    float fps = 59.826f, aspect = 4.0f / 3.0f;
    storm_saturn_get_video_info(reinterpret_cast<StormSaturnContext*>(handle), &w, &h, &fps, &aspect);
    jfloat vals[4] = { static_cast<float>(w), static_cast<float>(h), fps, aspect };
    jfloatArray arr = env->NewFloatArray(4);
    if (arr) env->SetFloatArrayRegion(arr, 0, 4, vals);
    return arr;
}

JNIEXPORT jfloat JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetVideoFps(JNIEnv*, jobject, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return 59.826f;
    float fps = 59.826f;
    storm_saturn_get_video_info(ctx, nullptr, nullptr, &fps, nullptr);
    return fps;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetVideoWidth(JNIEnv*, jobject, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return 0;
    int w = 0;
    storm_saturn_get_video_info(ctx, &w, nullptr, nullptr, nullptr);
    return w;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetVideoHeight(JNIEnv*, jobject, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return 0;
    int h = 0;
    storm_saturn_get_video_info(ctx, nullptr, &h, nullptr, nullptr);
    return h;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeCopyFrameRgba(JNIEnv* env, jobject, jlong handle, jintArray dstPixels, jint dstStride) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx || !dstPixels) return STORM_ERR_INVALID_ARG;
    jsize len = env->GetArrayLength(dstPixels);
    int w = 0, h = 0;
    storm_saturn_get_video_info(ctx, &w, &h, nullptr, nullptr);
    int stride = (dstStride > 0) ? dstStride : w;
    if (w <= 0 || h <= 0 || stride < w || static_cast<int64_t>(stride) * h > len) {
        return STORM_ERR_INVALID_ARG;
    }
    jint* ptr = env->GetIntArrayElements(dstPixels, nullptr);
    if (!ptr) return STORM_ERR_GENERIC;
    int rc = storm_saturn_copy_frame(ctx, reinterpret_cast<uint32_t*>(ptr), stride, STORM_PIXEL_FORMAT_RGBA8888);
    env->ReleaseIntArrayElements(dstPixels, ptr, 0);
    return rc;
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeAudioStart(JNIEnv*, jobject, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return JNI_FALSE;
    return storm::android_audio_start(ctx) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeAudioStartWithLatency(JNIEnv*, jobject, jlong handle, jint latencyMode) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return JNI_FALSE;
    return storm::android_audio_start_with_latency(ctx, static_cast<int>(latencyMode)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeAudioStop(JNIEnv*, jobject) {
    storm::android_audio_stop();
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeAudioPause(JNIEnv*, jobject, jboolean paused) {
    storm::android_audio_pause(paused == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeAudioCheckHealth(JNIEnv*, jobject) {
    storm::android_audio_check_health();
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetAudioStereoPanorama(JNIEnv*, jobject, jlong handle, jint level) {
    storm_saturn_set_audio_stereo_panorama(reinterpret_cast<StormSaturnContext*>(handle), static_cast<int>(level));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSaveStateFile(JNIEnv* env, jobject, jlong handle, jstring path) {
    std::string p = jstr_to_std(env, path);
    return storm_saturn_save_state_file(reinterpret_cast<StormSaturnContext*>(handle), p.c_str());
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeLoadStateFile(JNIEnv* env, jobject, jlong handle, jstring path) {
    std::string p = jstr_to_std(env, path);
    return storm_saturn_load_state_file(reinterpret_cast<StormSaturnContext*>(handle), p.c_str());
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSaveBackupRam(JNIEnv* env, jobject, jlong handle, jstring path) {
    std::string p = jstr_to_std(env, path);
    return storm_saturn_save_backup_ram(reinterpret_cast<StormSaturnContext*>(handle), p.c_str());
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeLoadBackupRam(JNIEnv* env, jobject, jlong handle, jstring path) {
    std::string p = jstr_to_std(env, path);
    return storm_saturn_load_backup_ram(reinterpret_cast<StormSaturnContext*>(handle), p.c_str());
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRewindStep(JNIEnv*, jobject, jlong handle) {
    return storm_saturn_rewind_step(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRewindAvailableFrames(JNIEnv*, jobject, jlong handle) {
    return storm_saturn_rewind_available_frames(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetRewindActive(JNIEnv*, jobject, jlong handle, jboolean active) {
    storm_saturn_set_rewind_active(reinterpret_cast<StormSaturnContext*>(handle), active == JNI_TRUE ? 1 : 0);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeCheatsClear(JNIEnv*, jobject, jlong handle) {
    storm_saturn_cheats_clear(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeCheatAdd(JNIEnv* env, jobject, jlong handle, jstring name, jstring code, jboolean enabled) {
    std::string nm = jstr_to_std(env, name);
    std::string cd = jstr_to_std(env, code);
    return storm_saturn_cheat_add(reinterpret_cast<StormSaturnContext*>(handle), nm.c_str(), cd.c_str(), enabled ? 1 : 0);
}

JNIEXPORT jbyteArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeReadMemory(JNIEnv* env, jobject, jlong handle, jint region, jint addr, jint len) {
    if (len <= 0 || len > 2 * 1024 * 1024) return nullptr;
    std::vector<uint8_t> buf(static_cast<size_t>(len));
    size_t got = storm_saturn_read_memory(reinterpret_cast<StormSaturnContext*>(handle), region,
                                          static_cast<uint32_t>(addr), buf.data(), buf.size());
    if (got == 0) return nullptr;
    jbyteArray out = env->NewByteArray(static_cast<jsize>(got));
    if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(got), reinterpret_cast<const jbyte*>(buf.data()));
    return out;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeWriteMemory(JNIEnv* env, jobject, jlong handle, jint region, jint addr, jbyteArray data) {
    if (!data) return STORM_ERR_INVALID_ARG;
    jsize len = env->GetArrayLength(data);
    if (len <= 0) return STORM_ERR_INVALID_ARG;
    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return STORM_ERR_GENERIC;
    int rc = storm_saturn_write_memory(reinterpret_cast<StormSaturnContext*>(handle), region,
                                       static_cast<uint32_t>(addr), reinterpret_cast<const uint8_t*>(bytes),
                                       static_cast<size_t>(len));
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    return rc;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeMemSearchReset(JNIEnv*, jobject, jlong handle, jint region, jint valueSizeBytes) {
    return storm_saturn_mem_search_reset(reinterpret_cast<StormSaturnContext*>(handle), region, valueSizeBytes);
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeMemSearchFilter(JNIEnv*, jobject, jlong handle, jint cmpOp, jint targetValue) {
    return storm_saturn_mem_search_filter(reinterpret_cast<StormSaturnContext*>(handle), cmpOp, static_cast<uint32_t>(targetValue));
}

JNIEXPORT jintArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeMemSearchGetResults(JNIEnv* env, jobject, jlong handle, jint maxCount) {
    if (maxCount <= 0) return env->NewIntArray(0);
    int cap = std::min<int>(maxCount, 4096);
    std::vector<uint32_t> addrs(cap);
    std::vector<uint32_t> vals(cap);
    int n = storm_saturn_mem_search_get_results(reinterpret_cast<StormSaturnContext*>(handle), addrs.data(), vals.data(), cap);
    std::vector<jint> interleaved(static_cast<size_t>(n) * 2u);
    for (int i = 0; i < n; ++i) {
        interleaved[static_cast<size_t>(i) * 2u + 0] = static_cast<jint>(addrs[i]);
        interleaved[static_cast<size_t>(i) * 2u + 1] = static_cast<jint>(vals[i]);
    }
    jintArray out = env->NewIntArray(n * 2);
    if (out && n > 0) env->SetIntArrayRegion(out, 0, n * 2, interleaved.data());
    return out;
}

JNIEXPORT jstring JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeComputeRaHash(JNIEnv* env, jobject, jstring discPath) {
    std::string p = jstr_to_std(env, discPath);
    char hash[33]{};
    storm_saturn_compute_ra_hash(p.c_str(), hash);
    return safe_new_string_utf(env, hash);
}

JNIEXPORT jstring JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetLoadedRaHash(JNIEnv* env, jobject, jlong handle) {
    char hash[33]{};
    storm_saturn_get_loaded_ra_hash(reinterpret_cast<StormSaturnContext*>(handle), hash);
    return safe_new_string_utf(env, hash);
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetHardcoreMode(JNIEnv*, jobject, jlong handle, jboolean enabled) {
    return storm_saturn_set_hardcore_mode(reinterpret_cast<StormSaturnContext*>(handle), enabled ? 1 : 0);
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetHardcoreMode(JNIEnv*, jobject, jlong handle) {
    return storm_saturn_get_hardcore_mode(reinterpret_cast<StormSaturnContext*>(handle)) != 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaReset(JNIEnv*, jobject, jlong handle) {
    storm_saturn_ra_reset(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaClearAll(JNIEnv*, jobject, jlong handle) {
    storm_saturn_ra_clear_all(reinterpret_cast<StormSaturnContext*>(handle));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaActivateAchievement(JNIEnv* env, jobject, jlong handle, jint id, jstring memaddr) {
    std::string m = jstr_to_std(env, memaddr);
    return storm_saturn_ra_activate_achievement(reinterpret_cast<StormSaturnContext*>(handle), static_cast<uint32_t>(id), m.c_str());
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaDeactivateAchievement(JNIEnv*, jobject, jlong handle, jint id) {
    storm_saturn_ra_deactivate_achievement(reinterpret_cast<StormSaturnContext*>(handle), static_cast<uint32_t>(id));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaActivateLeaderboard(JNIEnv* env, jobject, jlong handle, jint id, jstring memaddr, jstring format) {
    std::string m = jstr_to_std(env, memaddr);
    std::string f = jstr_to_std(env, format);
    return storm_saturn_ra_activate_leaderboard(reinterpret_cast<StormSaturnContext*>(handle), static_cast<uint32_t>(id), m.c_str(), f.c_str());
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaDeactivateLeaderboard(JNIEnv*, jobject, jlong handle, jint id) {
    storm_saturn_ra_deactivate_leaderboard(reinterpret_cast<StormSaturnContext*>(handle), static_cast<uint32_t>(id));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaActivateRichPresence(JNIEnv* env, jobject, jlong handle, jstring script) {
    std::string s = jstr_to_std(env, script);
    return storm_saturn_ra_activate_rich_presence(reinterpret_cast<StormSaturnContext*>(handle), s.c_str());
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaPollEvent(JNIEnv* env, jobject, jlong handle) {
    StormSaturnRaEvent ev{};
    if (!storm_saturn_ra_poll_event(reinterpret_cast<StormSaturnContext*>(handle), &ev)) {
        return nullptr;
    }
    const char* type_str = "none";
    switch (ev.type) {
        case STORM_RA_EVENT_ACH_TRIGGERED:    type_str = "achievement_triggered"; break;
        case STORM_RA_EVENT_ACH_PRIMED:       type_str = "achievement_primed"; break;
        case STORM_RA_EVENT_ACH_UNPRIMED:     type_str = "achievement_unprimed"; break;
        case STORM_RA_EVENT_ACH_MEASURED:     type_str = "achievement_measured"; break;
        case STORM_RA_EVENT_LBOARD_STARTED:   type_str = "leaderboard_started"; break;
        case STORM_RA_EVENT_LBOARD_UPDATED:   type_str = "leaderboard_updated"; break;
        case STORM_RA_EVENT_LBOARD_CANCELED:  type_str = "leaderboard_canceled"; break;
        case STORM_RA_EVENT_LBOARD_TRIGGERED: type_str = "leaderboard_submitted"; break;
        case STORM_RA_EVENT_ACH_RESET:        type_str = "achievement_reset"; break;
        default: break;
    }
    return make_string_array(env, {
        type_str,
        std::to_string(ev.id),
        std::to_string(ev.value),
        std::to_string(ev.target),
        ev.formatted
    });
}

JNIEXPORT jstring JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaGetRichPresence(JNIEnv* env, jobject, jlong handle) {
    char buf[512]{};
    storm_saturn_ra_get_rich_presence(reinterpret_cast<StormSaturnContext*>(handle), buf, sizeof(buf));
    return safe_new_string_utf(env, buf);
}

JNIEXPORT jintArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaGetAchievementMeasured(JNIEnv* env, jobject, jlong handle, jint id) {
    uint32_t val = 0, target = 0;
    storm_saturn_ra_get_achievement_measured(reinterpret_cast<StormSaturnContext*>(handle), static_cast<uint32_t>(id), &val, &target);
    jint arr_vals[2] = { static_cast<jint>(val), static_cast<jint>(target) };
    jintArray out = env->NewIntArray(2);
    if (out) env->SetIntArrayRegion(out, 0, 2, arr_vals);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaGetAchievementState(JNIEnv*, jobject, jlong handle, jint id) {
    return storm_saturn_ra_get_achievement_state(reinterpret_cast<StormSaturnContext*>(handle), static_cast<uint32_t>(id));
}

JNIEXPORT jbyteArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaSerializeProgress(JNIEnv* env, jobject, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    int needed = storm_saturn_ra_serialize_progress(ctx, nullptr, 0);
    if (needed <= 0) return nullptr;
    std::vector<uint8_t> buf(static_cast<size_t>(needed));
    int wrote = storm_saturn_ra_serialize_progress(ctx, buf.data(), needed);
    if (wrote <= 0) return nullptr;
    jbyteArray out = env->NewByteArray(wrote);
    if (out) env->SetByteArrayRegion(out, 0, wrote, reinterpret_cast<const jbyte*>(buf.data()));
    return out;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaDeserializeProgress(JNIEnv* env, jobject, jlong handle, jbyteArray data) {
    if (!data) return STORM_ERR_INVALID_ARG;
    jsize len = env->GetArrayLength(data);
    if (len <= 0) return STORM_ERR_INVALID_ARG;
    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return STORM_ERR_GENERIC;
    int rc = storm_saturn_ra_deserialize_progress(reinterpret_cast<StormSaturnContext*>(handle),
                                                  reinterpret_cast<const uint8_t*>(bytes), len);
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    return rc;
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaBuildLoginRequest(JNIEnv* env, jobject, jstring username, jstring password, jstring apiToken) {
    std::string u = jstr_to_std(env, username);
    std::string p = jstr_to_std(env, password);
    std::string t = jstr_to_std(env, apiToken);
    char url[512]{}, post[1024]{};
    int rc = storm_saturn_ra_build_login_request(u.c_str(), p.c_str(), t.c_str(), url, sizeof(url), post, sizeof(post));
    return make_string_array(env, { std::to_string(rc), url, post });
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaBuildStartSessionRequest(JNIEnv* env, jobject, jstring username, jstring apiToken, jint gameId, jstring gameHash, jboolean hardcore) {
    std::string u = jstr_to_std(env, username);
    std::string t = jstr_to_std(env, apiToken);
    std::string h = jstr_to_std(env, gameHash);
    char url[512]{}, post[1024]{};
    int rc = storm_saturn_ra_build_start_session_request(u.c_str(), t.c_str(), static_cast<uint32_t>(gameId), h.c_str(), hardcore ? 1 : 0, url, sizeof(url), post, sizeof(post));
    return make_string_array(env, { std::to_string(rc), url, post });
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaBuildAwardRequest(JNIEnv* env, jobject, jstring username, jstring apiToken, jint achievementId, jboolean hardcore, jstring gameHash) {
    std::string u = jstr_to_std(env, username);
    std::string t = jstr_to_std(env, apiToken);
    std::string h = jstr_to_std(env, gameHash);
    char url[512]{}, post[1024]{};
    int rc = storm_saturn_ra_build_award_request(u.c_str(), t.c_str(), static_cast<uint32_t>(achievementId), hardcore ? 1 : 0, h.c_str(), url, sizeof(url), post, sizeof(post));
    return make_string_array(env, { std::to_string(rc), url, post });
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaBuildLboardRequest(JNIEnv* env, jobject, jstring username, jstring apiToken, jint lboardId, jint score, jstring gameHash) {
    std::string u = jstr_to_std(env, username);
    std::string t = jstr_to_std(env, apiToken);
    std::string h = jstr_to_std(env, gameHash);
    char url[512]{}, post[1024]{};
    int rc = storm_saturn_ra_build_lboard_request(u.c_str(), t.c_str(), static_cast<uint32_t>(lboardId), score, h.c_str(), url, sizeof(url), post, sizeof(post));
    return make_string_array(env, { std::to_string(rc), url, post });
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeRaBuildPingRequest(JNIEnv* env, jobject, jstring username, jstring apiToken, jint gameId, jstring richPresence, jstring gameHash, jboolean hardcore) {
    std::string u = jstr_to_std(env, username);
    std::string t = jstr_to_std(env, apiToken);
    std::string rp = jstr_to_std(env, richPresence);
    std::string h = jstr_to_std(env, gameHash);
    char url[512]{}, post[1024]{};
    int rc = storm_saturn_ra_build_ping_request(u.c_str(), t.c_str(), static_cast<uint32_t>(gameId), rp.c_str(), h.c_str(), hardcore ? 1 : 0, url, sizeof(url), post, sizeof(post));
    return make_string_array(env, { std::to_string(rc), url, post });
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetPostProcess(
    JNIEnv*, jobject, jint fsrMode, jfloat rcasSharpness, jint fsrQuality,
    jboolean frameGenEnabled, jfloat frameGenAlpha, jint depth3dMode, jfloat depth3dFactor
) {
    auto& pp = storm::post_process_state();
    pp.fsr_mode.store(std::clamp<int>(fsrMode, 0, 2), std::memory_order_relaxed);
    pp.rcas_sharpness.store(std::clamp<float>(rcasSharpness, 0.0f, 1.0f), std::memory_order_relaxed);
    pp.fsr_quality.store(std::clamp<int>(fsrQuality, 0, 5), std::memory_order_relaxed);
    pp.frame_gen_enabled.store(frameGenEnabled == JNI_TRUE, std::memory_order_relaxed);
    pp.frame_gen_alpha.store(std::clamp<float>(frameGenAlpha, 0.0f, 1.0f), std::memory_order_relaxed);
    pp.depth_3d_mode.store(std::clamp<int>(depth3dMode, 0, 7), std::memory_order_relaxed);
    pp.depth_3d_factor.store(std::clamp<float>(depth3dFactor, 0.0f, 1.0f), std::memory_order_relaxed);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetDepth3dAdvanced(
    JNIEnv*, jobject, jfloat convergence, jfloat gyroSensitivity
) {
    auto& pp = storm::post_process_state();
    pp.depth_3d_convergence.store(std::clamp<float>(convergence, -0.5f, 0.5f), std::memory_order_relaxed);
    pp.gyro_3d_sensitivity.store(std::clamp<float>(gyroSensitivity, 0.25f, 3.0f), std::memory_order_relaxed);
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetCompilerOptions(
    JNIEnv*, jobject, jlong handle, jboolean enabled, jint perfMode, jint sh2OverclockPct
) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    return storm_saturn_set_compiler_options(ctx, enabled == JNI_TRUE ? 1 : 0, perfMode, sh2OverclockPct);
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetConsoleModel(
    JNIEnv*, jobject, jlong handle, jint consoleModel
) {
    return storm_saturn_set_console_model(reinterpret_cast<StormSaturnContext*>(handle), consoleModel);
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetCompilerConfig(
    JNIEnv*, jobject, jlong handle,
    jint compilerMode, jint cacheMb, jint sh2OverclockPct,
    jboolean threadedVdp, jboolean threadedScsp, jboolean rbgCompute, jboolean fastCd,
    jint execProfile
) {
    return storm_saturn_set_compiler_config(
        reinterpret_cast<StormSaturnContext*>(handle),
        compilerMode, cacheMb, sh2OverclockPct,
        threadedVdp == JNI_TRUE ? 1 : 0,
        threadedScsp == JNI_TRUE ? 1 : 0,
        rbgCompute == JNI_TRUE ? 1 : 0,
        fastCd == JNI_TRUE ? 1 : 0,
        execProfile);
}

JNIEXPORT jstring JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGetCompilerTelemetry(JNIEnv* env, jobject, jlong handle) {
    char buf[256]{};
    storm_saturn_get_compiler_telemetry(reinterpret_cast<StormSaturnContext*>(handle), buf, sizeof(buf));
    return safe_new_string_utf(env, buf);
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkConfigureDriver(
    JNIEnv* env, jobject, jint mode, jstring driverPath, jstring hookDir, jstring tmpDir
) {
    std::string dpath = jstr_to_std(env, driverPath);
    std::string hdir = jstr_to_std(env, hookDir);
    std::string tdir = jstr_to_std(env, tmpDir);
    return storm_saturn_vk_configure_driver(mode, dpath.c_str(), hdir.c_str(), tdir.c_str());
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetGyroTilt(JNIEnv*, jobject, jfloat tiltX, jfloat tiltY) {
    auto& pp = storm::post_process_state();
    pp.gyro_tilt_x.store(std::clamp<float>(tiltX, -1.0f, 1.0f), std::memory_order_relaxed);
    pp.gyro_tilt_y.store(std::clamp<float>(tiltY, -1.0f, 1.0f), std::memory_order_relaxed);
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetRetroArchShader(JNIEnv* env, jobject, jstring presetPath) {
    std::string p = jstr_to_std(env, presetPath);
    storm::librashader_set_preset(p);
    return storm::librashader_is_available() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetRetroArchShaderParam(JNIEnv* env, jobject, jstring paramName, jfloat value) {
    std::string name = jstr_to_std(env, paramName);
    if (!name.empty()) {
        storm::librashader_set_param(name, static_cast<float>(value));
    }
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeClearRetroArchShaderParams(JNIEnv*, jobject) {
    storm::librashader_clear_params();
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeIsLibrashaderAvailable(JNIEnv*, jobject) {
    return storm::librashader_is_available() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkSetPipelineCacheFile(JNIEnv* env, jobject, jstring path) {
    storm::vk_set_pipeline_cache_file(jstr_to_std(env, path));
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetShaderCacheDir(JNIEnv* env, jobject, jstring dir) {
    storm::gles_set_program_cache_dir(jstr_to_std(env, dir));
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkProbeSupport(JNIEnv*, jobject) {
    std::string dev;
    return storm::vk_probe_support(dev) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkProbeInfo(JNIEnv* env, jobject) {
    uint32_t vendor_id = 0;
    std::string dev, dev_ver, inst_ver, drv_info;
    if (!storm::vk_probe_full_info(vendor_id, dev, dev_ver, inst_ver, drv_info)) {
        return safe_new_string_utf(env, "");
    }
    char vbuf[32];
    std::snprintf(vbuf, sizeof(vbuf), "0x%X", vendor_id);
    std::string info = std::string(vbuf) + "|" + dev + "|" + dev_ver + "|" + drv_info;
    return safe_new_string_utf(env, info.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkSupportsCustomDriver(JNIEnv*, jobject) {
    return storm::vk_supports_custom_driver() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkSetAdrenoTurbo(JNIEnv*, jobject, jboolean enabled) {
    storm::vk_set_adreno_turbo(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkInit(JNIEnv* env, jobject, jobject surface, jstring customDriverPath, jstring nativeLibDir, jstring tmpDir) {
    if (!surface) return JNI_FALSE;
    ANativeWindow* win = ANativeWindow_fromSurface(env, surface);
    if (!win) return JNI_FALSE;
    {
        std::lock_guard<std::mutex> lock(g_vk_surf_mu);
        g_vk_surface_w = ANativeWindow_getWidth(win);
        g_vk_surface_h = ANativeWindow_getHeight(win);
    }
    std::string drv = jstr_to_std(env, customDriverPath);
    std::string libdir = jstr_to_std(env, nativeLibDir);
    std::string tmp = jstr_to_std(env, tmpDir);
    bool ok = storm::vk_init(win, drv, libdir, tmp);
    ANativeWindow_release(win);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkResize(JNIEnv*, jobject, jint width, jint height) {
    {
        std::lock_guard<std::mutex> lock(g_vk_surf_mu);
        g_vk_surface_w = width;
        g_vk_surface_h = height;
    }
    storm::vk_resize(width, height);
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkRender(JNIEnv*, jobject, jlong handle, jint filterMode, jint aspectMode) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return JNI_TRUE;
    std::lock_guard<std::mutex> frame_lock(g_vk_frame_mu);

    int sw = 0, sh = 0;
    // SAT-030: Prefer live Vulkan swapchain extent so viewport coordinates ALWAYS align
    // with swap_extent_ across Portrait <-> Landscape rotations (eliminating top-right crop!)
    storm::vk_get_extent(sw, sh);
    if (sw <= 0 || sh <= 0) {
        std::lock_guard<std::mutex> lock(g_vk_surf_mu);
        sw = g_vk_surface_w;
        sh = g_vk_surface_h;
    }

    int fw = 0, fh = 0;
    float fps = 59.826f, aspect = 4.0f / 3.0f;
    const uint64_t cur_seq = storm::pp_get_frame_seq();
    const bool can_reuse = (g_vk_last_ctx == ctx) &&
                           (g_vk_last_seq == cur_seq) &&
                           !g_vk_frame_staging.empty() &&
                           (g_vk_last_fw > 0 && g_vk_last_fh > 0);
    if (can_reuse) {
        fw = g_vk_last_fw;
        fh = g_vk_last_fh;
        aspect = g_vk_last_aspect;
    } else {
        // Release frame_mu immediately after memcpy so GPU fence/acquire/present never stalls emulation
        if (!snapshot_frame_rgba(ctx, g_vk_frame_staging, fw, fh, fps, aspect)) {
            return JNI_TRUE;
        }
        g_vk_last_ctx = ctx;
        g_vk_last_seq = cur_seq;
        g_vk_last_fw = fw;
        g_vk_last_fh = fh;
        g_vk_last_aspect = aspect;
    }

    if (fw <= 0 || fh <= 0 || g_vk_frame_staging.empty()) {
        return JNI_TRUE;
    }
    int vx = 0, vy = 0, vw = sw, vh = sh;
    compute_viewport(sw, sh, fw, fh, aspect, aspectMode, vx, vy, vw, vh);
    bool linear = (filterMode != STORM_VIDEO_FILTER_NEAREST);
    return storm::vk_render(g_vk_frame_staging.data(), fw, fh, vx, vy, vw, vh, linear) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeVkDestroy(JNIEnv*, jobject) {
    {
        std::lock_guard<std::mutex> frame_lock(g_vk_frame_mu);
        g_vk_last_ctx = nullptr;
        g_vk_last_seq = 0;
        g_vk_last_fw = 0;
        g_vk_last_fh = 0;
    }
    {
        std::lock_guard<std::mutex> lock(g_vk_surf_mu);
        g_vk_surface_w = 0;
        g_vk_surface_h = 0;
    }
    storm::vk_destroy();
}

JNIEXPORT jboolean JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGlesInit(JNIEnv*, jobject) {
    return storm::gles_init() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGlesResize(JNIEnv*, jobject, jint width, jint height) {
    {
        std::lock_guard<std::mutex> lock(g_gl_surf_mu);
        g_gl_surface_w = width;
        g_gl_surface_h = height;
    }
    storm::gles_resize(width, height);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeSetViewportRect(
    JNIEnv*, jobject, jint x, jint y, jint width, jint height, jint rootWidth, jint rootHeight
) {
    std::lock_guard<std::mutex> lock(g_custom_vp_mu);
    if (width > 0 && height > 0) {
        g_custom_vp_x = x;
        g_custom_vp_y = y;
        g_custom_vp_w = width;
        g_custom_vp_h = height;
        g_custom_vp_root_w = rootWidth;
        g_custom_vp_root_h = rootHeight;
    } else {
        g_custom_vp_x = 0;
        g_custom_vp_y = 0;
        g_custom_vp_w = 0;
        g_custom_vp_h = 0;
        g_custom_vp_root_w = 0;
        g_custom_vp_root_h = 0;
    }
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGlesRender(JNIEnv*, jobject, jlong handle, jint filterMode, jint aspectMode) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    if (!ctx) return;
    std::lock_guard<std::mutex> frame_lock(g_gl_frame_mu);

    int sw = 0, sh = 0;
    {
        std::lock_guard<std::mutex> lock(g_gl_surf_mu);
        sw = g_gl_surface_w;
        sh = g_gl_surface_h;
    }

    int fw = 0, fh = 0;
    float fps = 59.826f, aspect = 4.0f / 3.0f;
    const uint64_t cur_seq = storm::pp_get_frame_seq();
    const bool can_reuse = (g_gl_last_ctx == ctx) &&
                           (g_gl_last_seq == cur_seq) &&
                           !g_gl_frame_staging.empty() &&
                           (g_gl_last_fw > 0 && g_gl_last_fh > 0) &&
                           (g_gl_last_sw == sw && g_gl_last_sh == sh);
    if (can_reuse) {
        fw = g_gl_last_fw;
        fh = g_gl_last_fh;
        aspect = g_gl_last_aspect;
    } else {
        if (!snapshot_frame_rgba(ctx, g_gl_frame_staging, fw, fh, fps, aspect)) return;
        g_gl_last_ctx = ctx;
        g_gl_last_seq = cur_seq;
        g_gl_last_fw = fw;
        g_gl_last_fh = fh;
        g_gl_last_aspect = aspect;
        g_gl_last_sw = sw;
        g_gl_last_sh = sh;
    }

    int vx = 0, vy = 0, vw = sw, vh = sh;
    compute_viewport(sw, sh, fw, fh, aspect, aspectMode, vx, vy, vw, vh);
    // Convert top-left layout coordinates to OpenGL bottom-left origin
    int gl_y = std::max(0, sh - (vy + vh));
    storm::gles_render(g_gl_frame_staging.data(), fw, fh, vx, gl_y, vw, vh, filterMode);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeGlesDestroy(JNIEnv*, jobject) {
    {
        std::lock_guard<std::mutex> frame_lock(g_gl_frame_mu);
        g_gl_last_ctx = nullptr;
        g_gl_last_seq = 0;
        g_gl_last_fw = 0;
        g_gl_last_fh = 0;
        g_gl_last_sw = 0;
        g_gl_last_sh = 0;
    }
    {
        std::lock_guard<std::mutex> lock(g_gl_surf_mu);
        g_gl_surface_w = 0;
        g_gl_surface_h = 0;
    }
    storm::gles_destroy();
}


static std::string b2_netplay_jstr(JNIEnv* env, jstring s) {
    if (!s) return "";
    const char* c = env->GetStringUTFChars(s, nullptr);
    if (!c) return "";
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayStartLocal(JNIEnv* env, jclass, jlong handle, jstring gameTitle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    std::string gt = b2_netplay_jstr(env, gameTitle);
    return static_cast<jint>(storm_saturn_netplay_start_local(ctx, gt.c_str()));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayStartLanHost(JNIEnv* env, jclass, jlong handle, jstring gameTitle, jstring roomName, jint tcpPort) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    std::string gt = b2_netplay_jstr(env, gameTitle);
    std::string rn = b2_netplay_jstr(env, roomName);
    return static_cast<jint>(storm_saturn_netplay_start_lan_host(ctx, gt.c_str(), rn.c_str(), static_cast<uint16_t>(tcpPort)));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayStartLanClient(JNIEnv* env, jclass, jlong handle, jstring hostIp, jint tcpPort) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    std::string ip = b2_netplay_jstr(env, hostIp);
    return static_cast<jint>(storm_saturn_netplay_start_lan_client(ctx, ip.c_str(), static_cast<uint16_t>(tcpPort)));
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayStartInternet(JNIEnv* env, jclass, jlong handle, jint mode, jstring roomCode, jint playerSlot, jstring gameTitle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    std::string rc = b2_netplay_jstr(env, roomCode);
    std::string gt = b2_netplay_jstr(env, gameTitle);
    return static_cast<jint>(storm_saturn_netplay_start_internet(ctx, static_cast<int>(mode), rc.c_str(),
                                                            static_cast<int>(playerSlot), gt.c_str(), nullptr, nullptr));
}

JNIEXPORT jobjectArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayDiscoverLan(JNIEnv* env, jclass, jint timeoutMs) {
    StormNetplayLanRoom rooms[16]{};
    int n = storm_saturn_netplay_discover_lan(rooms, 16, static_cast<int>(timeoutMs));
    jclass strCls = env->FindClass("java/lang/String");
    if (!strCls || env->ExceptionCheck()) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return nullptr;
    }
    const jsize count = (n > 0) ? static_cast<jsize>(n) : 0;
    jobjectArray arr = env->NewObjectArray(count, strCls, nullptr);
    if (!arr || env->ExceptionCheck()) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        env->DeleteLocalRef(strCls);
        return nullptr;
    }
    for (int i = 0; i < n; ++i) {
        char line[512]{};
        std::snprintf(line, sizeof(line), "%s|%u|%s|%s|%s|%d",
                      rooms[i].host_ip, static_cast<unsigned>(rooms[i].port),
                      rooms[i].room_name, rooms[i].emulator, rooms[i].game_title, rooms[i].player_count);
        jstring s = safe_new_string_utf(env, line);
        if (s) {
            env->SetObjectArrayElement(arr, i, s);
            env->DeleteLocalRef(s);
        }
    }
    env->DeleteLocalRef(strCls);
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayPushRelayPacket(JNIEnv* env, jclass, jlong handle, jint frame, jint channel,
                               jint playerSlot, jint flags, jbyteArray payload) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    jbyte* ptr = nullptr;
    jsize len = 0;
    if (payload) {
        len = env->GetArrayLength(payload);
        if (len > 0) ptr = env->GetByteArrayElements(payload, nullptr);
    }
    int rc = storm_saturn_netplay_push_relay_packet(ctx, static_cast<uint32_t>(frame), static_cast<uint16_t>(channel),
                                             static_cast<uint8_t>(playerSlot), static_cast<uint8_t>(flags),
                                             reinterpret_cast<const uint8_t*>(ptr),
                                             static_cast<uint16_t>(len > 0 ? len : 0));
    if (ptr) env->ReleaseByteArrayElements(payload, ptr, JNI_ABORT);
    return static_cast<jint>(rc);
}

JNIEXPORT jstring JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayGetStatus(JNIEnv* env, jclass, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    StormNetplayStatus st{};
    if (storm_saturn_netplay_get_status(ctx, &st) != 0) return safe_new_string_utf(env, "");
    char buf[384]{};
    std::snprintf(buf, sizeof(buf), "%d|%d|%d|%d|%d|%d|%llu|%llu|%s|%s",
                  st.mode, st.active, st.connected, st.player_slot, st.player_count, st.ping_ms,
                  static_cast<unsigned long long>(st.tx_packets),
                  static_cast<unsigned long long>(st.rx_packets),
                  st.room_code, st.status_text);
    return safe_new_string_utf(env, buf);
}

JNIEXPORT void JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayStop(JNIEnv*, jclass, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    storm_saturn_netplay_stop(ctx);
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplaySendInput(JNIEnv*, jclass, jlong handle, jint frame, jint playerSlot, jint padMask) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    return static_cast<jint>(storm_saturn_netplay_send_input(ctx, static_cast<uint32_t>(frame),
                                                              static_cast<uint8_t>(playerSlot),
                                                              static_cast<uint32_t>(padMask)));
}

JNIEXPORT jintArray JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplayPollInput(JNIEnv* env, jclass, jlong handle) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    uint32_t frame = 0;
    uint8_t slot = 0;
    uint32_t mask = 0;
    if (storm_saturn_netplay_poll_input(ctx, &frame, &slot, &mask) == 0) {
        return nullptr;
    }
    jint out[3] = { static_cast<jint>(frame), static_cast<jint>(slot), static_cast<jint>(mask) };
    jintArray arr = env->NewIntArray(3);
    if (!arr) return nullptr;
    env->SetIntArrayRegion(arr, 0, 3, out);
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_stormsaturn_emulator_core_NativeSaturnCore_nativeNetplaySetRelayInfo(JNIEnv*, jclass, jlong handle, jint playerCount, jint pingMs) {
    auto* ctx = reinterpret_cast<StormSaturnContext*>(handle);
    return static_cast<jint>(storm_saturn_netplay_set_relay_info(ctx, static_cast<int>(playerCount), static_cast<int>(pingMs)));
}

} // extern "C"

#endif // ANDROID
