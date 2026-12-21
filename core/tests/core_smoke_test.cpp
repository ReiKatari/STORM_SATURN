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


// ==================== Step B2 SIMD + TripleBuffer + Netplay Suite ====================
#include "storm_netplay_transport.hpp"
#include <atomic>
#include <chrono>
#include <thread>

namespace {

struct B2RelayCapture {
    std::string room_code;
    uint32_t frame = 0;
    uint16_t channel = 0;
    uint8_t player_slot = 0;
    uint8_t flags = 0;
    std::vector<uint8_t> payload;
    int calls = 0;
};

static int b2_relay_cb(const char* room_code, uint32_t frame, uint16_t channel,
                       uint8_t player_slot, uint8_t flags,
                       const uint8_t* payload, uint16_t payload_len, void* user_data) {
    auto* cap = static_cast<B2RelayCapture*>(user_data);
    if (!cap) return 0;
    cap->room_code = room_code ? room_code : "";
    cap->frame = frame;
    cap->channel = channel;
    cap->player_slot = player_slot;
    cap->flags = flags;
    cap->payload.assign(payload ? payload : nullptr, payload ? (payload + payload_len) : nullptr);
    ++cap->calls;
    return 1;
}

static bool test_b2_optimizations_and_netplay() {
    // 1. SIMD (AVX2 / ARM64 NEON / SSE2) vs Scalar bit-exact parity + throughput
    int hw_simd = 0;
    const char* simd_name = storm_saturn_b2_detect_simd(&hw_simd);
    const int sw = 643;
    const int sh = 479;
    const int px_count = sw * sh;
    std::vector<uint32_t> src(static_cast<size_t>(px_count));
    for (int i = 0; i < px_count; ++i) {
        const uint32_t v = static_cast<uint32_t>(i) * 2654435761u;
        src[static_cast<size_t>(i)] = (v & 0x00FFFFFFu) | ((static_cast<uint32_t>((i * 17) & 0xFF)) << 24);
    }

    std::vector<uint32_t> dst_simd(static_cast<size_t>(px_count), 0);
    std::vector<uint32_t> dst_scalar(static_cast<size_t>(px_count), 0);
    storm_saturn_b2_swizzle_rgba_to_bgra(src.data(), dst_simd.data(), px_count, 1);
    storm_saturn_b2_swizzle_rgba_to_bgra(src.data(), dst_scalar.data(), px_count, 0);
    if (std::memcmp(dst_simd.data(), dst_scalar.data(), static_cast<size_t>(px_count) * sizeof(uint32_t)) != 0) {
        std::printf("[FAIL] B2 SIMD swizzle bit-exact parity mismatch\n");
        return false;
    }

    // 2x & 4x Nearest scale bit-exact parity
    std::vector<uint32_t> up2_simd(static_cast<size_t>(sw * 2) * (sh * 2), 0);
    std::vector<uint32_t> up2_scalar(static_cast<size_t>(sw * 2) * (sh * 2), 0);
    storm_saturn_b2_upscale_nearest(src.data(), sw, sh, 2, up2_simd.data(), sw * 2, 1);
    storm_saturn_b2_upscale_nearest(src.data(), sw, sh, 2, up2_scalar.data(), sw * 2, 0);
    if (std::memcmp(up2_simd.data(), up2_scalar.data(), up2_simd.size() * sizeof(uint32_t)) != 0) {
        std::printf("[FAIL] B2 SIMD 2x upscale bit-exact parity mismatch\n");
        return false;
    }

    std::vector<uint32_t> up4_simd(static_cast<size_t>(sw * 4) * (sh * 4), 0);
    std::vector<uint32_t> up4_scalar(static_cast<size_t>(sw * 4) * (sh * 4), 0);
    storm_saturn_b2_upscale_nearest(src.data(), sw, sh, 4, up4_simd.data(), sw * 4, 1);
    storm_saturn_b2_upscale_nearest(src.data(), sw, sh, 4, up4_scalar.data(), sw * 4, 0);
    if (std::memcmp(up4_simd.data(), up4_scalar.data(), up4_simd.size() * sizeof(uint32_t)) != 0) {
        std::printf("[FAIL] B2 SIMD 4x upscale bit-exact parity mismatch\n");
        return false;
    }

    auto t0 = std::chrono::steady_clock::now();
    for (int it = 0; it < 40; ++it) {
        storm_saturn_b2_swizzle_rgba_to_bgra(src.data(), dst_simd.data(), px_count, 1);
    }
    auto t1 = std::chrono::steady_clock::now();
    for (int it = 0; it < 40; ++it) {
        storm_saturn_b2_swizzle_rgba_to_bgra(src.data(), dst_scalar.data(), px_count, 0);
    }
    auto t2 = std::chrono::steady_clock::now();
    const double simd_ms = std::chrono::duration<double, std::milli>(t1 - t0).count();
    const double scal_ms = std::chrono::duration<double, std::milli>(t2 - t1).count();
    std::printf("[PASS] B2 SIMD (%s, hw=%d): 40x %dx%d swizzle simd=%.2fms scalar=%.2fms, 2x/4x bit-exact\n",
                simd_name ? simd_name : "?", hw_simd, sw, sh, simd_ms, scal_ms);

    // 2. StormTripleBuffer lock-free producer/consumer integrity
    struct TestFrame {
        uint32_t seq = 0;
        uint32_t data[64]{};
    };
    storm::StormTripleBuffer<TestFrame> tb;
    tb.reset();
    TestFrame* out_ptr = nullptr;
    if (tb.try_acquire_read(&out_ptr)) {
        std::printf("[FAIL] B2 StormTripleBuffer: expected empty after reset\n");
        return false;
    }
    std::atomic<bool> prod_done{false};
    std::atomic<bool> tb_ok{true};
    std::thread producer([&]() {
        for (uint32_t s = 1; s <= 4000; ++s) {
            TestFrame& wslot = tb.begin_write();
            wslot.seq = s;
            for (int k = 0; k < 64; ++k) wslot.data[k] = s ^ static_cast<uint32_t>(k * 131);
            tb.publish_write();
        }
        prod_done.store(true, std::memory_order_release);
    });
    uint32_t last_seq = 0;
    uint32_t reads = 0;
    while (!prod_done.load(std::memory_order_acquire) || tb.try_acquire_read(&out_ptr)) {
        TestFrame* f = nullptr;
        if (tb.try_acquire_read(&f)) {
            if (!f || f->seq <= last_seq) {
                tb_ok.store(false, std::memory_order_release);
                break;
            }
            for (int k = 0; k < 64; ++k) {
                if (f->data[k] != (f->seq ^ static_cast<uint32_t>(k * 131))) {
                    tb_ok.store(false, std::memory_order_release);
                    break;
                }
            }
            last_seq = f->seq;
            ++reads;
        } else {
            std::this_thread::yield();
        }
    }
    producer.join();
    if (!tb_ok.load() || last_seq == 0 || reads == 0) {
        std::printf("[FAIL] B2 StormTripleBuffer integrity failed (last_seq=%u, reads=%u)\n", last_seq, reads);
        return false;
    }
    std::printf("[PASS] B2 StormTripleBuffer: 4000 frames published, %u torn-free reads (last_seq=%u)\n", reads, last_seq);

    // 3. StormNetplayTransport 3-mode + Local-over-Internet C API tests
    StormSaturnContext* host = storm_saturn_create();
    StormSaturnContext* cli = storm_saturn_create();
    if (!host || !cli) {
        if (host) storm_saturn_destroy(host);
        if (cli) storm_saturn_destroy(cli);
        std::printf("[FAIL] B2 Netplay context creation failed\n");
        return false;
    }

    // 3a. Local loopback
    if (storm_saturn_netplay_start_local(host, "B2 Loopback") != 0) {
        std::printf("[FAIL] B2 Netplay local start failed\n");
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    StormNetplayStatus st{};
    if (storm_saturn_netplay_get_status(host, &st) != 0 || st.mode != STORM_NETPLAY_MODE_LOCAL || !st.connected) {
        std::printf("[FAIL] B2 Netplay local status invalid\n");
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    storm_saturn_netplay_send_input(host, 42u, 0u, 0x00A5u);
    uint32_t rf = 0, rm = 0;
    uint8_t rs = 0;
    if (storm_saturn_netplay_poll_input(host, &rf, &rs, &rm) != 1 || rf != 42u || rs != 0u || rm != 0x00A5u) {
        std::printf("[FAIL] B2 Netplay local loopback input mismatch\n");
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    storm_saturn_netplay_stop(host);

    // 3b. Real TCP LAN host <-> client on 127.0.0.1
    const uint16_t tcp_port = 54386;
    if (storm_saturn_netplay_start_lan_host(host, "B2 LAN Game", "TestRoom", tcp_port) != 0) {
        std::printf("[FAIL] B2 Netplay LAN host start failed on port %u\n", tcp_port);
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    if (storm_saturn_netplay_start_lan_client(cli, "127.0.0.1", tcp_port) != 0) {
        std::printf("[FAIL] B2 Netplay LAN client connect failed on port %u\n", tcp_port);
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    bool lan_connected = false;
    for (int w = 0; w < 100; ++w) {
        storm_saturn_netplay_get_status(host, &st);
        if (st.connected && st.player_count >= 2) { lan_connected = true; break; }
        std::this_thread::sleep_for(std::chrono::milliseconds(10));
    }
    if (!lan_connected) {
        std::printf("[FAIL] B2 Netplay LAN host did not observe client connection\n");
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    storm_saturn_netplay_send_input(host, 100u, 0u, 0x1234u);
    storm_saturn_netplay_send_input(cli, 101u, 1u, 0x5678u);
    bool got_cli_rx = false, got_host_rx = false;
    for (int w = 0; w < 100 && (!got_cli_rx || !got_host_rx); ++w) {
        if (!got_cli_rx && storm_saturn_netplay_poll_input(cli, &rf, &rs, &rm) == 1) {
            if (rf == 100u && rs == 0u && rm == 0x1234u) got_cli_rx = true;
        }
        if (!got_host_rx && storm_saturn_netplay_poll_input(host, &rf, &rs, &rm) == 1) {
            if (rf == 101u && rs == 1u && rm == 0x5678u) got_host_rx = true;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }
    storm_saturn_netplay_stop(cli);
    storm_saturn_netplay_stop(host);
    if (!got_cli_rx || !got_host_rx) {
        std::printf("[FAIL] B2 Netplay LAN TCP exchange failed (cli_rx=%d host_rx=%d)\n", got_cli_rx ? 1 : 0, got_host_rx ? 1 : 0);
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }

    // 3c. Local-over-Internet relay callback + push_relay_packet roundtrip
    B2RelayCapture cap{};
    if (storm_saturn_netplay_start_internet(host, STORM_NETPLAY_MODE_LOCAL_NET_HOST, "STORM99", 0, "B2 Tunnel", b2_relay_cb, &cap) != 0 ||
        storm_saturn_netplay_start_internet(cli, STORM_NETPLAY_MODE_LOCAL_NET_CLIENT, "STORM99", 1, "B2 Tunnel", nullptr, nullptr) != 0) {
        std::printf("[FAIL] B2 Netplay Internet/Local-over-Internet start failed\n");
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    storm_saturn_netplay_set_relay_info(host, 2, 18);
    storm_saturn_netplay_send_input(host, 777u, 0u, 0xCAFEu);
    if (cap.calls != 1 || cap.room_code != "STORM99" || cap.frame != 777u || cap.payload.size() != 4) {
        std::printf("[FAIL] B2 Netplay relay callback capture invalid\n");
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    storm_saturn_netplay_push_relay_packet(cli, cap.frame, cap.channel, cap.player_slot, cap.flags,
                                     cap.payload.data(), static_cast<uint16_t>(cap.payload.size()));
    if (storm_saturn_netplay_poll_input(cli, &rf, &rs, &rm) != 1 || rf != 777u || rs != 0u || rm != 0xCAFEu) {
        std::printf("[FAIL] B2 Netplay relay push/poll roundtrip failed\n");
        storm_saturn_destroy(host); storm_saturn_destroy(cli);
        return false;
    }
    storm_saturn_netplay_stop(cli);
    storm_saturn_netplay_stop(host);
    storm_saturn_destroy(cli);
    storm_saturn_destroy(host);
    std::printf("[PASS] B2 Netplay (Local loopback + TCP LAN 127.0.0.1:%u + Local-over-Internet relay)\n", tcp_port);
    return true;
}

} // namespace

int main() {
    // 1. Version check (must match STORM_SATURN_VERSION_STRING, strictly no 'v' prefix)
    const char* ver = storm_saturn_version();
    CHECK(ver != nullptr);
    CHECK(ver[0] != 'v' && ver[0] != 'V');
    CHECK(std::strcmp(ver, STORM_SATURN_VERSION_STRING) == 0);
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
    if (!test_b2_optimizations_and_netplay()) return 1;
    std::printf("[PASS] All STORM SATURN core smoke tests passed!\n");
    return 0;
}
