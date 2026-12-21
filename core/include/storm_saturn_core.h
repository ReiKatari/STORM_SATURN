#ifndef STORM_SATURN_CORE_H
#define STORM_SATURN_CORE_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#if defined(_WIN32)
  #if defined(STORM_SATURN_STATIC)
    #define STORM_SATURN_API
  #elif defined(STORM_SATURN_EXPORTS)
    #define STORM_SATURN_API __declspec(dllexport)
  #else
    #define STORM_SATURN_API __declspec(dllimport)
  #endif
#else
  #define STORM_SATURN_API __attribute__((visibility("default")))
#endif

#define STORM_SATURN_VERSION_STRING "2.4.11"
#define STORM_SATURN_CORE_VERSION STORM_SATURN_VERSION_STRING

/* Sega Saturn Controller Buttons Bitmask */
enum {
    STORM_SATURN_KEY_UP    = 1u << 0,
    STORM_SATURN_KEY_DOWN  = 1u << 1,
    STORM_SATURN_KEY_LEFT  = 1u << 2,
    STORM_SATURN_KEY_RIGHT = 1u << 3,
    STORM_SATURN_KEY_A     = 1u << 4,
    STORM_SATURN_KEY_B     = 1u << 5,
    STORM_SATURN_KEY_C     = 1u << 6,
    STORM_SATURN_KEY_X     = 1u << 7,
    STORM_SATURN_KEY_Y     = 1u << 8,
    STORM_SATURN_KEY_Z     = 1u << 9,
    STORM_SATURN_KEY_L     = 1u << 10,
    STORM_SATURN_KEY_R     = 1u << 11,
    STORM_SATURN_KEY_START   = 1u << 12,
    STORM_SATURN_KEY_COIN    = 1u << 13,
    STORM_SATURN_KEY_SERVICE = 1u << 14,
    STORM_SATURN_KEY_TEST    = 1u << 15,
};

/* Saturn Core Backend IDs */
enum {
    STORM_SATURN_CORE_EMIR            = 0, /* ymir_libretro (Ymir 0.4.0) - Default */
    STORM_SATURN_CORE_BEETLE          = 1, /* mednafen_saturn_libretro (Beetle Saturn 1.32.1) */
    STORM_SATURN_CORE_YABASANSHIRO    = 2, /* yabasanshiro_libretro (YabaSanshiro 3.4.2, HW GLES/GL) */
    STORM_SATURN_CORE_KRONOS          = 3, /* kronos_libretro (Kronos 2.7.0, HW GL 4.3 / ST-V) */
    STORM_SATURN_CORE_YABAUSE         = 4, /* yabause_libretro (Yabause 0.9.15, Software/HLE) */
    STORM_SATURN_CORE_YMIR_STANDALONE = 5, /* Ymir Standalone 0.4.1 (Windows D3D12/SDL3) */
    STORM_SATURN_CORE_UNIFIED         = 6, /* Unified STORM orchestrator + auto-fallback */
    STORM_SATURN_CORE_AUTO            = 6, /* Alias for Unified */
};

/* Saturn Console Hardware Models */
typedef enum StormSaturnConsoleModel {
    STORM_SATURN_CONSOLE_SEGA_SATURN    = 0,
    STORM_SATURN_CONSOLE_SEGA_STV       = 2,
} StormSaturnConsoleModel;

/* Unified Execution Profiles */
typedef enum StormSaturnExecProfile {
    STORM_SATURN_EXEC_AUTO_HYBRID     = 0,
    STORM_SATURN_EXEC_PERFORMANCE_HW  = 1,
    STORM_SATURN_EXEC_ACCURACY_SW_JIT = 2,
    STORM_SATURN_EXEC_STORM_THREADED  = 3,
    STORM_SATURN_EXEC_YMIR_THREADED   = 3,
} StormSaturnExecProfile;

