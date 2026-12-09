#include "storm_saturn_core.h"
#include "storm_compiler.h"

#include <cassert>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <string>
#include <vector>

#define CHECK(cond)                                                                      \
    do {                                                                                 \
        if (!(cond)) {                                                                   \
            std::fprintf(stderr, "FAIL [%s:%d]: %s\n", __FILE__, __LINE__, #cond);       \
            return 1;                                                                    \
        }                                                                                \
    } while (0)

int main() {
    // 1. Version check (must be "2.0.10", strictly no 'v' prefix)
    const char* ver = storm_saturn_version();
    CHECK(ver != nullptr);
    CHECK(ver[0] != 'v' && ver[0] != 'V');
    CHECK(std::strcmp(ver, "2.0.10") == 0);
    std::printf("[OK] Version: %s\n", ver);

    // 2. Context lifecycle & default config roundtrip
    StormSaturnContext* ctx = storm_saturn_create();
    CHECK(ctx != nullptr);

    StormSaturnConfig cfg{};
    storm_saturn_get_default_config(&cfg);
    CHECK(cfg.core_id == STORM_SATURN_CORE_UNIFIED);
    CHECK(cfg.resolution_scale == 1);
    CHECK(cfg.overscan_crop == 1);
    CHECK(cfg.rewind_buffer_mb == 64);
    CHECK(cfg.rewind_interval == 30);

    cfg.resolution_scale = 2;
    cfg.depth_3d_mode = STORM_3D_MODE_REVERSE_INTERLACED;
    cfg.depth_3d_strength = 60;
    std::snprintf(cfg.cores_dir, sizeof(cfg.cores_dir), "%s", "F:\\STORM SATURN\\third_party\\cores\\win64");
    CHECK(storm_saturn_set_config(ctx, &cfg) == STORM_OK);
    CHECK(storm_saturn_set_compiler_options(ctx, 1, STORM_PERF_PERFORMANCE, 125) == STORM_OK);
    std::printf("[OK] Context create, 3D Reverse Interlaced & STORM Compiler roundtrip\n");

    // 2b. Unified Core, Console Model, Compiler Config & Telemetry
    CHECK(storm_saturn_set_console_model(ctx, STORM_SATURN_CONSOLE_SEGA_STV) == STORM_OK);
    CHECK(storm_saturn_set_compiler_config(
              ctx,
              STORM_COMPILER_PERFORMANCE,
              128,
              150,
              1,
              1,
              1,
              1,
              STORM_SATURN_EXEC_ACCURACY_SW_JIT) == STORM_OK);
    char telemetry[256]{};
    CHECK(storm_saturn_get_compiler_telemetry(ctx, telemetry, sizeof(telemetry)) == STORM_OK);
    CHECK(telemetry[0] != '\0');
    CHECK(std::strstr(telemetry, "STORM CORE") != nullptr);
    CHECK(std::strstr(telemetry, "STORM COMPILER:Performance") != nullptr);
    CHECK(std::strstr(telemetry, "OC:150%") != nullptr);
    CHECK(storm_saturn_vk_configure_driver(0, "", "", "") == STORM_OK);
    storm_saturn_set_keys(ctx, 0, STORM_SATURN_KEY_A | STORM_SATURN_KEY_START);
    storm_saturn_set_analog(ctx, 0, 120, -240, 1000, 2000);
    std::printf("[OK] Unified Compiler Telemetry: %s\n", telemetry);

    // 2c. W^X Executable Memory Allocator, SH-2 SMC Dirty-Page Invalidation & Unified Fallback Planner
    CHECK(storm::storm_jit_probe_wx_executable());
    CHECK(storm::storm_test_sh2_smc_invalidation());
    CHECK(storm::storm_test_sh2_jit_semantics());
    unsigned exec_mode = 0;
    void* rw_ptr = nullptr;
    void* rx_ptr = storm::storm_jit_exec_mem_alloc(4096, &exec_mode, &rw_ptr);
    CHECK(rx_ptr != nullptr && rw_ptr != nullptr);
    storm::storm_jit_clear_icache(rx_ptr, 4096);
    storm::storm_jit_exec_mem_free(rx_ptr, 4096);

    storm::DiscPlanInput stv_in{};
    stv_in.requested_core_id = STORM_SATURN_CORE_UNIFIED;
    stv_in.console_model = STORM_SATURN_CONSOLE_SEGA_STV;
    stv_in.is_stv_disc = true;
    auto stv_plan = storm::plan_core_fallback(stv_in);
    CHECK(!stv_plan.core_chain.empty() && stv_plan.core_chain[0] == STORM_SATURN_CORE_KRONOS);

    storm::DiscPlanInput acc_in{};
    acc_in.requested_core_id = STORM_SATURN_CORE_UNIFIED;
    acc_in.exec_profile = STORM_SATURN_EXEC_ACCURACY_SW_JIT;
    acc_in.internal_resolution = 1;
    acc_in.has_jp_bios = true;
    auto acc_plan = storm::plan_core_fallback(acc_in);
    CHECK(acc_plan.core_chain.size() >= 2);
    CHECK(acc_plan.core_chain[0] == STORM_SATURN_CORE_BEETLE);
    CHECK(acc_plan.core_chain[1] == STORM_SATURN_CORE_EMIR);

    storm::DiscPlanInput hle_in{};
    hle_in.requested_core_id = STORM_SATURN_CORE_UNIFIED;
    hle_in.internal_resolution = 2;
    auto hle_plan = storm::plan_core_fallback(hle_in);
    CHECK(!hle_plan.core_chain.empty());
    CHECK(hle_plan.core_chain[0] == STORM_SATURN_CORE_KRONOS ||
          hle_plan.core_chain[0] == STORM_SATURN_CORE_YABASANSHIRO);
    std::printf("[OK] W^X Allocator & Unified Fallback Planner verified\n");

    // 3. Probe all 5 Win64 cores + Unified
    const char* cores_dir = "F:\\STORM SATURN\\third_party\\cores\\win64";
    for (int id = 0; id <= 4; ++id) {
        int avail = storm_saturn_is_core_available(cores_dir, id);
        CHECK(avail == 1);
        char name[64]{};
        char cver[64]{};
        int hw = -1;
        int rc = storm_saturn_get_core_info(cores_dir, id, name, sizeof(name), cver, sizeof(cver), &hw);
        CHECK(rc == STORM_OK);
        CHECK(name[0] != '\0');
        CHECK(cver[0] != '\0');
        CHECK(cver[0] != 'v' && cver[0] != 'V');
        std::printf("[OK] Core %d: %s (%s) hw=%d\n", id, name, cver, hw);
    }
    CHECK(storm_saturn_is_core_available(cores_dir, STORM_SATURN_CORE_UNIFIED) == 1);

    // 4. BIOS inspection & Region Integrity (never copy sega_101.bin -> mpr-17933.bin)
    StormSaturnBiosStatus bios{};
    CHECK(storm_saturn_inspect_bios("F:\\STORM SATURN\\nonexistent_bios_dir", &bios) == STORM_OK);
    CHECK(bios.has_jp_bios == 0 && bios.has_us_eu_bios == 0 && bios.has_generic_bios == 0);

    {
        namespace fs = std::filesystem;
        const fs::path tmp_bios_dir = fs::temp_directory_path() / "storm_saturn_bios_isolation_test";
        fs::remove_all(tmp_bios_dir);
        fs::create_directories(tmp_bios_dir);
        std::vector<uint8_t> dummy_jp(512u * 1024u, 0xAAu);
        std::memcpy(dummy_jp.data(), "JAPAN SEGA SATURN", 17);
        {
            std::ofstream ofs(tmp_bios_dir / "sega_101.bin", std::ios::binary);
            ofs.write(reinterpret_cast<const char*>(dummy_jp.data()), static_cast<std::streamsize>(dummy_jp.size()));
        }
        CHECK(storm_saturn_sync_bios_aliases(tmp_bios_dir.string().c_str()) >= 0);
        CHECK(fs::exists(tmp_bios_dir / "sega_101.bin"));
        CHECK(!fs::exists(tmp_bios_dir / "mpr-17933.bin"));
        fs::remove_all(tmp_bios_dir);
    }
    std::printf("[OK] BIOS inspection & region isolation check\n");

    // 5. Hardcore Gatekeeper checks
    CHECK(storm_saturn_get_hardcore_mode(ctx) == 0);
    CHECK(storm_saturn_set_hardcore_mode(ctx, 1) == STORM_OK);
    CHECK(storm_saturn_get_hardcore_mode(ctx) == 1);
    CHECK(storm_saturn_load_state_file(ctx, "dummy.state") == STORM_ERR_HARDCORE_BLOCKED);
    CHECK(storm_saturn_rewind_step(ctx) == STORM_ERR_HARDCORE_BLOCKED);
    CHECK(storm_saturn_cheat_add(ctx, "Test", "16000000 0001", 1) == STORM_ERR_HARDCORE_BLOCKED);
    uint8_t dummy_byte = 1;
    CHECK(storm_saturn_write_memory(ctx, STORM_MEM_WORK_RAM_HIGH, 0, &dummy_byte, 1) == STORM_ERR_HARDCORE_BLOCKED);
    CHECK(storm_saturn_set_compiler_options(ctx, 1, STORM_PERF_PERFORMANCE, 150) == STORM_ERR_HARDCORE_BLOCKED);
    CHECK(storm_saturn_set_compiler_config(ctx, STORM_COMPILER_EXTREME_OVERCLOCK, 64, 150, 1, 1, 0, 1, 0) == STORM_ERR_HARDCORE_BLOCKED);
    CHECK(storm_saturn_set_compiler_options(ctx, 1, STORM_PERF_PERFORMANCE, 100) == STORM_OK);
    CHECK(storm_saturn_set_hardcore_mode(ctx, 0) == STORM_OK);
    CHECK(storm_saturn_get_hardcore_mode(ctx) == 0);
    std::printf("[OK] Hardcore Gatekeeper verified (STORM_ERR_HARDCORE_BLOCKED = -10)\n");

    // 6. RetroAchievements request builders
    char url[512]{};
    char post[512]{};
    CHECK(storm_saturn_ra_build_login_request("user", "pass", nullptr, url, sizeof(url), post, sizeof(post)) == 0);
    CHECK(std::strstr(url, "retroachievements.org") != nullptr);
    CHECK(std::strstr(post, "r=login2") != nullptr);

    CHECK(storm_saturn_ra_build_start_session_request("user", "tok", 1234, "0123456789abcdef0123456789abcdef", 1,
                                                      url, sizeof(url), post, sizeof(post)) == 0);
    CHECK(std::strstr(post, "r=startsession") != nullptr);

    CHECK(storm_saturn_ra_build_award_request("user", "tok", 555, 1, "0123456789abcdef0123456789abcdef",
                                              url, sizeof(url), post, sizeof(post)) == 0);
    CHECK(std::strstr(post, "r=awardachievement") != nullptr);

    CHECK(storm_saturn_ra_build_lboard_request("user", "tok", 777, 9999, "0123456789abcdef0123456789abcdef",
                                               url, sizeof(url), post, sizeof(post)) == 0);
    CHECK(std::strstr(post, "r=submitlbentry") != nullptr);

    CHECK(storm_saturn_ra_build_ping_request("user", "tok", 1234, "Playing Nights", "0123456789abcdef0123456789abcdef", 1,
                                             url, sizeof(url), post, sizeof(post)) == 0);
    CHECK(std::strstr(post, "r=ping") != nullptr);
    std::printf("[OK] RetroAchievements request builders\n");

    // 6b. Batch frame runner & front-frame lock guards
    CHECK(storm_saturn_run_frames(nullptr, 1, 0) == STORM_ERR_INVALID_ARG);
    CHECK(storm_saturn_run_frames(ctx, 4, 1) == STORM_ERR_ROM_LOAD);
    const uint32_t* front_rgba = nullptr;
    int front_w = 0, front_h = 0;
    float front_fps = 0.0f, front_aspect = 0.0f;
    CHECK(storm_saturn_acquire_front_frame(nullptr, &front_rgba, &front_w, &front_h, &front_fps, &front_aspect) == STORM_ERR_INVALID_ARG);
    CHECK(storm_saturn_acquire_front_frame(ctx, nullptr, &front_w, &front_h, &front_fps, &front_aspect) == STORM_ERR_INVALID_ARG);
    CHECK(storm_saturn_acquire_front_frame(ctx, &front_rgba, &front_w, &front_h, &front_fps, &front_aspect) == STORM_ERR_GENERIC);
    CHECK(front_rgba == nullptr);
    CHECK(storm_saturn_get_video_info(ctx, &front_w, &front_h, &front_fps, &front_aspect) == STORM_OK);
    storm_saturn_release_front_frame(nullptr);
    std::printf("[OK] Batch run_frames & acquire_front_frame contracts\n");

    // 7. Clean destroy
    storm_saturn_destroy(ctx);
    std::printf("[PASS] All STORM SATURN core smoke tests passed!\n");
    return 0;
}
