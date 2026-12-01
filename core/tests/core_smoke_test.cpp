#include "storm_saturn_core.h"

#include <cassert>
#include <cstdio>
#include <cstring>
#include <string>

#define CHECK(cond)                                                                      \
    do {                                                                                 \
        if (!(cond)) {                                                                   \
            std::fprintf(stderr, "FAIL [%s:%d]: %s\n", __FILE__, __LINE__, #cond);       \
            return 1;                                                                    \
        }                                                                                \
    } while (0)

int main() {
    // 1. Version check (must be "1.6.0", strictly no 'v' prefix)
    const char* ver = storm_saturn_version();
    CHECK(ver != nullptr);
    CHECK(ver[0] != 'v' && ver[0] != 'V');
    CHECK(std::strcmp(ver, "1.6.0") == 0);
    std::printf("[OK] Version: %s\n", ver);

    // 2. Context lifecycle & default config roundtrip
    StormSaturnContext* ctx = storm_saturn_create();
    CHECK(ctx != nullptr);

    StormSaturnConfig cfg{};
    storm_saturn_get_default_config(&cfg);
    CHECK(cfg.core_id == STORM_SATURN_CORE_EMIR);
    CHECK(cfg.resolution_scale == 1);
    CHECK(cfg.rewind_buffer_mb == 64);
    CHECK(cfg.rewind_interval == 4);

    cfg.resolution_scale = 2;
    cfg.depth_3d_mode = STORM_3D_MODE_REVERSE_INTERLACED;
    cfg.depth_3d_strength = 60;
    std::snprintf(cfg.cores_dir, sizeof(cfg.cores_dir), "%s", "F:\\STORM SATURN\\third_party\\cores\\win64");
    CHECK(storm_saturn_set_config(ctx, &cfg) == STORM_OK);
    CHECK(storm_saturn_set_compiler_options(ctx, 1, STORM_PERF_PERFORMANCE, 125) == STORM_OK);
    std::printf("[OK] Context create, 3D Reverse Interlaced & STORM Compiler roundtrip\n");

    // 3. Probe all 5 Win64 cores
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

    // 4. BIOS inspection (clean non-crash on nonexistent dir)
    StormSaturnBiosStatus bios{};
    CHECK(storm_saturn_inspect_bios("F:\\STORM SATURN\\nonexistent_bios_dir", &bios) == STORM_OK);
    CHECK(bios.has_jp_bios == 0 && bios.has_us_eu_bios == 0 && bios.has_generic_bios == 0);
    std::printf("[OK] BIOS inspection check\n");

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

    // 7. Clean destroy
    storm_saturn_destroy(ctx);
    std::printf("[PASS] All STORM SATURN core smoke tests passed!\n");
    return 0;
}