/* STORM Compiler Modes (5 unified profiles) */
typedef enum StormCompilerMode {
    STORM_COMPILER_COMPATIBILITY     = 0,
    STORM_COMPILER_BALANCED          = 1,
    STORM_COMPILER_PERFORMANCE       = 2,
    STORM_COMPILER_ULTRA             = 3,
    STORM_COMPILER_AUTO              = 4,
    /* Backward-compatible aliases */
    STORM_COMPILER_SAFE_INTERPRETER  = STORM_COMPILER_COMPATIBILITY,
    STORM_COMPILER_BALANCED_JIT      = STORM_COMPILER_BALANCED,
    STORM_COMPILER_TURBO_COMPILER    = STORM_COMPILER_PERFORMANCE,
    STORM_COMPILER_EXTREME_OVERCLOCK = STORM_COMPILER_ULTRA,
} StormCompilerMode;

/* Saturn Expansion Cartridges */
enum {
    STORM_SATURN_CART_AUTO           = 0,
    STORM_SATURN_CART_NONE           = 1,
    STORM_SATURN_CART_BACKUP_RAM     = 2,
    STORM_SATURN_CART_EXT_RAM_1MB    = 3,
    STORM_SATURN_CART_EXT_RAM_4MB    = 4,
    STORM_SATURN_CART_ROM_KOF95      = 5,
    STORM_SATURN_CART_ROM_ULTRAMAN   = 6,
};

/* Saturn Regions */
enum {
    STORM_SATURN_REGION_AUTO   = 0,
    STORM_SATURN_REGION_JP     = 1,
    STORM_SATURN_REGION_NA     = 2,
    STORM_SATURN_REGION_EU     = 3,
    STORM_SATURN_REGION_TW     = 4,
    STORM_SATURN_REGION_KR     = 5,
};

/* Saturn Controller Modes */
enum {
    STORM_SATURN_PAD_STANDARD_6BTN = 0,
    STORM_SATURN_PAD_ANALOG_3D     = 1,
};

/* Pixel output formats for storm_saturn_copy_frame */
enum {
    STORM_PIXEL_FORMAT_RGBA8888 = 0,
    STORM_PIXEL_FORMAT_BGRA8888 = 1,
};

/* Video Filters */
enum {
    STORM_VIDEO_FILTER_NEAREST        = 0,
    STORM_VIDEO_FILTER_BILINEAR       = 1,
    STORM_VIDEO_FILTER_CRT_SCANLINES  = 2,
    STORM_VIDEO_FILTER_DITHER_BLEND   = 3,
    STORM_VIDEO_FILTER_SHARP_BILINEAR = 4,
    STORM_VIDEO_FILTER_VIBRANT_HD     = 5,
    STORM_VIDEO_FILTER_NTSC_COMPOSITE = 6,
    STORM_VIDEO_FILTER_FSR1           = 7,
    STORM_VIDEO_FILTER_FSR3           = 8,
};

/* FSR Quality Presets */
enum {
    STORM_FSR_QUALITY_ULTRA_QUALITY = 0,
    STORM_FSR_QUALITY_QUALITY       = 1,
    STORM_FSR_QUALITY_BALANCED      = 2,
    STORM_FSR_QUALITY_PERFORMANCE   = 3,
    STORM_FSR_QUALITY_CUSTOM        = 4,
};

/* 3D Depth & Stereoscopic Modes */
enum {
    STORM_3D_MODE_OFF                = 0,
    STORM_3D_MODE_GYRO_PARALLAX      = 1,
    STORM_3D_MODE_ANAGLYPH           = 2,
    STORM_3D_MODE_SBS_XR             = 3,
    STORM_3D_MODE_SBS_FULL           = 4,
    STORM_3D_MODE_INTERLACED         = 5,
    STORM_3D_MODE_CARDBOARD_VR       = 6,
    STORM_3D_MODE_REVERSE_INTERLACED = 7,
};

/* STORM Compiler Performance Modes */
enum {
    STORM_PERF_AUTO        = 0,
    STORM_PERF_BATTERY     = 1,
    STORM_PERF_BALANCED    = 2,
    STORM_PERF_PERFORMANCE = 3,
};

/* Saturn Memory Regions for Cheat Finder & Inspector */
enum {
    STORM_MEM_WORK_RAM_HIGH = 0, /* 0x06000000 - 0x060FFFFF (1 MiB) */
    STORM_MEM_WORK_RAM_LOW  = 1, /* 0x00200000 - 0x002FFFFF (1 MiB) */
    STORM_MEM_ALL_WORK_RAM  = 2, /* 2 MiB combined (Low + High) */
    STORM_MEM_BACKUP_RAM    = 3, /* Internal 32 KiB Backup SRAM */
};

/* RAM Cheat Finder Comparison Operators */
enum {
    STORM_SEARCH_EQ        = 0,
    STORM_SEARCH_NEQ       = 1,
    STORM_SEARCH_GT        = 2,
    STORM_SEARCH_LT        = 3,
    STORM_SEARCH_CHANGED   = 4,
    STORM_SEARCH_UNCHANGED = 5,
    STORM_SEARCH_INCREASED = 6,
    STORM_SEARCH_DECREASED = 7,
};

/* Error codes */
#define STORM_OK                   (0)
#define STORM_ERR_GENERIC          (-1)
#define STORM_ERR_INVALID_ARG      (-2)
#define STORM_ERR_CORE_LOAD        (-3)
#define STORM_ERR_ROM_LOAD         (-4)
#define STORM_ERR_BIOS_MISSING     (-5)
#define STORM_ERR_HARDCORE_BLOCKED (-10)

typedef struct StormSaturnContext StormSaturnContext;

typedef struct StormSaturnDiscInfo {
    char     title[128];
    char     product_id[32];
    char     version[16];
    char     release_date[16];
    char     region[32];
    char     maker[32];
    char     format[16];       /* CHD, CUE, ISO, CCD, MDS, M3U */
    int      disc_number;
    int      disc_total;
    char     ra_hash[33];
    char     active_core_name[32];
    char     active_core_version[32];
    int      active_core_id;
    int      recommended_cart; /* STORM_SATURN_CART_* */
    int      supports_3d_pad;
    uint64_t file_size_bytes;
} StormSaturnDiscInfo;

typedef struct StormSaturnBiosStatus {
    int  has_jp_bios;          /* sega_101.bin */
    int  jp_md5_valid;
    int  has_us_eu_bios;       /* mpr-17933.bin */
    int  us_eu_md5_valid;
    int  has_generic_bios;     /* saturn_bios.bin */
    int  has_kof95_rom;        /* mpr-18811-mx.ic1 */
    int  has_ultraman_rom;     /* mpr-19367-mx.ic1 */
    int  has_stv_bios;         /* stvbios.zip */
    char jp_md5[33];
    char us_eu_md5[33];
    char generic_md5[33];
} StormSaturnBiosStatus;

typedef struct StormSaturnConfig {
    int   core_id;                  /* STORM_SATURN_CORE_* */
    int   resolution_scale;         /* 1, 2, 3, 4, 6, 8 */
    int   region;                   /* STORM_SATURN_REGION_* */
    int   cartridge;                /* STORM_SATURN_CART_* */
    int   pad_type_p1;              /* STORM_SATURN_PAD_* */
    int   pad_type_p2;              /* STORM_SATURN_PAD_* */
    int   hle_bios_fallback;        /* 0 or 1 (YabaSanshiro/Yabause) */
    int   deinterlace;              /* 0 or 1 (Emir/Ymir) */
    int   transparent_mesh;         /* 0 or 1 (Mesh transparency smoothing) */
    int   sh2_cache_emulation;      /* 0 or 1 (Emir/Ymir) */
    int   threaded_vdp;             /* 0 or 1 */
    int   overscan_crop;            /* 0=Off, 1=Auto, 2=Custom */
    int   first_scanline;           /* 0..40 */
    int   last_scanline;            /* 200..239 */
    int   widescreen_16_9;          /* 0 or 1 (YabaSanshiro/Kronos) */
    int   frame_skip;               /* 0..3 */
    int   video_filter;             /* STORM_VIDEO_FILTER_* */
    int   depth_3d_mode;            /* STORM_3D_MODE_* */
    int   depth_3d_strength;        /* 0..100 */
    float master_volume;            /* 0.0..2.0 */
    int   audio_interp_mode;        /* 0=Nearest, 1=Linear, 2=Hermite */
    int   rewind_enabled;           /* 0 or 1 */
    int   rewind_buffer_mb;         /* 16..256 */
    int   rewind_interval;          /* frames between snapshots (default 30) */
    char  cores_dir[512];           /* directory with libretro .dll / .so cores */
    char  system_dir[512];          /* BIOS + cartridge ROMs directory */
    char  save_dir[512];            /* Backup RAM (.bkr/.srm) directory */
} StormSaturnConfig;

/* RetroAchievements Events (rcheevos 12.5.0) */
enum {
    STORM_RA_EVENT_NONE             = 0,
    STORM_RA_EVENT_ACH_TRIGGERED    = 1,
    STORM_RA_EVENT_ACH_PRIMED       = 2,
    STORM_RA_EVENT_ACH_UNPRIMED     = 3,
    STORM_RA_EVENT_ACH_MEASURED     = 4,
    STORM_RA_EVENT_LBOARD_STARTED   = 5,
    STORM_RA_EVENT_LBOARD_UPDATED   = 6,
    STORM_RA_EVENT_LBOARD_CANCELED  = 7,
    STORM_RA_EVENT_LBOARD_TRIGGERED = 8,
    STORM_RA_EVENT_ACH_RESET        = 9,
};

typedef struct StormSaturnRaEvent {
    int      type;
    uint32_t id;
    int32_t  value;
    int32_t  target;
    char     formatted[64];
} StormSaturnRaEvent;

/* Lifecycle */
STORM_SATURN_API const char* storm_saturn_version(void);
STORM_SATURN_API StormSaturnContext* storm_saturn_create(void);
STORM_SATURN_API void storm_saturn_destroy(StormSaturnContext* ctx);
STORM_SATURN_API void storm_saturn_reset(StormSaturnContext* ctx);

/* Configuration & Core Availability */
STORM_SATURN_API void storm_saturn_get_default_config(StormSaturnConfig* out_cfg);
STORM_SATURN_API int  storm_saturn_set_config(StormSaturnContext* ctx, const StormSaturnConfig* cfg);
STORM_SATURN_API int  storm_saturn_set_compiler_options(StormSaturnContext* ctx, int storm_compiler_enabled, int perf_mode, int sh2_overclock_pct);
STORM_SATURN_API int  storm_saturn_set_console_model(StormSaturnContext* ctx, int32_t console_model);
STORM_SATURN_API int  storm_saturn_set_compiler_config(StormSaturnContext* ctx,
                                                       int32_t compiler_mode,
                                                       int32_t cache_mb,
                                                       int32_t sh2_overclock_pct,
                                                       int32_t threaded_vdp,
                                                       int32_t threaded_scsp,
                                                       int32_t rbg_compute,
                                                       int32_t fast_cd,
                                                       int32_t exec_profile);
STORM_SATURN_API int  storm_saturn_get_compiler_telemetry(StormSaturnContext* ctx, char* out_buf, int32_t out_cap);
STORM_SATURN_API int  storm_saturn_vk_configure_driver(int32_t mode, const char* driver_path, const char* hook_dir, const char* tmp_dir);
STORM_SATURN_API int  storm_saturn_is_core_available(const char* cores_dir, int core_id);
STORM_SATURN_API int  storm_saturn_get_core_info(const char* cores_dir, int core_id,
                                                 char* out_name, int name_cap,
                                                 char* out_version, int ver_cap,
                                                 int* out_hw_render);
STORM_SATURN_API int  storm_saturn_inspect_bios(const char* system_dir, StormSaturnBiosStatus* out_status);
STORM_SATURN_API int  storm_saturn_sync_bios_aliases(const char* system_dir);

/* Disc Loading & Inspection */
STORM_SATURN_API int  storm_saturn_load_game(StormSaturnContext* ctx, const char* disc_path);
STORM_SATURN_API void storm_saturn_unload_game(StormSaturnContext* ctx);
STORM_SATURN_API int  storm_saturn_inspect_disc(const char* disc_path, StormSaturnDiscInfo* out_info);
STORM_SATURN_API int  storm_saturn_get_disc_info(const StormSaturnContext* ctx, StormSaturnDiscInfo* out_info);

/* Multi-Disc Swapping (.m3u / CD tray) */
STORM_SATURN_API int  storm_saturn_disc_get_count(const StormSaturnContext* ctx);
STORM_SATURN_API int  storm_saturn_disc_get_index(const StormSaturnContext* ctx);
STORM_SATURN_API int  storm_saturn_disc_swap(StormSaturnContext* ctx, int new_index);

/* Execution & Input */
STORM_SATURN_API void storm_saturn_set_keys(StormSaturnContext* ctx, int port, uint32_t mask);
STORM_SATURN_API void storm_saturn_set_analog(StormSaturnContext* ctx, int port,
                                              int16_t lx, int16_t ly,
                                              uint16_t l_trig, uint16_t r_trig);
STORM_SATURN_API int  storm_saturn_run_frame(StormSaturnContext* ctx);
STORM_SATURN_API int  storm_saturn_run_frames(StormSaturnContext* ctx, int count, int skip_intermediate_video);
STORM_SATURN_API void storm_saturn_set_fast_forward(StormSaturnContext* ctx, float mult);

/* Video */
STORM_SATURN_API int  storm_saturn_get_video_info(const StormSaturnContext* ctx, int* out_w, int* out_h, float* out_fps, float* out_aspect);
STORM_SATURN_API int  storm_saturn_copy_frame(StormSaturnContext* ctx, uint32_t* dst, int dst_stride_px, int pixel_format);
STORM_SATURN_API int  storm_saturn_get_raw_frame_rgba(const StormSaturnContext* ctx, const uint32_t** out_ptr, int* out_w, int* out_h);
STORM_SATURN_API int  storm_saturn_acquire_front_frame(StormSaturnContext* ctx, const uint32_t** out_rgba, int* out_w, int* out_h, float* out_fps, float* out_aspect);
STORM_SATURN_API void storm_saturn_release_front_frame(StormSaturnContext* ctx);

/* Audio */
STORM_SATURN_API int  storm_saturn_read_audio(StormSaturnContext* ctx, int16_t* dst_interleaved, int max_frames);
STORM_SATURN_API int  storm_saturn_get_audio_sample_rate(const StormSaturnContext* ctx);
STORM_SATURN_API void storm_saturn_set_audio_stereo_panorama(StormSaturnContext* ctx, int level);

/* Save States & Backup RAM */
STORM_SATURN_API int  storm_saturn_save_state_file(StormSaturnContext* ctx, const char* path);
STORM_SATURN_API int  storm_saturn_load_state_file(StormSaturnContext* ctx, const char* path);
STORM_SATURN_API int  storm_saturn_save_backup_ram(StormSaturnContext* ctx, const char* path);
STORM_SATURN_API int  storm_saturn_load_backup_ram(StormSaturnContext* ctx, const char* path);

/* Rewind */
STORM_SATURN_API int  storm_saturn_rewind_step(StormSaturnContext* ctx);
STORM_SATURN_API int  storm_saturn_rewind_available_frames(const StormSaturnContext* ctx);
STORM_SATURN_API void storm_saturn_set_rewind_active(StormSaturnContext* ctx, int active);

/* Cheats & RAM Cheat Finder */
STORM_SATURN_API void   storm_saturn_cheats_clear(StormSaturnContext* ctx);
STORM_SATURN_API int    storm_saturn_cheat_add(StormSaturnContext* ctx, const char* name, const char* code, int enabled);
STORM_SATURN_API size_t storm_saturn_read_memory(const StormSaturnContext* ctx, int region, uint32_t addr, uint8_t* dst, size_t len);
STORM_SATURN_API int    storm_saturn_write_memory(StormSaturnContext* ctx, int region, uint32_t addr, const uint8_t* src, size_t len);
STORM_SATURN_API int    storm_saturn_mem_search_reset(StormSaturnContext* ctx, int region, int value_size_bytes);
STORM_SATURN_API int    storm_saturn_mem_search_filter(StormSaturnContext* ctx, int cmp_op, uint32_t target_value);
STORM_SATURN_API int    storm_saturn_mem_search_get_results(const StormSaturnContext* ctx, uint32_t* out_addrs, uint32_t* out_vals, int max_count);

/* RetroAchievements (rcheevos 12.5.0, RC_CONSOLE_SATURN = 39) */
STORM_SATURN_API int  storm_saturn_compute_ra_hash(const char* disc_path, char* out_hash_33);
STORM_SATURN_API int  storm_saturn_get_loaded_ra_hash(const StormSaturnContext* ctx, char* out_hash_33);
STORM_SATURN_API int  storm_saturn_set_hardcore_mode(StormSaturnContext* ctx, int enabled);
STORM_SATURN_API int  storm_saturn_get_hardcore_mode(const StormSaturnContext* ctx);
STORM_SATURN_API void storm_saturn_ra_reset(StormSaturnContext* ctx);
STORM_SATURN_API void storm_saturn_ra_clear_all(StormSaturnContext* ctx);
STORM_SATURN_API int  storm_saturn_ra_activate_achievement(StormSaturnContext* ctx, uint32_t id, const char* memaddr);
STORM_SATURN_API void storm_saturn_ra_deactivate_achievement(StormSaturnContext* ctx, uint32_t id);
STORM_SATURN_API int  storm_saturn_ra_activate_leaderboard(StormSaturnContext* ctx, uint32_t id, const char* memaddr, const char* format);
STORM_SATURN_API void storm_saturn_ra_deactivate_leaderboard(StormSaturnContext* ctx, uint32_t id);
STORM_SATURN_API int  storm_saturn_ra_activate_rich_presence(StormSaturnContext* ctx, const char* script);
STORM_SATURN_API int  storm_saturn_ra_poll_event(StormSaturnContext* ctx, StormSaturnRaEvent* out_event);
STORM_SATURN_API int  storm_saturn_ra_get_rich_presence(StormSaturnContext* ctx, char* out_buf, int buf_size);
STORM_SATURN_API int  storm_saturn_ra_get_achievement_measured(const StormSaturnContext* ctx, uint32_t id, uint32_t* out_val, uint32_t* out_target);
STORM_SATURN_API int  storm_saturn_ra_get_achievement_state(const StormSaturnContext* ctx, uint32_t id);
STORM_SATURN_API int  storm_saturn_ra_serialize_progress(const StormSaturnContext* ctx, uint8_t* dst, int capacity);
STORM_SATURN_API int  storm_saturn_ra_deserialize_progress(StormSaturnContext* ctx, const uint8_t* src, int size);

STORM_SATURN_API int  storm_saturn_ra_build_login_request(const char* username, const char* password, const char* api_token,
                                                          char* out_url, int url_cap, char* out_post, int post_cap);
STORM_SATURN_API int  storm_saturn_ra_build_start_session_request(const char* username, const char* api_token, uint32_t game_id,
                                                                  const char* game_hash, int hardcore,
                                                                  char* out_url, int url_cap, char* out_post, int post_cap);
STORM_SATURN_API int  storm_saturn_ra_build_award_request(const char* username, const char* api_token, uint32_t achievement_id,
                                                          int hardcore, const char* game_hash,
                                                          char* out_url, int url_cap, char* out_post, int post_cap);
STORM_SATURN_API int  storm_saturn_ra_build_lboard_request(const char* username, const char* api_token, uint32_t lboard_id,
                                                           int32_t score, const char* game_hash,
                                                           char* out_url, int url_cap, char* out_post, int post_cap);
STORM_SATURN_API int  storm_saturn_ra_build_ping_request(const char* username, const char* api_token, uint32_t game_id,
                                                         const char* rich_presence, const char* game_hash, int hardcore,
                                                         char* out_url, int url_cap, char* out_post, int post_cap);


/* Step B2 Unified Netplay (Local / LAN / Internet / Local-over-Internet) & SIMD */
enum {
    STORM_NETPLAY_MODE_NONE             = 0,
    STORM_NETPLAY_MODE_LOCAL            = 1,
    STORM_NETPLAY_MODE_LAN_HOST         = 2,
    STORM_NETPLAY_MODE_LAN_CLIENT       = 3,
    STORM_NETPLAY_MODE_INTERNET_HOST    = 4,
    STORM_NETPLAY_MODE_INTERNET_CLIENT  = 5,
    STORM_NETPLAY_MODE_LOCAL_NET_HOST   = 6,
    STORM_NETPLAY_MODE_LOCAL_NET_CLIENT = 7,
};

typedef struct StormNetplayStatus {
    int32_t  mode;
    int32_t  active;
    int32_t  connected;
    int32_t  player_slot;
    int32_t  player_count;
    int32_t  ping_ms;
    uint64_t tx_packets;
    uint64_t rx_packets;
    char     room_code[64];
    char     status_text[64];
} StormNetplayStatus;

typedef struct StormNetplayLanRoom {
    char     host_ip[64];
    uint16_t port;
    char     room_name[64];
    char     emulator[32];
    char     game_title[128];
    int32_t  player_count;
} StormNetplayLanRoom;

typedef int (*StormNetplayRelaySendCallback)(const char* room_code,
                                             uint32_t frame,
                                             uint16_t channel,
                                             uint8_t player_slot,
                                             uint8_t flags,
                                             const uint8_t* payload,
                                             uint16_t payload_len,
                                             void* user_data);

STORM_SATURN_API int  storm_saturn_netplay_start_local(StormSaturnContext* ctx, const char* game_title);
STORM_SATURN_API int  storm_saturn_netplay_start_lan_host(StormSaturnContext* ctx, const char* game_title, const char* room_name, uint16_t tcp_port);
STORM_SATURN_API int  storm_saturn_netplay_start_lan_client(StormSaturnContext* ctx, const char* host_ip, uint16_t tcp_port);
STORM_SATURN_API int  storm_saturn_netplay_start_internet(StormSaturnContext* ctx, int mode, const char* room_code, int player_slot,
                                        const char* game_title, StormNetplayRelaySendCallback relay_cb, void* user_data);
STORM_SATURN_API int  storm_saturn_netplay_discover_lan(StormNetplayLanRoom* out_rooms, int max_rooms, int timeout_ms);
STORM_SATURN_API int  storm_saturn_netplay_push_relay_packet(StormSaturnContext* ctx, uint32_t frame, uint16_t channel, uint8_t player_slot,
                                           uint8_t flags, const uint8_t* payload, uint16_t payload_len);
STORM_SATURN_API int  storm_saturn_netplay_get_status(const StormSaturnContext* ctx, StormNetplayStatus* out_status);
STORM_SATURN_API void storm_saturn_netplay_stop(StormSaturnContext* ctx);
STORM_SATURN_API int  storm_saturn_netplay_send_input(StormSaturnContext* ctx, uint32_t frame, uint8_t player_slot, uint32_t pad_mask);
STORM_SATURN_API int  storm_saturn_netplay_poll_input(StormSaturnContext* ctx, uint32_t* out_frame, uint8_t* out_player_slot, uint32_t* out_pad_mask);
STORM_SATURN_API int  storm_saturn_netplay_set_relay_info(StormSaturnContext* ctx, int player_count, int ping_ms);

STORM_SATURN_API const char* storm_saturn_b2_detect_simd(int* out_hw_simd);
STORM_SATURN_API void storm_saturn_b2_swizzle_rgba_to_bgra(const uint32_t* src, uint32_t* dst, int count, int use_simd);
STORM_SATURN_API void storm_saturn_b2_upscale_nearest(const uint32_t* src, int sw, int sh, int scale, uint32_t* dst, int dst_stride_px, int use_simd);

#ifdef __cplusplus
}
#endif

#endif /* STORM_SATURN_CORE_H */
