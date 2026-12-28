#include "storm_saturn_core.h"
#include "storm_compiler.h"
#include "storm_internal.hpp"
#include "storm_perf_policy.hpp"
#include "storm_hle_bios.hpp"
#include "storm_sh2_jit_a64.hpp"
#include "storm_vdp_hw_renderer.hpp"
#include "storm_stv_arcade.hpp"
#include "../jni/storm_postprocess.hpp"

#include <ymir/db/game_db.hpp>
#include <ymir/hw/cart/cart.hpp>
#include <ymir/hw/smpc/peripheral/peripheral_state_common.hpp>
#include <ymir/hw/smpc/smpc_defs.hpp>
#include <ymir/media/loader/loader.hpp>
#include <ymir/savestate/savestate.hpp>
#include <ymir/sys/saturn.hpp>
#include <ymir/util/callback.hpp>

#include <zstd.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <cctype>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <exception>
#include <filesystem>
#include <mutex>
#include <string>
#include <thread>
#include <type_traits>
#include <vector>

#ifdef __ANDROID__
#include <android/log.h>
#endif

namespace storm {

#ifdef ANDROID
bool vk_configure_driver(int mode, const std::string& driver_path,
                         const std::string& hook_dir, const std::string& tmp_dir);
#endif

struct YmirRuntime {
    std::unique_ptr<ymir::Saturn> saturn;
    storm::jit::Sh2JitEngine msh2_jit;
    storm::jit::Sh2JitEngine ssh2_jit;
    storm::vdp::StormHybridVDPRenderer* vdp_hw = nullptr; // owned by saturn->VDP
    std::mutex audio_chunk_mu;
    std::vector<int16_t> audio_chunk;
    std::vector<uint8_t> cart_backup_bytes;
    std::string ext_bup_path;
    std::string smpc_persist_path;
    std::unique_ptr<storm::stv::StvArcadeMachine> stv;
    bool stv_active = false;
    uint32_t frame_counter = 0;
};

namespace {

std::array<std::atomic<uint32_t>, 2> g_live_keys{};
std::array<std::atomic<uint64_t>, 2> g_live_analog{};

inline uint64_t pack_analog(int16_t lx, int16_t ly, uint16_t lt, uint16_t rt) {
    return (static_cast<uint64_t>(static_cast<uint16_t>(lx))) |
           (static_cast<uint64_t>(static_cast<uint16_t>(ly)) << 16u) |
           (static_cast<uint64_t>(lt) << 32u) |
           (static_cast<uint64_t>(rt) << 48u);
}

inline void unpack_analog(uint64_t packed, int16_t& lx, int16_t& ly, uint16_t& lt, uint16_t& rt) {
    lx = static_cast<int16_t>(static_cast<uint16_t>(packed & 0xFFFFu));
    ly = static_cast<int16_t>(static_cast<uint16_t>((packed >> 16u) & 0xFFFFu));
    lt = static_cast<uint16_t>((packed >> 32u) & 0xFFFFu);
    rt = static_cast<uint16_t>((packed >> 48u) & 0xFFFFu);
}

// Compile-time checks proving all Ymir SaveState sub-structs (except SCU/SMPC vectors) are POD
static_assert(std::is_trivially_copyable_v<ymir::savestate::SchedulerSaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::SystemSaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::SH2SaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::VDPSaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::SCSPSaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::CDInterfaceSaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::CDBlockSaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::SH1SaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::YGRSaveState>);
static_assert(std::is_trivially_copyable_v<ymir::savestate::CDDriveSaveState>);

template <typename T>
inline void append_pod(std::vector<uint8_t>& out, const T& val) {
    static_assert(std::is_trivially_copyable_v<T>);
    const auto* p = reinterpret_cast<const uint8_t*>(&val);
    out.insert(out.end(), p, p + sizeof(T));
}

inline void append_vec(std::vector<uint8_t>& out, const std::vector<uint8_t>& v) {
    const uint32_t sz = static_cast<uint32_t>(v.size());
    append_pod(out, sz);
    if (sz > 0) out.insert(out.end(), v.begin(), v.end());
}

template <typename T>
inline bool read_pod(const uint8_t* src, size_t len, size_t& pos, T& val) {
    static_assert(std::is_trivially_copyable_v<T>);
    if (pos + sizeof(T) > len) return false;
    std::memcpy(&val, src + pos, sizeof(T));
    pos += sizeof(T);
    return true;
}

inline bool read_vec(const uint8_t* src, size_t len, size_t& pos, std::vector<uint8_t>& v, size_t max_sz) {
    uint32_t sz = 0;
    if (!read_pod(src, len, pos, sz) || sz > max_sz || pos + sz > len) return false;
    v.resize(sz);
    if (sz > 0) {
        std::memcpy(v.data(), src + pos, sz);
        pos += sz;
    }
    return true;
}

constexpr uint32_t kStormStateMagic = 0x32524D59u; // "YMR2"
constexpr uint32_t kStormStateVersion = 200u;

bool serialize_saturn_state_raw(const ymir::Saturn& s, std::vector<uint8_t>& raw) {
    auto state = std::make_unique<ymir::savestate::SaveState>();
    s.SaveState(*state);

    raw.clear();
    if (raw.capacity() < 3500u * 1024u) {
        raw.reserve(3500u * 1024u);
    }

    append_pod(raw, kStormStateMagic);
    append_pod(raw, kStormStateVersion);
    append_pod(raw, state->scheduler);
    append_pod(raw, state->system);
    append_pod(raw, state->msh2);
    append_pod(raw, state->ssh2);
    append_pod(raw, state->vdp);
    append_pod(raw, state->scsp);
    append_pod(raw, state->cdif);
    append_pod(raw, state->discHash);
    append_pod(raw, state->msh2SpilloverCycles);
    append_pod(raw, state->ssh2SpilloverCycles);
    append_pod(raw, state->sh1SpilloverCycles);
    append_pod(raw, state->sh1FracCycles);

    const uint8_t lle = state->cdblockLLE ? 1u : 0u;
    append_pod(raw, lle);
    if (state->cdblockLLE) {
        append_pod(raw, state->sh1);
        append_pod(raw, state->ygr);
        append_pod(raw, state->cddrive);
        append_pod(raw, state->cdblockDRAM);
    } else {
        append_pod(raw, state->cdblock);
    }

    // SCU fields + vector
    append_pod(raw, state->scu.dma);
    append_pod(raw, state->scu.dsp);
    append_pod(raw, state->scu.cartType);
    append_pod(raw, state->scu.intrMask);
    append_pod(raw, state->scu.intrStatus);
    append_pod(raw, state->scu.abusIntrsPendingAck);
    append_pod(raw, state->scu.pendingIntrLevel);
    append_pod(raw, state->scu.pendingIntrIndex);
    append_pod(raw, state->scu.timer0Counter);
    append_pod(raw, state->scu.timer0Compare);
    append_pod(raw, state->scu.timer1Reload);
    append_pod(raw, state->scu.timer1Mode);
    append_pod(raw, state->scu.timerEnable);
    append_pod(raw, state->scu.wramSizeSelect);
    append_vec(raw, state->scu.cartData);

    // SMPC fields + intback report vector
    append_pod(raw, state->smpc.IREG);
    append_pod(raw, state->smpc.OREG);
    append_pod(raw, state->smpc.COMREG);
    append_pod(raw, state->smpc.SR);
    append_pod(raw, state->smpc.SF);
    append_pod(raw, state->smpc.PDR1);
    append_pod(raw, state->smpc.PDR2);
    append_pod(raw, state->smpc.DDR1);
    append_pod(raw, state->smpc.DDR2);
    append_pod(raw, state->smpc.IOSEL);
    append_pod(raw, state->smpc.EXLE);
    append_pod(raw, state->smpc.intback.getPeripheralData);
    append_pod(raw, state->smpc.intback.optimize);
    append_pod(raw, state->smpc.intback.port1mode);
    append_pod(raw, state->smpc.intback.port2mode);
    append_pod(raw, state->smpc.intback.reportOffset);
    append_pod(raw, state->smpc.intback.inProgress);
    append_vec(raw, state->smpc.intback.report);
    append_pod(raw, state->smpc.busValue);
    append_pod(raw, state->smpc.resetDisable);
    append_pod(raw, state->smpc.commandEventState);
    append_pod(raw, state->smpc.rtcTimestamp);
    append_pod(raw, state->smpc.rtcSysClockCount);
    return true;
}

bool serialize_saturn_state(const ymir::Saturn& s, std::vector<uint8_t>& out_zstd) {
    std::vector<uint8_t> raw;
    if (!serialize_saturn_state_raw(s, raw)) return false;
    const uint64_t raw_size_u64 = raw.size();
    const size_t max_z = ZSTD_compressBound(raw.size());
    out_zstd.resize(sizeof(uint64_t) + max_z);
    std::memcpy(out_zstd.data(), &raw_size_u64, sizeof(uint64_t));
    const size_t csz = ZSTD_compress(out_zstd.data() + sizeof(uint64_t), max_z, raw.data(), raw.size(), 3);
    if (ZSTD_isError(csz)) return false;
    out_zstd.resize(sizeof(uint64_t) + csz);
    return true;
}

bool deserialize_saturn_state_raw(ymir::Saturn& s, const uint8_t* raw, size_t dsz) {
    if (!raw || dsz < 8u) return false;
    size_t pos = 0;
    uint32_t magic = 0, ver = 0;
    if (!read_pod(raw, dsz, pos, magic) || !read_pod(raw, dsz, pos, ver)) return false;
    if (magic != kStormStateMagic || ver != kStormStateVersion) return false;

    auto state = std::make_unique<ymir::savestate::SaveState>();
    if (!read_pod(raw, dsz, pos, state->scheduler) ||
        !read_pod(raw, dsz, pos, state->system) ||
        !read_pod(raw, dsz, pos, state->msh2) ||
        !read_pod(raw, dsz, pos, state->ssh2) ||
        !read_pod(raw, dsz, pos, state->vdp) ||
        !read_pod(raw, dsz, pos, state->scsp) ||
        !read_pod(raw, dsz, pos, state->cdif) ||
        !read_pod(raw, dsz, pos, state->discHash) ||
        !read_pod(raw, dsz, pos, state->msh2SpilloverCycles) ||
        !read_pod(raw, dsz, pos, state->ssh2SpilloverCycles) ||
        !read_pod(raw, dsz, pos, state->sh1SpilloverCycles) ||
        !read_pod(raw, dsz, pos, state->sh1FracCycles)) {
        return false;
    }

    uint8_t lle = 0;
    if (!read_pod(raw, dsz, pos, lle)) return false;
    state->cdblockLLE = (lle != 0);
    if (state->cdblockLLE) {
        if (!read_pod(raw, dsz, pos, state->sh1) ||
            !read_pod(raw, dsz, pos, state->ygr) ||
            !read_pod(raw, dsz, pos, state->cddrive) ||
            !read_pod(raw, dsz, pos, state->cdblockDRAM)) {
            return false;
        }
    } else {
        if (!read_pod(raw, dsz, pos, state->cdblock)) return false;
    }

    if (!read_pod(raw, dsz, pos, state->scu.dma) ||
        !read_pod(raw, dsz, pos, state->scu.dsp) ||
        !read_pod(raw, dsz, pos, state->scu.cartType) ||
        !read_pod(raw, dsz, pos, state->scu.intrMask) ||
        !read_pod(raw, dsz, pos, state->scu.intrStatus) ||
        !read_pod(raw, dsz, pos, state->scu.abusIntrsPendingAck) ||
        !read_pod(raw, dsz, pos, state->scu.pendingIntrLevel) ||
        !read_pod(raw, dsz, pos, state->scu.pendingIntrIndex) ||
        !read_pod(raw, dsz, pos, state->scu.timer0Counter) ||
        !read_pod(raw, dsz, pos, state->scu.timer0Compare) ||
        !read_pod(raw, dsz, pos, state->scu.timer1Reload) ||
        !read_pod(raw, dsz, pos, state->scu.timer1Mode) ||
        !read_pod(raw, dsz, pos, state->scu.timerEnable) ||
        !read_pod(raw, dsz, pos, state->scu.wramSizeSelect) ||
        !read_vec(raw, dsz, pos, state->scu.cartData, 16u * 1024u * 1024u)) {
        return false;
    }

    if (!read_pod(raw, dsz, pos, state->smpc.IREG) ||
        !read_pod(raw, dsz, pos, state->smpc.OREG) ||
        !read_pod(raw, dsz, pos, state->smpc.COMREG) ||
        !read_pod(raw, dsz, pos, state->smpc.SR) ||
        !read_pod(raw, dsz, pos, state->smpc.SF) ||
        !read_pod(raw, dsz, pos, state->smpc.PDR1) ||
        !read_pod(raw, dsz, pos, state->smpc.PDR2) ||
        !read_pod(raw, dsz, pos, state->smpc.DDR1) ||
        !read_pod(raw, dsz, pos, state->smpc.DDR2) ||
        !read_pod(raw, dsz, pos, state->smpc.IOSEL) ||
        !read_pod(raw, dsz, pos, state->smpc.EXLE) ||
        !read_pod(raw, dsz, pos, state->smpc.intback.getPeripheralData) ||
        !read_pod(raw, dsz, pos, state->smpc.intback.optimize) ||
        !read_pod(raw, dsz, pos, state->smpc.intback.port1mode) ||
        !read_pod(raw, dsz, pos, state->smpc.intback.port2mode) ||
        !read_pod(raw, dsz, pos, state->smpc.intback.reportOffset) ||
        !read_pod(raw, dsz, pos, state->smpc.intback.inProgress) ||
        !read_vec(raw, dsz, pos, state->smpc.intback.report, 65536u) ||
        !read_pod(raw, dsz, pos, state->smpc.busValue) ||
        !read_pod(raw, dsz, pos, state->smpc.resetDisable) ||
        !read_pod(raw, dsz, pos, state->smpc.commandEventState) ||
        !read_pod(raw, dsz, pos, state->smpc.rtcTimestamp) ||
        !read_pod(raw, dsz, pos, state->smpc.rtcSysClockCount)) {
        return false;
    }

    return s.LoadState(*state, true);
}

bool deserialize_saturn_state(ymir::Saturn& s, const uint8_t* src, size_t len) {
    if (!src || len < sizeof(uint64_t) + 8u) return false;
    uint64_t raw_size_u64 = 0;
    std::memcpy(&raw_size_u64, src, sizeof(uint64_t));
    if (raw_size_u64 == 0 || raw_size_u64 > 64u * 1024u * 1024u) return false;

    std::vector<uint8_t> raw(static_cast<size_t>(raw_size_u64));
    const size_t dsz = ZSTD_decompress(raw.data(), raw.size(), src + sizeof(uint64_t), len - sizeof(uint64_t));
    if (ZSTD_isError(dsz) || dsz != raw.size()) return false;
    return deserialize_saturn_state_raw(s, raw.data(), dsz);
}

ymir::peripheral::Button translate_saturn_buttons(uint32_t mask) {
    using B = ymir::peripheral::Button;
    uint16_t pressed = 0u;
    if (mask & STORM_SATURN_KEY_RIGHT) pressed |= static_cast<uint16_t>(B::Right);
    if (mask & STORM_SATURN_KEY_LEFT)  pressed |= static_cast<uint16_t>(B::Left);
    if (mask & STORM_SATURN_KEY_DOWN)  pressed |= static_cast<uint16_t>(B::Down);
    if (mask & STORM_SATURN_KEY_UP)    pressed |= static_cast<uint16_t>(B::Up);
    if (mask & STORM_SATURN_KEY_START) pressed |= static_cast<uint16_t>(B::Start);
    if (mask & STORM_SATURN_KEY_A)     pressed |= static_cast<uint16_t>(B::A);
    if (mask & STORM_SATURN_KEY_B)     pressed |= static_cast<uint16_t>(B::B);
    if (mask & STORM_SATURN_KEY_C)     pressed |= static_cast<uint16_t>(B::C);
    if (mask & STORM_SATURN_KEY_X)     pressed |= static_cast<uint16_t>(B::X);
    if (mask & STORM_SATURN_KEY_Y)     pressed |= static_cast<uint16_t>(B::Y);
    if (mask & STORM_SATURN_KEY_Z)     pressed |= static_cast<uint16_t>(B::Z);
    if (mask & STORM_SATURN_KEY_L)     pressed |= static_cast<uint16_t>(B::L);
    if (mask & STORM_SATURN_KEY_R)     pressed |= static_cast<uint16_t>(B::R);
    return static_cast<B>(static_cast<uint16_t>(B::All) & static_cast<uint16_t>(~pressed));
}

uint8_t axis_s16_to_u8(int16_t v) {
    const int scaled = static_cast<int>(v) + 32768;
    return static_cast<uint8_t>(std::clamp(scaled >> 8, 0, 255));
}

bool is_interleaved_64k_bup(const std::vector<uint8_t>& buf) {
    if (buf.size() < 65536u) return false;
    static const char kMagic[] = "BackUpRam Format";
    for (size_t i = 0; i < 16u; ++i) {
        if (buf[i * 2u + 1u] != static_cast<uint8_t>(kMagic[i])) return false;
    }
    return true;
}

void write_bus_bytes(ymir::Saturn& s, uint32_t addr, const uint8_t* src, size_t len) {
    for (size_t i = 0; i < len; ++i) {
        s.mainBus.Poke<uint8_t>((addr + static_cast<uint32_t>(i)) & 0x07FFFFFFu, src[i]);
    }
}

void apply_cheats_to_saturn(StormSaturnContext* ctx) {
    if (!ctx || !ctx->ymir_rt || !ctx->ymir_rt->saturn || ctx->hardcore_mode) return;
    auto& s = *ctx->ymir_rt->saturn;
    for (const auto& entry : ctx->cheats) {
        if (!entry.enabled) continue;
        bool skip_next = false;
        for (const auto& ln : entry.lines) {
            if (ln.addr == 0) continue;
            if (skip_next) {
                skip_next = false;
                continue;
            }
            const uint32_t a = ln.addr & 0x07FFFFFFu;
            if (ln.format == 1) {
                const uint8_t prefix = static_cast<uint8_t>((ln.addr >> 28u) & 0xFu);
                if (prefix == 0xFu) {
                    // Action Replay Master Code: not a RAM poke
                    continue;
                }
                if (prefix == 0xDu) {
                    // 16-bit equality conditional: execute next line only if Peek16 == val
                    const uint16_t cur = s.mainBus.Peek<uint16_t>(a);
                    if (cur != static_cast<uint16_t>(ln.val & 0xFFFFu)) {
                        skip_next = true;
                    }
                    continue;
                }
                if (prefix == 0xEu) {
                    // 8-bit equality conditional
                    const uint8_t cur = s.mainBus.Peek<uint8_t>(a);
                    if (cur != static_cast<uint8_t>(ln.val & 0xFFu)) {
                        skip_next = true;
                    }
                    continue;
                }
                if (prefix == 0x3u) {
                    s.mainBus.Poke<uint8_t>(a, static_cast<uint8_t>(ln.val & 0xFFu));
                    continue;
                }
            }
            if (ln.val_bytes == 1) {
                s.mainBus.Poke<uint8_t>(a, static_cast<uint8_t>(ln.val & 0xFFu));
            } else if (ln.val_bytes == 4) {
                s.mainBus.Poke<uint32_t>(a, ln.val);
            } else {
                s.mainBus.Poke<uint16_t>(a, static_cast<uint16_t>(ln.val & 0xFFFFu));
            }
        }
    }
}

bool get_region_snapshot_ymir(const StormSaturnContext* ctx, int region, std::vector<uint8_t>& out) {
    out.clear();
    if (!ctx || !ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return false;
    const auto& s = *ctx->ymir_rt->saturn;
    if (region == STORM_MEM_WORK_RAM_HIGH) {
        out.assign(s.mem.WRAMHigh.begin(), s.mem.WRAMHigh.end());
        return true;
    }
    if (region == STORM_MEM_WORK_RAM_LOW) {
        out.assign(s.mem.WRAMLow.begin(), s.mem.WRAMLow.end());
        return true;
    }
    if (region == STORM_MEM_ALL_WORK_RAM) {
        out.reserve(s.mem.WRAMLow.size() + s.mem.WRAMHigh.size());
        out.insert(out.end(), s.mem.WRAMLow.begin(), s.mem.WRAMLow.end());
        out.insert(out.end(), s.mem.WRAMHigh.begin(), s.mem.WRAMHigh.end());
        return true;
    }
    if (region == STORM_MEM_BACKUP_RAM) {
        out = const_cast<ymir::sys::SystemMemory&>(s.mem).GetInternalBackupRAM().ReadAll();
        return !out.empty();
    }
    return false;
}

static void on_pad_report(ymir::peripheral::PeripheralReport& rep, void* user) {
    const int port = static_cast<int>(reinterpret_cast<intptr_t>(user));
    const uint32_t mask = g_live_keys[port].load(std::memory_order_relaxed);
    const auto btns = translate_saturn_buttons(mask);
    if (rep.type == ymir::peripheral::PeripheralType::AnalogPad) {
        int16_t lx = 0, ly = 0;
        uint16_t lt = 0, rt = 0;
        unpack_analog(g_live_analog[port].load(std::memory_order_relaxed), lx, ly, lt, rt);
        rep.report.analogPad.buttons = btns;
        rep.report.analogPad.analog = true;
        rep.report.analogPad.x = axis_s16_to_u8(lx);
        rep.report.analogPad.y = axis_s16_to_u8(ly);
        // Full 0..255 travel for both 0..32767 physical gamepad triggers and 0xFFFF digital touch L/R (SAT-052)
        int l_scaled = (lt >= 32767u) ? 255 : static_cast<int>((static_cast<uint32_t>(lt) * 255u + 16383u) / 32767u);
        int r_scaled = (rt >= 32767u) ? 255 : static_cast<int>((static_cast<uint32_t>(rt) * 255u + 16383u) / 32767u);
        if (l_scaled == 0 && (mask & STORM_SATURN_KEY_L)) l_scaled = 255;
        if (r_scaled == 0 && (mask & STORM_SATURN_KEY_R)) r_scaled = 255;
        rep.report.analogPad.l = static_cast<uint8_t>(std::clamp(l_scaled, 0, 255));
        rep.report.analogPad.r = static_cast<uint8_t>(std::clamp(r_scaled, 0, 255));
    } else if (rep.type == ymir::peripheral::PeripheralType::ControlPad) {
        rep.report.controlPad.buttons = btns;
    }
}

void configure_controllers(StormSaturnContext* ctx) {
    if (!ctx || !ctx->ymir_rt || !ctx->ymir_rt->saturn) return;
    auto& s = *ctx->ymir_rt->saturn;

    auto attach_port = [&](int port, int pad_type, ymir::peripheral::PeripheralPort& pport) {
        if (pad_type == STORM_SATURN_PAD_ANALOG_3D) {
            pport.ConnectAnalogPad();
        } else {
            pport.ConnectControlPad();
        }
        pport.SetPeripheralReportCallback(
            ymir::peripheral::CBPeripheralReport(reinterpret_cast<void*>(static_cast<intptr_t>(port)), &on_pad_report));
    };

    attach_port(0, ctx->cfg.pad_type_p1, s.SMPC.GetPeripheralPort1());
    attach_port(1, ctx->cfg.pad_type_p2, s.SMPC.GetPeripheralPort2());
}

void install_vdp_and_sync_cfg(StormSaturnContext* ctx) {
    if (!ctx || !ctx->ymir_rt || !ctx->ymir_rt->saturn) return;
    auto& rt = *ctx->ymir_rt;
    auto& s = *rt.saturn;

    if (!rt.vdp_hw) {
        auto out_cb = [ctx](const uint32_t* rgba, int w, int h, float aspect) {
            if (!ctx || !rgba || w <= 0 || h <= 0) return;
            if (!ctx->suppress_video_frame) {
                const size_t cnt = static_cast<size_t>(w) * static_cast<size_t>(h);
                ctx->frame_back_rgba.resize(cnt);
                std::memcpy(ctx->frame_back_rgba.data(), rgba, cnt * sizeof(uint32_t));
                {
                    std::lock_guard<std::mutex> lock(ctx->frame_mu);
                    std::swap(ctx->frame_back_rgba, ctx->frame_front_rgba);
                    ctx->frame_w = w;
                    ctx->frame_h = h;
                    ctx->front_w = w;
                    ctx->front_h = h;
                    ctx->frame_aspect = aspect;
                    ctx->front_aspect = aspect;
                    pp_bump_frame_seq();
                }
            }
        };
        auto custom = std::make_unique<storm::vdp::StormHybridVDPRenderer>(
            s.VDP.StormGetState(), s.VDP.vdp2DebugRenderOptions, s.VDP.vdp2AccessPatternsConfig, out_cb);
        rt.vdp_hw = custom.get();
        s.VDP.StormInstallCustomRenderer(std::move(custom));
    }

    const auto ccfg = get_compiler_state(ctx);
    auto resolve_mode = [&](int32_t raw_mode) -> int32_t {
        if (raw_mode == STORM_COMPILER_AUTO) {
            if (ctx->perf_mode == STORM_PERF_BATTERY) return STORM_COMPILER_BALANCED;
            if (ctx->perf_mode == STORM_PERF_PERFORMANCE) return STORM_COMPILER_PERFORMANCE;
            return STORM_COMPILER_PERFORMANCE;
        }
        return std::clamp(raw_mode, static_cast<int32_t>(STORM_COMPILER_COMPATIBILITY),
                          static_cast<int32_t>(STORM_COMPILER_ULTRA));
    };
    const int32_t eff_mode = resolve_mode(ccfg.compiler_mode);

    storm::vdp::HwRendererConfig hcfg{};
    hcfg.resolution_scale = std::clamp(ctx->cfg.resolution_scale, 1, 8);
    hcfg.widescreen_16_9 = (ctx->cfg.widescreen_16_9 != 0);
    hcfg.transparent_mesh = (ctx->cfg.transparent_mesh != 0);
    hcfg.deinterlace = (ctx->cfg.deinterlace != 0);
    hcfg.threaded_vdp = (ctx->cfg.threaded_vdp != 0) &&
                        (ccfg.threaded_vdp != 0 || eff_mode >= STORM_COMPILER_PERFORMANCE);
    rt.vdp_hw->set_hw_config(hcfg);

    const bool use_sh2_cache = (eff_mode == STORM_COMPILER_ULTRA)
                                   ? false
                                   : (ctx->cfg.sh2_cache_emulation != 0);
    s.EnableSH2CacheEmulation(use_sh2_cache);
    s.SetSH2ClockFactor(::Ratio::FromPercentage(
        static_cast<uint32_t>(std::clamp(ctx->sh2_overclock_pct, 50, 300))));

    uint8_t cd_factor = 2u;
    if (eff_mode >= STORM_COMPILER_PERFORMANCE || ccfg.fast_cd >= 2) {
        cd_factor = 8u;
    } else if (eff_mode == STORM_COMPILER_BALANCED || ccfg.fast_cd == 1) {
        cd_factor = 4u;
    }
    s.configuration.cdblock.readSpeedFactor = cd_factor;
    s.configuration.audio.threadedSCSP =
        (ccfg.threaded_scsp != 0) || (eff_mode >= STORM_COMPILER_PERFORMANCE);

    const bool jit_on = ctx->storm_compiler_enabled && (eff_mode != STORM_COMPILER_COMPATIBILITY);
    uint16_t max_block_insns = 64u;
    switch (eff_mode) {
        case STORM_COMPILER_COMPATIBILITY: max_block_insns = 32u; break;
        case STORM_COMPILER_BALANCED:      max_block_insns = 48u; break;
        case STORM_COMPILER_PERFORMANCE:   max_block_insns = 64u; break;
        case STORM_COMPILER_ULTRA:         max_block_insns = 96u; break;
        default:                           max_block_insns = 64u; break;
    }
    rt.msh2_jit.set_max_block_insns(max_block_insns);
    rt.ssh2_jit.set_max_block_insns(max_block_insns);
    rt.msh2_jit.set_enabled(jit_on);
    rt.ssh2_jit.set_enabled(jit_on);
}

bool load_real_bios_if_available(StormSaturnContext* ctx, ymir::Saturn& s) {
    if (!ctx || !ctx->cfg.system_dir[0]) return false;
    std::vector<std::string> candidates;
    const std::string disc_reg = storm_to_lower(ctx->disc_info.region);
    const bool is_jp_disc = (disc_reg == "j" || disc_reg.find("japan") != std::string::npos);
    if (ctx->cfg.region == STORM_SATURN_REGION_JP || (ctx->cfg.region == STORM_SATURN_REGION_AUTO && is_jp_disc)) {
        candidates.push_back(storm_join_path(ctx->cfg.system_dir, "sega_101.bin"));
        candidates.push_back(storm_join_path(ctx->cfg.system_dir, "saturn_bios.bin"));
        candidates.push_back(storm_join_path(ctx->cfg.system_dir, "mpr-17933.bin"));
    } else {
        candidates.push_back(storm_join_path(ctx->cfg.system_dir, "mpr-17933.bin"));
        candidates.push_back(storm_join_path(ctx->cfg.system_dir, "saturn_bios.bin"));
        candidates.push_back(storm_join_path(ctx->cfg.system_dir, "sega_101.bin"));
    }
    for (const auto& p : candidates) {
        std::vector<uint8_t> bytes;
        if (storm_read_file_bytes(p.c_str(), bytes) && bytes.size() == ymir::sys::kIPLSize) {
            std::array<uint8_t, ymir::sys::kIPLSize> ipl{};
            std::memcpy(ipl.data(), bytes.data(), ymir::sys::kIPLSize);
            s.LoadIPL(ipl);
            return true;
        }
    }
    return false;
}

void write_bytes_to_backup_memory(ymir::bup::IBackupMemory& bup, const std::vector<uint8_t>& buf) {
    const size_t sz = bup.Size();
    if (sz == 0 || buf.empty()) return;
    if (buf.size() == sz * 2u || is_interleaved_64k_bup(buf)) {
        const size_t count = std::min(sz, buf.size() / 2u);
        for (size_t i = 0; i < count; ++i) {
            bup.WriteByte(static_cast<uint32_t>(i * 2u), buf[i * 2u + 1u]);
        }
    } else {
        const size_t count = std::min(sz, buf.size());
        for (size_t i = 0; i < count; ++i) {
            bup.WriteByte(static_cast<uint32_t>(i * 2u), buf[i]);
        }
    }
    (void)bup.List();
    if (!bup.IsHeaderValid()) {
        bup.Format();
    }
}

void save_external_bup_if_present(StormSaturnContext* ctx) {
    if (!ctx || !ctx->ymir_rt || !ctx->ymir_rt->saturn || ctx->ymir_rt->ext_bup_path.empty()) return;
    auto* bup_cart = ctx->ymir_rt->saturn->GetCartridge().As<ymir::cart::CartType::BackupMemory>();
    if (!bup_cart) return;
    const std::vector<uint8_t> packed = bup_cart->GetBackupMemory().ReadAll();
    if (!packed.empty()) {
        storm_write_file_bytes(ctx->ymir_rt->ext_bup_path.c_str(), packed.data(), packed.size());
    }
}

void sync_stv_inputs_from_ctx(StormSaturnContext* ctx) {
    if (!ctx || !ctx->ymir_rt || !ctx->ymir_rt->stv_active || !ctx->ymir_rt->stv) return;
    for (int port = 0; port < 2; ++port) {
        const uint32_t mask = g_live_keys[port].load(std::memory_order_relaxed);
        int16_t lx = 0, ly = 0;
        uint16_t lt = 0, rt = 0;
        unpack_analog(g_live_analog[port].load(std::memory_order_relaxed), lx, ly, lt, rt);
        storm::stv::StvPadInput pad{};
        pad.up    = (mask & STORM_SATURN_KEY_UP) != 0 || (ly < -12000);
        pad.down  = (mask & STORM_SATURN_KEY_DOWN) != 0 || (ly > 12000);
        pad.left  = (mask & STORM_SATURN_KEY_LEFT) != 0 || (lx < -12000);
        pad.right = (mask & STORM_SATURN_KEY_RIGHT) != 0 || (lx > 12000);
        pad.a     = (mask & STORM_SATURN_KEY_A) != 0;
        pad.b     = (mask & STORM_SATURN_KEY_B) != 0;
        pad.c     = (mask & STORM_SATURN_KEY_C) != 0;
        pad.x     = (mask & STORM_SATURN_KEY_X) != 0;
        pad.y     = (mask & STORM_SATURN_KEY_Y) != 0;
        pad.z     = (mask & STORM_SATURN_KEY_Z) != 0;
        pad.l     = (mask & STORM_SATURN_KEY_L) != 0 || (lt > 16384u);
        pad.r     = (mask & STORM_SATURN_KEY_R) != 0 || (rt > 16384u);
        pad.start   = (mask & STORM_SATURN_KEY_START) != 0;
        pad.coin1   = (port == 0) && ((mask & STORM_SATURN_KEY_COIN) != 0);
        pad.coin2   = (port == 1) && ((mask & STORM_SATURN_KEY_COIN) != 0);
        pad.service = (mask & STORM_SATURN_KEY_SERVICE) != 0;
        pad.test    = (mask & STORM_SATURN_KEY_TEST) != 0;
        ctx->ymir_rt->stv->SetInputs(port, pad);
    }
}

void insert_auto_or_selected_cartridge(StormSaturnContext* ctx, ymir::Saturn& s, const ymir::db::GameInfo* gi) {
    int cart_mode = ctx->cfg.cartridge;
    if (cart_mode == STORM_SATURN_CART_AUTO && gi != nullptr) {
        switch (gi->GetCartridge()) {
        case ymir::db::Cartridge::DRAM32Mbit:
        case ymir::db::Cartridge::DRAM48Mbit:
            cart_mode = STORM_SATURN_CART_EXT_RAM_4MB;
            break;
        case ymir::db::Cartridge::DRAM8Mbit:
            cart_mode = STORM_SATURN_CART_EXT_RAM_1MB;
            break;
        case ymir::db::Cartridge::BackupRAM:
            cart_mode = STORM_SATURN_CART_BACKUP_RAM;
            break;
        case ymir::db::Cartridge::ROM_KOF95:
            cart_mode = STORM_SATURN_CART_ROM_KOF95;
            break;
        case ymir::db::Cartridge::ROM_Ultraman:
            cart_mode = STORM_SATURN_CART_ROM_ULTRAMAN;
            break;
        default:
            cart_mode = STORM_SATURN_CART_NONE;
            break;
        }
    }
    switch (cart_mode) {
    case STORM_SATURN_CART_NONE:
        s.RemoveCartridge();
        break;
    case STORM_SATURN_CART_EXT_RAM_1MB:
        s.InsertCartridge<ymir::cart::DRAM8MbitCartridge>();
        break;
    case STORM_SATURN_CART_EXT_RAM_4MB:
        s.InsertCartridge<ymir::cart::DRAM32MbitCartridge>();
        break;
    case STORM_SATURN_CART_BACKUP_RAM: {
        ymir::bup::BackupMemory ext;
        ext.CreateInMemory(ymir::bup::BackupMemorySize::_32Mbit);
        ctx->ymir_rt->ext_bup_path.clear();
        if (ctx->cfg.save_dir[0]) {
            // SAT-054: Per-game 32Mbit external Backup RAM file with seamless legacy migration
            std::string tag;
            const char* raw_id = ctx->disc_info.product_id[0] ? ctx->disc_info.product_id : ctx->disc_info.title;
            if (raw_id && raw_id[0]) {
                for (const char* c = raw_id; *c && tag.size() < 40u; ++c) {
                    const unsigned char uc = static_cast<unsigned char>(*c);
                    if ((uc >= 'A' && uc <= 'Z') || (uc >= 'a' && uc <= 'z') || (uc >= '0' && uc <= '9') || uc == '-' || uc == '_') {
                        tag.push_back(static_cast<char>(uc));
                    } else if (uc == ' ') {
                        tag.push_back('_');
                    }
                }
            }
            const std::string bup_name = tag.empty() ? "storm_ext_bup_32m.bcr" : ("storm_ext_bup_" + tag + ".bcr");
            ctx->ymir_rt->ext_bup_path = storm_join_path(ctx->cfg.save_dir, bup_name.c_str());
            std::vector<uint8_t> raw;
            if (storm_read_file_bytes(ctx->ymir_rt->ext_bup_path.c_str(), raw) && !raw.empty()) {
                write_bytes_to_backup_memory(ext, raw);
            } else if (!tag.empty()) {
                const std::string legacy_path = storm_join_path(ctx->cfg.save_dir, "storm_ext_bup_32m.bcr");
                if (storm_read_file_bytes(legacy_path.c_str(), raw) && !raw.empty()) {
                    write_bytes_to_backup_memory(ext, raw);
                }
            }
        }
        s.InsertCartridge<ymir::cart::BackupMemoryCartridge>(std::move(ext));
        break;
    }
    case STORM_SATURN_CART_ROM_KOF95:
    case STORM_SATURN_CART_ROM_ULTRAMAN: {
        const char* fn = (cart_mode == STORM_SATURN_CART_ROM_KOF95) ? "mpr-18811-mx.ic1" : "mpr-19367-mx.ic1";
        std::vector<uint8_t> rom;
        // SAT-055: Search system_dir, system_dir/bios, and save_dir/bios for KoF '95 / Ultraman ROM carts
        const std::string candidates[3] = {
            ctx->cfg.system_dir[0] ? storm_join_path(ctx->cfg.system_dir, fn) : std::string(),
            ctx->cfg.system_dir[0] ? storm_join_path(storm_join_path(ctx->cfg.system_dir, "bios").c_str(), fn) : std::string(),
            ctx->cfg.save_dir[0] ? storm_join_path(ctx->cfg.save_dir, fn) : std::string(),
        };
        bool loaded_rom = false;
        for (const auto& cand : candidates) {
            if (!cand.empty() && storm_read_file_bytes(cand.c_str(), rom) && rom.size() >= 2u * 1024u * 1024u) {
                loaded_rom = true;
                break;
            }
        }
        if (loaded_rom) {
            auto* rcart = s.InsertCartridge<ymir::cart::ROMCartridge>();
            rcart->LoadROM(std::span<const uint8_t, ymir::cart::kROMCartSize>(rom.data(), ymir::cart::kROMCartSize));
        } else {
            s.InsertCartridge<ymir::cart::DRAM32MbitCartridge>();
        }
        break;
    }
    default:
        s.RemoveCartridge();
        break;
    }
}

void log_saturn_warn(const char* where, const char* msg) {
#ifdef __ANDROID__
    __android_log_print(ANDROID_LOG_WARN, "StormSaturnCore", "%s: %s", where ? where : "core", msg ? msg : "");
#else
    (void)where;
    (void)msg;
#endif
}

constexpr uint8_t kSmpcMagic[4] = {'S', 'M', 'P', 'C'};
constexpr size_t kSmpcRecordSize = 25u;

void save_smpc_persistent_cb(const ymir::smpc::PersistentSMPCData& data, void* user) {
    auto* rt = static_cast<YmirRuntime*>(user);
    if (!rt || rt->smpc_persist_path.empty()) return;
    std::array<uint8_t, kSmpcRecordSize> buf{};
    std::memcpy(buf.data(), kSmpcMagic, 4u);
    std::memcpy(buf.data() + 4u, data.SMEM.data(), 4u);
    buf[8u] = data.STE ? 1u : 0u;
    const int64_t off = static_cast<int64_t>(data.rtc.offset);
    const int64_t ts = static_cast<int64_t>(data.rtc.timestamp);
    std::memcpy(buf.data() + 9u, &off, 8u);
    std::memcpy(buf.data() + 17u, &ts, 8u);
    storm_write_file_bytes(rt->smpc_persist_path.c_str(), buf.data(), buf.size());
}

void configure_smpc_rtc_and_persistence(StormSaturnContext* ctx, ymir::Saturn& s) {
    if (!ctx || !ctx->ymir_rt) return;
    s.configuration.rtc.mode = ymir::core::config::rtc::Mode::Host;
    s.configuration.rtc.virtHardResetStrategy = ymir::core::config::rtc::HardResetStrategy::SyncToHost;

    ymir::smpc::PersistentSMPCData pdata{};
    pdata.SMEM = {0x00u, 0x00u, 0x00u, 0x00u};
    pdata.STE = true; // Skip BIOS Date/Time/Language setup screen by default
    pdata.rtc.offset = 0;
    pdata.rtc.timestamp = static_cast<sint64>(std::time(nullptr));

    ctx->ymir_rt->smpc_persist_path.clear();
    if (ctx->cfg.save_dir[0]) {
        ctx->ymir_rt->smpc_persist_path = storm_join_path(ctx->cfg.save_dir, "storm_smpc.bin");
        std::vector<uint8_t> raw;
        if (storm_read_file_bytes(ctx->ymir_rt->smpc_persist_path.c_str(), raw) &&
            raw.size() == kSmpcRecordSize &&
            std::memcmp(raw.data(), kSmpcMagic, 4u) == 0) {
            std::memcpy(pdata.SMEM.data(), raw.data() + 4u, 4u);
        }
    }

    pdata.rtc.offset = 0;
    pdata.rtc.timestamp = static_cast<sint64>(std::time(nullptr));
    pdata.STE = true;
    s.SMPC.LoadPersistentData(pdata);
    s.SMPC.SetPersistDataCallback(
        ::util::OptionalCallback<void(const ymir::smpc::PersistentSMPCData&)>(ctx->ymir_rt, &save_smpc_persistent_cb));
}

bool load_disc_with_sibling_fallback(const std::string& active_disc, ymir::media::Disc& disc) {
    ymir::media::CbLoaderMessage msg_cb = [](ymir::media::MessageType cat, std::string message) {
        if (cat == ymir::media::MessageType::Error) {
            log_saturn_warn("LoadDisc", message.c_str());
        }
    };
    const std::filesystem::path fspath = std::filesystem::u8path(active_disc);
    if (ymir::media::LoadDisc(fspath, disc, false, msg_cb)) {
        return true;
    }
    const std::string ext = storm_ext_lower(active_disc.c_str());
    if (ext == ".bin" || ext == ".img") {
        std::error_code ec;
        const auto parent = fspath.parent_path();
        const auto stem = fspath.stem();
        for (const char* sheet_ext : {".cue", ".CUE", ".ccd", ".CCD"}) {
            const auto candidate = parent / (stem.string() + sheet_ext);
            if (std::filesystem::is_regular_file(candidate, ec) &&
                ymir::media::LoadDisc(candidate, disc, false, msg_cb)) {
                return true;
            }
        }
    }
    return false;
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
    if (!ctx || !buffer || num_bytes == 0 || !ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) {
        return 0u;
    }
    const auto& s = *ctx->ymir_rt->saturn;
    uint32_t copied = 0u;
    if (address >= 0x06000000u && address < 0x06100000u) {
        const uint32_t off = address - 0x06000000u;
        copied = std::min<uint32_t>(num_bytes, static_cast<uint32_t>(s.mem.WRAMHigh.size()) - off);
        std::memcpy(buffer, s.mem.WRAMHigh.data() + off, copied);
    } else if (address >= 0x00200000u && address < 0x00300000u) {
        const uint32_t off = address - 0x00200000u;
        copied = std::min<uint32_t>(num_bytes, static_cast<uint32_t>(s.mem.WRAMLow.size()) - off);
        std::memcpy(buffer, s.mem.WRAMLow.data() + off, copied);
    } else if (address < 0x100000u) {
        copied = std::min<uint32_t>(num_bytes, static_cast<uint32_t>(s.mem.WRAMLow.size()) - address);
        std::memcpy(buffer, s.mem.WRAMLow.data() + address, copied);
    }
    return copied;
}

} // namespace storm

extern "C" {

STORM_SATURN_API const char* storm_saturn_version(void) {
    return STORM_SATURN_VERSION_STRING;
}

STORM_SATURN_API StormSaturnContext* storm_saturn_create(void) {
    auto* ctx = new StormSaturnContext();
    storm_saturn_get_default_config(&ctx->cfg);
    ctx->core_name = "STORM CORE";
    ctx->core_version = STORM_SATURN_VERSION_STRING;
    ctx->wx_jit_capable = storm::storm_jit_probe_wx_executable();
    ctx->ra = storm::ra_create();
    ctx->ymir_rt = new storm::YmirRuntime();
    return ctx;
}

STORM_SATURN_API void storm_saturn_destroy(StormSaturnContext* ctx) {
    if (!ctx) return;
    ctx->netplay.stop();
    storm_saturn_unload_game(ctx);
    {
        std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
        if (ctx->ra) {
            storm::ra_destroy(ctx->ra);
            ctx->ra = nullptr;
        }
        delete ctx->ymir_rt;
        ctx->ymir_rt = nullptr;
    }
    storm::erase_compiler_state(ctx);
    delete ctx;
}

STORM_SATURN_API void storm_saturn_reset(StormSaturnContext* ctx) {
    if (!ctx) return;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    try {
        if (ctx->ymir_rt && ctx->ymir_rt->saturn) {
            ctx->ymir_rt->msh2_jit.flush_all();
            ctx->ymir_rt->ssh2_jit.flush_all();
            ctx->ymir_rt->saturn->Reset(true);
            if (ctx->hle_bios_active) {
                storm::hle::boot_disc_hle(*ctx->ymir_rt->saturn);
            }
        }
        ctx->rewind.reset();
        storm_saturn_ra_reset(ctx);
    } catch (const std::exception& ex) {
        storm::log_saturn_warn("storm_saturn_reset", ex.what());
    } catch (...) {
        storm::log_saturn_warn("storm_saturn_reset", "unknown C++ exception");
    }
}

STORM_SATURN_API void storm_saturn_get_default_config(StormSaturnConfig* out_cfg) {
    if (!out_cfg) return;
    std::memset(out_cfg, 0, sizeof(*out_cfg));
    out_cfg->core_id = STORM_SATURN_CORE_UNIFIED;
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
    out_cfg->overscan_crop = 1;
    out_cfg->first_scanline = 8;
    out_cfg->last_scanline = 231;
    out_cfg->widescreen_16_9 = 0;
    out_cfg->frame_skip = 0;
    out_cfg->video_filter = STORM_VIDEO_FILTER_FSR1;
    out_cfg->depth_3d_mode = STORM_3D_MODE_OFF;
    out_cfg->depth_3d_strength = 50;
    out_cfg->master_volume = 1.0f;
    out_cfg->audio_interp_mode = 2;
    out_cfg->rewind_enabled = 1;
    out_cfg->rewind_buffer_mb = 64;
    out_cfg->rewind_interval = 30;
}

STORM_SATURN_API int storm_saturn_set_config(StormSaturnContext* ctx, const StormSaturnConfig* cfg) {
    if (!ctx || !cfg) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);

    const bool pad_changed = (ctx->cfg.pad_type_p1 != cfg->pad_type_p1 || ctx->cfg.pad_type_p2 != cfg->pad_type_p2);
    ctx->cfg = *cfg;
    ctx->cfg.core_id = STORM_SATURN_CORE_UNIFIED;
    ctx->cfg.resolution_scale = std::clamp(ctx->cfg.resolution_scale, 1, 8);
    ctx->cfg.master_volume = std::clamp(ctx->cfg.master_volume, 0.0f, 2.0f);
    ctx->cfg.audio_interp_mode = std::clamp(ctx->cfg.audio_interp_mode, 0, 2);

    ctx->audio_master_vol_atomic.store(ctx->cfg.master_volume, std::memory_order_relaxed);
    ctx->audio_interp_mode_atomic.store(ctx->cfg.audio_interp_mode, std::memory_order_relaxed);
    ctx->rewind.configure(ctx->cfg.rewind_enabled != 0 && !ctx->hardcore_mode,
                          ctx->cfg.rewind_buffer_mb, ctx->cfg.rewind_interval);

    if (ctx->ymir_rt && ctx->ymir_rt->saturn) {
        storm::install_vdp_and_sync_cfg(ctx);
        if (pad_changed) {
            storm::configure_controllers(ctx);
        }
    }
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_set_compiler_options(StormSaturnContext* ctx, int storm_compiler_enabled, int perf_mode, int sh2_overclock_pct) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode && sh2_overclock_pct != 100) return STORM_ERR_HARDCORE_BLOCKED;
    ctx->storm_compiler_enabled = (storm_compiler_enabled != 0);
    ctx->perf_mode = std::clamp(perf_mode, 0, 3);
    ctx->sh2_overclock_pct = std::clamp(sh2_overclock_pct, 50, 300);

    auto ccfg = storm::get_compiler_state(ctx);
    ccfg.storm_compiler_enabled = ctx->storm_compiler_enabled;
    ccfg.sh2_overclock_pct = ctx->sh2_overclock_pct;
    storm::set_compiler_state(ctx, ccfg);
    storm::install_vdp_and_sync_cfg(ctx);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_set_console_model(StormSaturnContext* ctx, int32_t console_model) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    auto ccfg = storm::get_compiler_state(ctx);
    ccfg.console_model = console_model;
    storm::set_compiler_state(ctx, ccfg);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_set_compiler_config(
    StormSaturnContext* ctx, int32_t compiler_mode, int32_t cache_mb, int32_t sh2_overclock_pct,
    int32_t threaded_vdp, int32_t threaded_scsp, int32_t rbg_compute, int32_t fast_cd, int32_t exec_profile) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode && sh2_overclock_pct != 100) return STORM_ERR_HARDCORE_BLOCKED;
    ctx->sh2_overclock_pct = std::clamp(sh2_overclock_pct, 50, 300);
    auto ccfg = storm::get_compiler_state(ctx);
    ccfg.compiler_mode = std::clamp(compiler_mode, 0, 4);
    ccfg.cache_mb = std::clamp(cache_mb, 8, 64);
    ccfg.sh2_overclock_pct = ctx->sh2_overclock_pct;
    ccfg.threaded_vdp = threaded_vdp;
    ccfg.threaded_scsp = threaded_scsp;
    ccfg.rbg_compute = rbg_compute;
    ccfg.fast_cd = fast_cd;
    ccfg.exec_profile = exec_profile;
    storm::set_compiler_state(ctx, ccfg);
    storm::storm_jit_set_cache_budget_mb(ccfg.cache_mb);
    storm::install_vdp_and_sync_cfg(ctx);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_get_compiler_telemetry(StormSaturnContext* ctx, char* out_buf, int32_t out_cap) {
    if (!ctx || !out_buf || out_cap <= 0) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    const auto st = (ctx->ymir_rt) ? ctx->ymir_rt->msh2_jit.stats() : storm::jit::Sh2JitStats{};
    const auto ccfg = storm::get_compiler_state(ctx);
    const char* mode_label = "Auto";
    switch (ccfg.compiler_mode) {
        case STORM_COMPILER_COMPATIBILITY: mode_label = "Compatibility"; break;
        case STORM_COMPILER_BALANCED:      mode_label = "Balanced"; break;
        case STORM_COMPILER_PERFORMANCE:   mode_label = "Performance"; break;
        case STORM_COMPILER_ULTRA:         mode_label = "Ultra"; break;
        case STORM_COMPILER_AUTO:
        default:                           mode_label = "Auto"; break;
    }
    std::snprintf(out_buf, static_cast<size_t>(out_cap),
                  "STORM CORE | STORM COMPILER:%s | SH2-A64 JIT:%s (%llu blks, %llu ops) | Scale:%dx | OC:%d%% | BIOS:%s",
                  mode_label,
                  st.active ? "ON" : "SW",
                  static_cast<unsigned long long>(st.blocks_compiled),
                  static_cast<unsigned long long>(st.insns_translated),
                  ctx->cfg.resolution_scale,
                  ctx->sh2_overclock_pct,
                  ctx->hle_bios_active ? "HLE" : "ROM");
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_vk_configure_driver(int32_t mode, const char* driver_path, const char* hook_dir, const char* tmp_dir) {
#ifdef ANDROID
    return storm::vk_configure_driver(mode, driver_path ? driver_path : "",
                                      hook_dir ? hook_dir : "", tmp_dir ? tmp_dir : "")
               ? STORM_OK
               : STORM_ERR_GENERIC;
#else
    (void)mode; (void)driver_path; (void)hook_dir; (void)tmp_dir;
    return STORM_OK;
#endif
}

STORM_SATURN_API int storm_saturn_is_core_available(const char* cores_dir, int core_id) {
    (void)cores_dir;
    (void)core_id;
    return 1; // Built-in unified STORM CORE is always available
}

STORM_SATURN_API int storm_saturn_get_core_info(const char* cores_dir, int core_id,
                                                 char* out_name, int name_cap,
                                                 char* out_version, int ver_cap,
                                                 int* out_hw_render) {
    (void)cores_dir;
    (void)core_id;
    if (out_name && name_cap > 0) std::snprintf(out_name, static_cast<size_t>(name_cap), "STORM CORE");
    if (out_version && ver_cap > 0) std::snprintf(out_version, static_cast<size_t>(ver_cap), "%s", STORM_SATURN_VERSION_STRING);
    if (out_hw_render) *out_hw_render = 1;
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_load_game(StormSaturnContext* ctx, const char* disc_path) {
    if (!ctx || !disc_path || !disc_path[0] || !ctx->ymir_rt) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    try {
        storm_saturn_unload_game(ctx);

        if (ctx->cfg.system_dir[0]) {
            storm_saturn_sync_bios_aliases(ctx->cfg.system_dir);
        }

        ctx->disc_playlist.clear();
        ctx->disc_index = 0;
        const std::string ext = storm::storm_ext_lower(disc_path);
        std::string active_disc = disc_path;
        if (ext == ".m3u") {
            ctx->disc_playlist = storm::parse_m3u_playlist(disc_path);
            if (ctx->disc_playlist.empty()) return STORM_ERR_ROM_LOAD;
            active_disc = ctx->disc_playlist[0];
        } else {
            ctx->disc_playlist.push_back(disc_path);
        }

        storm_saturn_inspect_disc(active_disc.c_str(), &ctx->disc_info);
        ctx->disc_info.active_core_id = STORM_SATURN_CORE_UNIFIED;
        std::snprintf(ctx->disc_info.active_core_name, sizeof(ctx->disc_info.active_core_name), "STORM CORE");
        std::snprintf(ctx->disc_info.active_core_version, sizeof(ctx->disc_info.active_core_version), "%s", STORM_SATURN_VERSION_STRING);

        auto sat = std::make_unique<ymir::Saturn>();
        auto& s = *sat;

        // Always initialize 32 KiB formatted in-memory Internal Backup RAM (FUSE-safe)
        {
            ymir::bup::BackupMemory internalBup;
            internalBup.CreateInMemory(ymir::bup::BackupMemorySize::_256Kbit);
            if (!internalBup.IsHeaderValid()) {
                internalBup.Format();
            }
            s.mem.SetInternalBackupRAM(std::move(internalBup));
        }

        const auto ccfg = storm::get_compiler_state(ctx);
        const bool is_stv_arcade =
            (ext == ".zip") || (ccfg.console_model == STORM_SATURN_CONSOLE_SEGA_STV);

        if (is_stv_arcade) {
            auto stv = std::make_unique<storm::stv::StvArcadeMachine>();
            std::string stv_err;
            if (!stv->LoadAndAttach(s, active_disc, ctx->cfg.system_dir, ctx->cfg.save_dir, &stv_err)) {
                storm::log_saturn_warn("storm_saturn_load_game(ST-V)", stv_err.c_str());
                return (stv_err.find("BIOS") != std::string::npos) ? STORM_ERR_BIOS_MISSING : STORM_ERR_ROM_LOAD;
            }
            ctx->hle_bios_active = false;
            ctx->ymir_rt->stv = std::move(stv);
            ctx->ymir_rt->stv_active = true;

            std::snprintf(ctx->disc_info.format, sizeof(ctx->disc_info.format), "ST-V");
            std::snprintf(ctx->disc_info.region, sizeof(ctx->disc_info.region), "%s",
                          ctx->ymir_rt->stv->RomRegionTag().c_str());
            std::snprintf(ctx->disc_info.maker, sizeof(ctx->disc_info.maker), "SEGA ST-V");
            std::snprintf(ctx->disc_info.active_core_name, sizeof(ctx->disc_info.active_core_name),
                          "STORM CORE (ST-V)");
            storm::configure_smpc_rtc_and_persistence(ctx, s);
        } else {
            ctx->ymir_rt->stv_active = false;
            // Install HLE IPL or real BIOS
            const bool has_real_bios = storm::load_real_bios_if_available(ctx, s);
            ctx->hle_bios_active = !has_real_bios;
            if (ctx->hle_bios_active) {
                if (!ctx->cfg.hle_bios_fallback) {
                    return STORM_ERR_BIOS_MISSING;
                }
                storm::hle::install_hle_ipl(s);
            }

            // Load disc via Ymir media loader (with sibling .cue/.ccd fallback for bare .bin/.img)
            ymir::media::Disc disc{};
            if (!storm::load_disc_with_sibling_fallback(active_disc, disc)) {
                return STORM_ERR_ROM_LOAD;
            }

            s.LoadDisc(std::move(disc));
            const auto& hdr = s.GetCDInterface().GetDiscHeader();
            const auto* game_info = ymir::db::GetGameInfo(hdr.productNumber, s.GetDiscHash());

            if (ctx->cfg.region != STORM_SATURN_REGION_AUTO) {
                static const uint8_t kAreaMap[] = {0x4u, 0x1u, 0x4u, 0xCu, 0x2u, 0x6u};
                const int idx = std::clamp(ctx->cfg.region, 0, 5);
                s.SMPC.SetAreaCode(kAreaMap[idx]);
            } else {
                s.AutodetectRegion();
            }

            storm::configure_smpc_rtc_and_persistence(ctx, s);
            storm::insert_auto_or_selected_cartridge(ctx, s, game_info);

            if (game_info) {
                using F = ymir::db::GameInfo::Flags;
                if ((static_cast<uint64_t>(game_info->flags) & static_cast<uint64_t>(F::ForceSH2Cache)) != 0) {
                    ctx->cfg.sh2_cache_emulation = 1;
                }
                s.VDP.SetStallVDP1OnVRAMWrites((static_cast<uint64_t>(game_info->flags) & static_cast<uint64_t>(F::StallVDP1OnVRAMWrites)) != 0);
                s.VDP.SetSlowVDP1((static_cast<uint64_t>(game_info->flags) & static_cast<uint64_t>(F::SlowVDP1)) != 0);
                s.VDP.SetSkipEmptyVDP1CommandTable((static_cast<uint64_t>(game_info->flags) & static_cast<uint64_t>(F::SkipEmptyVDP1Table)) != 0);
                s.VDP.vdp2AccessPatternsConfig.relaxedBitmapCPAccessChecks =
                    (static_cast<uint64_t>(game_info->flags) & static_cast<uint64_t>(F::RelaxedVDP2BitmapCPAccessChecks)) != 0;
            }
        }

        // Hook SCSP audio directly to STORM AudioDsp -> Oboe
        ctx->source_sample_rate = 44100.0;
        ctx->audio_sample_rate_atomic.store(44100.0, std::memory_order_relaxed);
        {
            std::lock_guard<std::mutex> alock(ctx->ymir_rt->audio_chunk_mu);
            ctx->ymir_rt->audio_chunk.reserve(1024u * 2u);
        }
        auto scsp_cb = [](int16_t left, int16_t right, void* user) {
            auto* c = static_cast<StormSaturnContext*>(user);
            if (!c || !c->ymir_rt || c->suppress_audio_frame.load(std::memory_order_relaxed)) return;
            // Batch 128 stereo frames in a lock-free thread_local buffer before touching audio_chunk_mu (SAT-023: 128x fewer locks!)
            thread_local int16_t tl_batch[256];
            thread_local size_t tl_count = 0;
            thread_local StormSaturnContext* tl_owner = nullptr;
            if (tl_owner != c) {
                tl_owner = c;
                tl_count = 0;
            }
            tl_batch[tl_count++] = left;
            tl_batch[tl_count++] = right;
            if (tl_count >= 256u) {
                c->audio.push_source_frames(tl_batch, 128,
                                            44100.0,
                                            c->audio_master_vol_atomic.load(std::memory_order_relaxed),
                                            c->audio_interp_mode_atomic.load(std::memory_order_relaxed),
                                            c->audio_ff_mult_atomic.load(std::memory_order_relaxed));
                tl_count = 0;
            }
        };
        s.SCSP.SetSampleCallback(::util::OptionalCallback<void(int16_t, int16_t)>(ctx, scsp_cb));

        ctx->ymir_rt->saturn = std::move(sat);
        storm::configure_controllers(ctx);
        storm::install_vdp_and_sync_cfg(ctx);

        // Initialize Native ARM64 SH-2 JIT + HLE BIOS hooks on both SH-2s
        const size_t jit_mb = std::clamp<size_t>(static_cast<size_t>(ccfg.cache_mb / 2), 8u, 32u);
        const size_t ssh2_jit_mb = std::clamp<size_t>(static_cast<size_t>(ccfg.cache_mb / 4), 4u, 16u);
        ctx->ymir_rt->msh2_jit.init(s, jit_mb);
        ctx->ymir_rt->ssh2_jit.init(s, ssh2_jit_mb);
        if (ctx->ymir_rt->stv_active && ctx->ymir_rt->stv) {
            if (ctx->ymir_rt->stv->GameBank() == 0u) {
                ctx->ymir_rt->msh2_jit.set_stv_rom(ctx->ymir_rt->stv->RomData(), ctx->ymir_rt->stv->RomSize());
                ctx->ymir_rt->ssh2_jit.set_stv_rom(ctx->ymir_rt->stv->RomData(), ctx->ymir_rt->stv->RomSize());
            }
            ctx->ymir_rt->stv->SetBankChangeCallback(ctx->ymir_rt, [](void* user, uint8_t new_bank) {
                auto* rt = static_cast<storm::YmirRuntime*>(user);
                if (!rt || !rt->stv) return;
                const uint8_t* ptr = (new_bank == 0u) ? rt->stv->RomData() : nullptr;
                const size_t sz = (new_bank == 0u) ? rt->stv->RomSize() : 0u;
                rt->msh2_jit.set_stv_rom(ptr, sz);
                rt->ssh2_jit.set_stv_rom(ptr, sz);
            });
        }

        auto make_hooks = [&](storm::jit::Sh2JitEngine* jit, bool hle) {
            ymir::sh2::SH2::StormHooks h{};
            if (hle) {
                h.hleUser = ctx->ymir_rt->saturn.get();
                h.hleHook = [](void* u, ymir::sh2::SH2& cpu, uint32_t pc) -> bool {
                    return storm::hle::intercept_hle_pc(*static_cast<ymir::Saturn*>(u), cpu, pc);
                };
            }
            h.jitUser = jit;
            h.jitRun = [](void* u, ymir::sh2::SH2& cpu, uint64_t rem) -> uint64_t {
                return static_cast<storm::jit::Sh2JitEngine*>(u)->run(cpu, rem);
            };
            h.jitFlush = [](void* u) {
                static_cast<storm::jit::Sh2JitEngine*>(u)->flush_all();
            };
            return h;
        };
        s.masterSH2.SetStormHooks(make_hooks(&ctx->ymir_rt->msh2_jit, ctx->hle_bios_active));
        s.slaveSH2.SetStormHooks(make_hooks(&ctx->ymir_rt->ssh2_jit, ctx->hle_bios_active));

        s.Reset(true);
        if (ctx->hle_bios_active && !ctx->ymir_rt->stv_active) {
            storm::hle::boot_disc_hle(s);
        }

        ctx->game_loaded = true;
        ctx->loaded_disc_path = active_disc;
        ctx->rewind.configure(ctx->cfg.rewind_enabled != 0 && !ctx->hardcore_mode,
                              ctx->cfg.rewind_buffer_mb, ctx->cfg.rewind_interval);
        storm_saturn_ra_reset(ctx);
        return STORM_OK;
    } catch (const std::exception& ex) {
        storm::log_saturn_warn("storm_saturn_load_game", ex.what());
        storm_saturn_unload_game(ctx);
        return STORM_ERR_ROM_LOAD;
    } catch (...) {
        storm::log_saturn_warn("storm_saturn_load_game", "unknown C++ exception");
        storm_saturn_unload_game(ctx);
        return STORM_ERR_ROM_LOAD;
    }
}

STORM_SATURN_API void storm_saturn_unload_game(StormSaturnContext* ctx) {
    if (!ctx) return;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->ymir_rt) {
        storm::save_external_bup_if_present(ctx);
        if (ctx->ymir_rt->stv_active && ctx->ymir_rt->stv) {
            ctx->ymir_rt->stv->SaveNvram();
            if (ctx->ymir_rt->saturn) {
                ctx->ymir_rt->stv->Detach(*ctx->ymir_rt->saturn);
            }
        }
        ctx->ymir_rt->msh2_jit.shutdown();
        ctx->ymir_rt->ssh2_jit.shutdown();
        ctx->ymir_rt->vdp_hw = nullptr;
        if (ctx->ymir_rt->saturn) {
            ctx->ymir_rt->saturn->EjectDisc();
            ctx->ymir_rt->saturn.reset();
        }
        ctx->ymir_rt->stv.reset();
        ctx->ymir_rt->stv_active = false;
        ctx->ymir_rt->ext_bup_path.clear();
        {
            std::lock_guard<std::mutex> alock(ctx->ymir_rt->audio_chunk_mu);
            ctx->ymir_rt->audio_chunk.clear();
        }
    }
    ctx->game_loaded = false;
    ctx->loaded_disc_path.clear();
    ctx->rewind.reset();
    ctx->audio.reset();
}

STORM_SATURN_API int storm_saturn_get_disc_info(const StormSaturnContext* ctx, StormSaturnDiscInfo* out_info) {
    if (!ctx || !out_info) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    *out_info = ctx->disc_info;
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_disc_get_count(const StormSaturnContext* ctx) {
    if (!ctx) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    return std::max<int>(1, static_cast<int>(ctx->disc_playlist.size()));
}

STORM_SATURN_API int storm_saturn_disc_get_index(const StormSaturnContext* ctx) {
    if (!ctx) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    return ctx->disc_index;
}

STORM_SATURN_API int storm_saturn_disc_swap(StormSaturnContext* ctx, int new_index) {
    if (!ctx || !ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (new_index < 0 || new_index >= static_cast<int>(ctx->disc_playlist.size())) return STORM_ERR_INVALID_ARG;
    try {
        ymir::media::Disc disc{};
        const std::string& target = ctx->disc_playlist[new_index];
        if (!storm::load_disc_with_sibling_fallback(target, disc)) {
            return STORM_ERR_ROM_LOAD;
        }

        auto& s = *ctx->ymir_rt->saturn;
        s.OpenTray();
        s.LoadDisc(std::move(disc));
        s.CloseTray();
        ctx->disc_index = new_index;
        ctx->loaded_disc_path = target;
        storm_saturn_inspect_disc(target.c_str(), &ctx->disc_info);
        return STORM_OK;
    } catch (const std::exception& ex) {
        storm::log_saturn_warn("storm_saturn_disc_swap", ex.what());
        return STORM_ERR_ROM_LOAD;
    } catch (...) {
        storm::log_saturn_warn("storm_saturn_disc_swap", "unknown C++ exception");
        return STORM_ERR_ROM_LOAD;
    }
}

STORM_SATURN_API void storm_saturn_set_keys(StormSaturnContext* ctx, int port, uint32_t mask) {
    if (!ctx || port < 0 || port > 1) return;
    storm::g_live_keys[port].store(mask, std::memory_order_relaxed);
    ctx->pad_mask[port] = mask;
    storm::sync_stv_inputs_from_ctx(ctx);
}

STORM_SATURN_API void storm_saturn_set_analog(StormSaturnContext* ctx, int port,
                                              int16_t lx, int16_t ly, uint16_t l_trig, uint16_t r_trig) {
    if (!ctx || port < 0 || port > 1) return;
    storm::g_live_analog[port].store(storm::pack_analog(lx, ly, l_trig, r_trig), std::memory_order_relaxed);
    ctx->analog_lx[port] = lx;
    ctx->analog_ly[port] = ly;
    ctx->analog_ltrig[port] = l_trig;
    ctx->analog_rtrig[port] = r_trig;
    storm::sync_stv_inputs_from_ctx(ctx);
}

STORM_SATURN_API int storm_saturn_run_frames(StormSaturnContext* ctx, int count, int skip_intermediate_video) {
    if (!ctx || count <= 0) return STORM_ERR_INVALID_ARG;
    try {
        for (int i = 0; i < count; ++i) {
            {
                std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
                if (!ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) {
                    ctx->suppress_video_frame = false;
                    return STORM_ERR_ROM_LOAD;
                }
                auto& s = *ctx->ymir_rt->saturn;
                const bool is_last = (i + 1 == count);
                bool auto_skip = false;
                if (count == 1 && ctx->cfg.frame_skip > 0) {
                    static thread_local uint32_t tl_fskip_div = 0;
                    const uint32_t period = static_cast<uint32_t>(std::clamp(ctx->cfg.frame_skip, 0, 8) + 1);
                    auto_skip = ((++tl_fskip_div % period) != 0u);
                }
                ctx->suppress_video_frame = (skip_intermediate_video != 0 && !is_last) || auto_skip;
                // SAT-049: live netplay lockstep/delay input exchange when session is active
                {
                    const auto np = ctx->netplay.get_status();
                    if (np.active && np.connected && np.mode != storm::STORM_MP_LOCAL) {
                        static thread_local uint32_t tl_np_frame = 0;
                        static thread_local uint32_t tl_np_remote_mask[2] = {0u, 0u};
                        const int local_slot = std::clamp(np.player_slot, 0, 1);
                        const int remote_port = 1 - local_slot;
                        // Local input is always sourced from ctx->pad_mask[0] so remote packets never clobber it.
                        const uint32_t local_mask = ctx->pad_mask[0];
                        ctx->netplay.send_input_state(++tl_np_frame, static_cast<uint8_t>(local_slot), local_mask);
                        uint32_t rf = 0, rmask = 0;
                        uint8_t rslot = 0;
                        while (ctx->netplay.poll_remote_input(rf, rslot, rmask)) {
                            const int target_port = (static_cast<int>(rslot) == local_slot)
                                ? remote_port
                                : std::clamp<int>(static_cast<int>(rslot), 0, 1);
                            tl_np_remote_mask[target_port] = rmask;
                        }
                        storm::g_live_keys[local_slot].store(local_mask, std::memory_order_relaxed);
                        storm::g_live_keys[remote_port].store(tl_np_remote_mask[remote_port], std::memory_order_relaxed);
                    }
                }
                storm::sync_stv_inputs_from_ctx(ctx);
                storm::apply_cheats_to_saturn(ctx);
                s.RunFrame();
                // Flush tail stereo audio samples for the frame
                {
                    std::lock_guard<std::mutex> alock(ctx->ymir_rt->audio_chunk_mu);
                    auto& buf = ctx->ymir_rt->audio_chunk;
                    if (!buf.empty() && !ctx->suppress_audio_frame.load(std::memory_order_relaxed)) {
                        ctx->audio.push_source_frames(buf.data(), static_cast<int>(buf.size() / 2u),
                                                      44100.0,
                                                      ctx->audio_master_vol_atomic.load(std::memory_order_relaxed),
                                                      ctx->audio_interp_mode_atomic.load(std::memory_order_relaxed),
                                                      ctx->audio_ff_mult_atomic.load(std::memory_order_relaxed));
                        buf.clear();
                    }
                }
                if (ctx->ra) {
                    storm::ra_do_frame(ctx->ra, ctx);
                }
                if (ctx->rewind.enabled() && !ctx->hardcore_mode && ctx->rewind.should_capture_frame()) {
                    if (storm::serialize_saturn_state_raw(s, ctx->rewind_scratch)) {
                        ctx->rewind.push_state(ctx->rewind_scratch);
                    }
                }
            }
            if (count > 1 && i + 1 < count) {
                std::this_thread::yield();
            }
        }
        std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
        ctx->suppress_video_frame = false;
        return STORM_OK;
    } catch (const std::exception& ex) {
        storm::log_saturn_warn("storm_saturn_run_frames", ex.what());
        ctx->suppress_video_frame = false;
        return STORM_ERR_GENERIC;
    } catch (...) {
        storm::log_saturn_warn("storm_saturn_run_frames", "unknown C++ exception");
        ctx->suppress_video_frame = false;
        return STORM_ERR_GENERIC;
    }
}

STORM_SATURN_API int storm_saturn_run_frame(StormSaturnContext* ctx) {
    return storm_saturn_run_frames(ctx, 1, 0);
}

STORM_SATURN_API void storm_saturn_set_fast_forward(StormSaturnContext* ctx, float mult) {
    if (!ctx) return;
    const bool was_ff = (ctx->fast_forward_mult > 1.03f) || (ctx->fast_forward_mult < 0.97f);
    ctx->fast_forward_mult = (mult <= 0.0f) ? 16.0f : std::clamp(mult, 0.25f, 16.0f);
    ctx->audio_ff_mult_atomic.store(ctx->fast_forward_mult, std::memory_order_relaxed);
    if (was_ff && ctx->fast_forward_mult >= 0.97f && ctx->fast_forward_mult <= 1.03f) {
        ctx->audio.flush_on_ff_exit();
    }
}

STORM_SATURN_API void storm_saturn_set_audio_stereo_panorama(StormSaturnContext* ctx, int level) {
    if (!ctx) return;
    ctx->audio.set_stereo_panorama(level);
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
    std::lock_guard<std::mutex> lock(const_cast<StormSaturnContext*>(ctx)->frame_mu);
    if (ctx->front_w <= 0 || ctx->front_h <= 0 || ctx->frame_front_rgba.empty()) return STORM_ERR_GENERIC;
    const int stride = (dst_stride_px > 0) ? dst_stride_px : ctx->front_w;
    for (int y = 0; y < ctx->front_h; ++y) {
        const uint32_t* srow = &ctx->frame_front_rgba[static_cast<size_t>(y) * ctx->front_w];
        uint32_t* drow = dst + static_cast<size_t>(y) * stride;
        if (pixel_format == STORM_PIXEL_FORMAT_BGRA8888) {
            storm::storm_saturn_swizzle_rgba_to_bgra(srow, drow, ctx->front_w, true);
        } else {
            std::memcpy(drow, srow, static_cast<size_t>(ctx->front_w) * sizeof(uint32_t));
        }
    }
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_get_raw_frame_rgba(const StormSaturnContext* ctx, const uint32_t** out_ptr, int* out_w, int* out_h) {
    if (!ctx || !out_ptr) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::mutex> lock(const_cast<StormSaturnContext*>(ctx)->frame_mu);
    *out_ptr = ctx->frame_front_rgba.empty() ? nullptr : ctx->frame_front_rgba.data();
    if (out_w) *out_w = ctx->front_w;
    if (out_h) *out_h = ctx->front_h;
    return *out_ptr ? STORM_OK : STORM_ERR_GENERIC;
}

STORM_SATURN_API int storm_saturn_acquire_front_frame(StormSaturnContext* ctx, const uint32_t** out_rgba, int* out_w, int* out_h, float* out_fps, float* out_aspect) {
    if (!ctx || !out_rgba) return STORM_ERR_INVALID_ARG;
    const_cast<StormSaturnContext*>(ctx)->frame_mu.lock();
    if (ctx->frame_front_rgba.empty()) {
        const_cast<StormSaturnContext*>(ctx)->frame_mu.unlock();
        return STORM_ERR_GENERIC;
    }
    *out_rgba = ctx->frame_front_rgba.data();
    if (out_w) *out_w = ctx->front_w;
    if (out_h) *out_h = ctx->front_h;
    if (out_fps) *out_fps = ctx->front_fps;
    if (out_aspect) *out_aspect = ctx->front_aspect;
    return STORM_OK;
}

STORM_SATURN_API void storm_saturn_release_front_frame(StormSaturnContext* ctx) {
    if (ctx) ctx->frame_mu.unlock();
}

STORM_SATURN_API int storm_saturn_read_audio(StormSaturnContext* ctx, int16_t* dst_interleaved, int max_frames) {
    if (!ctx || !dst_interleaved || max_frames <= 0) return 0;
    return ctx->audio.read_frames(dst_interleaved, max_frames);
}

STORM_SATURN_API int storm_saturn_get_audio_sample_rate(const StormSaturnContext* ctx) {
    (void)ctx;
    return 44100;
}

STORM_SATURN_API int storm_saturn_save_state_file(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0] || !ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    try {
        std::vector<uint8_t> zst;
        if (!storm::serialize_saturn_state(*ctx->ymir_rt->saturn, zst)) return STORM_ERR_GENERIC;
        return storm::storm_write_file_bytes(path, zst.data(), zst.size()) ? STORM_OK : STORM_ERR_GENERIC;
    } catch (...) {
        return STORM_ERR_GENERIC;
    }
}

STORM_SATURN_API int storm_saturn_load_state_file(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0]) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode) return STORM_ERR_HARDCORE_BLOCKED;
    if (!ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return STORM_ERR_INVALID_ARG;
    try {
        std::vector<uint8_t> zst;
        if (!storm::storm_read_file_bytes(path, zst)) return STORM_ERR_GENERIC;
        const bool ok = storm::deserialize_saturn_state(*ctx->ymir_rt->saturn, zst.data(), zst.size());
        if (ok) {
            ctx->ymir_rt->msh2_jit.flush_all();
            ctx->ymir_rt->ssh2_jit.flush_all();
        }
        return ok ? STORM_OK : STORM_ERR_GENERIC;
    } catch (...) {
        return STORM_ERR_GENERIC;
    }
}

STORM_SATURN_API int storm_saturn_save_backup_ram(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0] || !ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    try {
        storm::save_external_bup_if_present(ctx);
        if (ctx->ymir_rt->stv_active && ctx->ymir_rt->stv) {
            ctx->ymir_rt->stv->SaveNvram();
        }
        const std::vector<uint8_t> packed = ctx->ymir_rt->saturn->mem.GetInternalBackupRAM().ReadAll();
        if (packed.empty()) return STORM_ERR_GENERIC;

        // Preserve interleaved 64 KB layout only if targeting legacy backup.bin path
        if (storm::storm_to_lower(path).find("backup.bin") != std::string::npos && packed.size() == 32768u) {
            std::vector<uint8_t> inter(65536u);
            for (size_t i = 0; i < 32768u; ++i) {
                inter[i * 2u] = 0xFFu;
                inter[i * 2u + 1u] = packed[i];
            }
            return storm::storm_write_file_bytes(path, inter.data(), inter.size()) ? STORM_OK : STORM_ERR_GENERIC;
        }
        return storm::storm_write_file_bytes(path, packed.data(), packed.size()) ? STORM_OK : STORM_ERR_GENERIC;
    } catch (...) {
        return STORM_ERR_GENERIC;
    }
}

STORM_SATURN_API int storm_saturn_load_backup_ram(StormSaturnContext* ctx, const char* path) {
    if (!ctx || !path || !path[0] || !ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    try {
        std::vector<uint8_t> buf;
        if (!storm::storm_read_file_bytes(path, buf) || buf.empty()) return STORM_ERR_GENERIC;

        if (buf.size() == 524288u || buf.size() == 4194304u) return STORM_ERR_INVALID_ARG;

        auto& bup = ctx->ymir_rt->saturn->mem.GetInternalBackupRAM();
        storm::write_bytes_to_backup_memory(bup, buf);
        return STORM_OK;
    } catch (...) {
        return STORM_ERR_GENERIC;
    }
}

STORM_SATURN_API int storm_saturn_rewind_step(StormSaturnContext* ctx) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode) return STORM_ERR_HARDCORE_BLOCKED;
    if (!ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return STORM_ERR_INVALID_ARG;

    std::vector<uint8_t> raw;
    if (!ctx->rewind.pop_state(raw)) return STORM_ERR_GENERIC;
    const bool ok = storm::deserialize_saturn_state_raw(*ctx->ymir_rt->saturn, raw.data(), raw.size());
    if (ok) {
        ctx->ymir_rt->msh2_jit.flush_all();
        ctx->ymir_rt->ssh2_jit.flush_all();
        {
            std::lock_guard<std::mutex> alock(ctx->ymir_rt->audio_chunk_mu);
            ctx->ymir_rt->audio_chunk.clear();
        }
        ctx->audio.clear_ring();
    }
    return ok ? STORM_OK : STORM_ERR_GENERIC;
}

STORM_SATURN_API int storm_saturn_rewind_available_frames(const StormSaturnContext* ctx) {
    if (!ctx) return 0;
    return ctx->rewind.enabled() ? ctx->rewind.available_frames() : 0;
}

STORM_SATURN_API void storm_saturn_set_rewind_active(StormSaturnContext* ctx, int active) {
    if (!ctx) return;
    ctx->audio.set_rewind_active(active != 0);
}

STORM_SATURN_API void storm_saturn_cheats_clear(StormSaturnContext* ctx) {
    if (!ctx) return;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    ctx->cheats.clear();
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
    ctx->cheats.push_back(std::move(entry));
    return STORM_OK;
}

STORM_SATURN_API size_t storm_saturn_read_memory(const StormSaturnContext* ctx, int region, uint32_t addr, uint8_t* dst, size_t len) {
    if (!ctx || !dst || len == 0 || !ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    const auto& s = *ctx->ymir_rt->saturn;

    if (region == STORM_MEM_WORK_RAM_HIGH) {
        if (addr >= s.mem.WRAMHigh.size()) return 0;
        const size_t n = std::min<size_t>(len, s.mem.WRAMHigh.size() - addr);
        std::memcpy(dst, s.mem.WRAMHigh.data() + addr, n);
        return n;
    }
    if (region == STORM_MEM_WORK_RAM_LOW) {
        if (addr >= s.mem.WRAMLow.size()) return 0;
        const size_t n = std::min<size_t>(len, s.mem.WRAMLow.size() - addr);
        std::memcpy(dst, s.mem.WRAMLow.data() + addr, n);
        return n;
    }
    if (region == STORM_MEM_ALL_WORK_RAM) {
        size_t copied = 0;
        if (addr < s.mem.WRAMLow.size()) {
            const size_t p1 = std::min<size_t>(len, s.mem.WRAMLow.size() - addr);
            std::memcpy(dst, s.mem.WRAMLow.data() + addr, p1);
            copied += p1;
            if (copied < len) {
                const size_t p2 = std::min<size_t>(len - copied, s.mem.WRAMHigh.size());
                std::memcpy(dst + copied, s.mem.WRAMHigh.data(), p2);
                copied += p2;
            }
            return copied;
        }
        const uint32_t off = addr - static_cast<uint32_t>(s.mem.WRAMLow.size());
        if (off >= s.mem.WRAMHigh.size()) return 0;
        const size_t p2 = std::min<size_t>(len, s.mem.WRAMHigh.size() - off);
        std::memcpy(dst, s.mem.WRAMHigh.data() + off, p2);
        return p2;
    }
    if (region == STORM_MEM_BACKUP_RAM) {
        const auto all = const_cast<ymir::sys::SystemMemory&>(s.mem).GetInternalBackupRAM().ReadAll();
        if (addr >= all.size()) return 0;
        const size_t n = std::min<size_t>(len, all.size() - addr);
        std::memcpy(dst, all.data() + addr, n);
        return n;
    }
    return 0;
}

STORM_SATURN_API int storm_saturn_write_memory(StormSaturnContext* ctx, int region, uint32_t addr, const uint8_t* src, size_t len) {
    if (!ctx || !src || len == 0) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    if (ctx->hardcore_mode) return STORM_ERR_HARDCORE_BLOCKED;
    if (!ctx->ymir_rt || !ctx->ymir_rt->saturn || !ctx->game_loaded) return STORM_ERR_INVALID_ARG;
    auto& s = *ctx->ymir_rt->saturn;

    if (region == STORM_MEM_WORK_RAM_HIGH) {
        if (addr >= s.mem.WRAMHigh.size()) return STORM_ERR_INVALID_ARG;
        const size_t n = std::min<size_t>(len, s.mem.WRAMHigh.size() - addr);
        storm::write_bus_bytes(s, 0x06000000u + addr, src, n);
        return STORM_OK;
    }
    if (region == STORM_MEM_WORK_RAM_LOW) {
        if (addr >= s.mem.WRAMLow.size()) return STORM_ERR_INVALID_ARG;
        const size_t n = std::min<size_t>(len, s.mem.WRAMLow.size() - addr);
        storm::write_bus_bytes(s, 0x00200000u + addr, src, n);
        return STORM_OK;
    }
    if (region == STORM_MEM_ALL_WORK_RAM) {
        if (addr < s.mem.WRAMLow.size()) {
            const size_t p1 = std::min<size_t>(len, s.mem.WRAMLow.size() - addr);
            storm::write_bus_bytes(s, 0x00200000u + addr, src, p1);
            if (p1 < len) {
                const size_t p2 = std::min<size_t>(len - p1, s.mem.WRAMHigh.size());
                storm::write_bus_bytes(s, 0x06000000u, src + p1, p2);
            }
            return STORM_OK;
        }
        const uint32_t off = addr - static_cast<uint32_t>(s.mem.WRAMLow.size());
        if (off >= s.mem.WRAMHigh.size()) return STORM_ERR_INVALID_ARG;
        const size_t p2 = std::min<size_t>(len, s.mem.WRAMHigh.size() - off);
        storm::write_bus_bytes(s, 0x06000000u + off, src, p2);
        return STORM_OK;
    }
    if (region == STORM_MEM_BACKUP_RAM) {
        auto& bup = s.mem.GetInternalBackupRAM();
        const size_t n = std::min<size_t>(len, bup.Size() - std::min<size_t>(addr, bup.Size()));
        for (size_t i = 0; i < n; ++i) {
            bup.WriteByte(static_cast<uint32_t>((addr + i) * 2u), src[i]);
        }
        return STORM_OK;
    }
    return STORM_ERR_INVALID_ARG;
}

STORM_SATURN_API int storm_saturn_mem_search_reset(StormSaturnContext* ctx, int region, int value_size_bytes) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    std::vector<uint8_t> snap;
    if (!storm::get_region_snapshot_ymir(ctx, region, snap)) return STORM_ERR_ROM_LOAD;
    ctx->mem_search.reset(region, value_size_bytes, snap.data(), snap.size());
    return ctx->mem_search.count();
}

STORM_SATURN_API int storm_saturn_mem_search_filter(StormSaturnContext* ctx, int cmp_op, uint32_t target_value) {
    if (!ctx) return STORM_ERR_INVALID_ARG;
    std::lock_guard<std::recursive_mutex> lock(ctx->core_mu);
    std::vector<uint8_t> snap;
    if (!storm::get_region_snapshot_ymir(ctx, ctx->mem_search.region(), snap)) return 0;
    return ctx->mem_search.filter(cmp_op, target_value, snap.data(), snap.size());
}

STORM_SATURN_API int storm_saturn_mem_search_get_results(const StormSaturnContext* ctx, uint32_t* out_addrs, uint32_t* out_vals, int max_count) {
    if (!ctx || !out_addrs || !out_vals || max_count <= 0) return 0;
    std::lock_guard<std::recursive_mutex> lock(const_cast<StormSaturnContext*>(ctx)->core_mu);
    std::vector<uint8_t> snap;
    storm::get_region_snapshot_ymir(ctx, ctx->mem_search.region(), snap);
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
    const bool new_hc = (enabled != 0);
    if (ctx->hardcore_mode == new_hc) return STORM_OK;
    ctx->hardcore_mode = new_hc;
    if (new_hc) {
        ctx->cheats.clear();
        ctx->rewind.configure(false, ctx->cfg.rewind_buffer_mb, ctx->cfg.rewind_interval);
    } else {
        ctx->rewind.configure(ctx->cfg.rewind_enabled != 0, ctx->cfg.rewind_buffer_mb, ctx->cfg.rewind_interval);
    }
    storm_saturn_ra_reset(ctx);
    return STORM_OK;
}

STORM_SATURN_API int storm_saturn_get_hardcore_mode(const StormSaturnContext* ctx) {
    return (ctx && ctx->hardcore_mode) ? 1 : 0;
}


/* ==================== Step B2 Netplay & SIMD C API ==================== */

STORM_SATURN_API int storm_saturn_netplay_start_local(StormSaturnContext* ctx, const char* game_title) {
    if (!ctx) return -1;
    return ctx->netplay.start_local_loopback("STORM SATURN", game_title ? game_title : "") ? 0 : -1;
}

STORM_SATURN_API int storm_saturn_netplay_start_lan_host(StormSaturnContext* ctx, const char* game_title, const char* room_name, uint16_t tcp_port) {
    if (!ctx) return -1;
    const uint16_t port = (tcp_port == 0) ? 54325 : tcp_port;
    return ctx->netplay.start_lan_host("STORM SATURN", game_title ? game_title : "", room_name ? room_name : "", port) ? 0 : -1;
}

STORM_SATURN_API int storm_saturn_netplay_start_lan_client(StormSaturnContext* ctx, const char* host_ip, uint16_t tcp_port) {
    if (!ctx) return -1;
    const uint16_t port = (tcp_port == 0) ? 54325 : tcp_port;
    return ctx->netplay.start_lan_client(host_ip ? host_ip : "127.0.0.1", port) ? 0 : -1;
}

STORM_SATURN_API int storm_saturn_netplay_start_internet(StormSaturnContext* ctx, int mode, const char* room_code, int player_slot,
                                        const char* game_title, StormNetplayRelaySendCallback relay_cb, void* user_data) {
    if (!ctx) return -1;
    storm::StormNetplayTransport::RelaySendFn fn = nullptr;
    if (relay_cb) {
        fn = [relay_cb, user_data](const std::string& code, const storm::StormMpPacket& pkt) -> bool {
            const uint8_t* ptr = pkt.payload.empty() ? nullptr : pkt.payload.data();
            const uint16_t len = static_cast<uint16_t>(std::min<size_t>(pkt.payload.size(), 60000u));
            return relay_cb(code.c_str(), pkt.frame, pkt.channel, pkt.player_slot, pkt.flags, ptr, len, user_data) != 0;
        };
    }
    return ctx->netplay.start_internet_room(mode, room_code ? room_code : "", player_slot,
                                            "STORM SATURN", game_title ? game_title : "", std::move(fn)) ? 0 : -1;
}

STORM_SATURN_API int storm_saturn_netplay_discover_lan(StormNetplayLanRoom* out_rooms, int max_rooms, int timeout_ms) {
    if (!out_rooms || max_rooms <= 0) return 0;
    auto rooms = storm::StormNetplayTransport::discover_lan_rooms(timeout_ms);
    const int n = static_cast<int>(std::min<size_t>(rooms.size(), static_cast<size_t>(max_rooms)));
    for (int i = 0; i < n; ++i) {
        std::memset(&out_rooms[i], 0, sizeof(StormNetplayLanRoom));
        std::snprintf(out_rooms[i].host_ip, sizeof(out_rooms[i].host_ip), "%s", rooms[i].host_ip.c_str());
        out_rooms[i].port = rooms[i].port;
        std::snprintf(out_rooms[i].room_name, sizeof(out_rooms[i].room_name), "%s", rooms[i].room_name.c_str());
        std::snprintf(out_rooms[i].emulator, sizeof(out_rooms[i].emulator), "%s", rooms[i].emulator.c_str());
        std::snprintf(out_rooms[i].game_title, sizeof(out_rooms[i].game_title), "%s", rooms[i].game_title.c_str());
        out_rooms[i].player_count = rooms[i].player_count;
    }
    return n;
}

STORM_SATURN_API int storm_saturn_netplay_push_relay_packet(StormSaturnContext* ctx, uint32_t frame, uint16_t channel, uint8_t player_slot,
                                           uint8_t flags, const uint8_t* payload, uint16_t payload_len) {
    if (!ctx) return -1;
    storm::StormMpPacket pkt{};
    pkt.frame = frame;
    pkt.channel = channel;
    pkt.player_slot = player_slot;
    pkt.flags = flags;
    if (payload && payload_len > 0) {
        pkt.payload.assign(payload, payload + payload_len);
    }
    ctx->netplay.push_incoming_relay_packet(pkt);
    return 0;
}

STORM_SATURN_API int storm_saturn_netplay_get_status(const StormSaturnContext* ctx, StormNetplayStatus* out_status) {
    if (!ctx || !out_status) return -1;
    storm::StormMpStatus st = ctx->netplay.get_status();
    std::memset(out_status, 0, sizeof(StormNetplayStatus));
    out_status->mode = st.mode;
    out_status->active = st.active ? 1 : 0;
    out_status->connected = st.connected ? 1 : 0;
    out_status->player_slot = st.player_slot;
    out_status->player_count = st.player_count;
    out_status->ping_ms = st.ping_ms;
    out_status->tx_packets = st.tx_packets;
    out_status->rx_packets = st.rx_packets;
    std::snprintf(out_status->room_code, sizeof(out_status->room_code), "%s", st.room_code.c_str());
    std::snprintf(out_status->status_text, sizeof(out_status->status_text), "%s", st.status_text.c_str());
    return 0;
}

STORM_SATURN_API void storm_saturn_netplay_stop(StormSaturnContext* ctx) {
    if (!ctx) return;
    ctx->netplay.stop();
    storm::g_live_keys[0].store(ctx->pad_mask[0], std::memory_order_relaxed);
    storm::g_live_keys[1].store(ctx->pad_mask[1], std::memory_order_relaxed);
}

STORM_SATURN_API int storm_saturn_netplay_send_input(StormSaturnContext* ctx, uint32_t frame, uint8_t player_slot, uint32_t pad_mask) {
    if (!ctx) return -1;
    return ctx->netplay.send_input_state(frame, player_slot, pad_mask) ? 0 : -1;
}

STORM_SATURN_API int storm_saturn_netplay_poll_input(StormSaturnContext* ctx, uint32_t* out_frame, uint8_t* out_player_slot, uint32_t* out_pad_mask) {
    if (!ctx) return 0;
    uint32_t f = 0;
    uint8_t s = 0;
    uint32_t m = 0;
    if (!ctx->netplay.poll_remote_input(f, s, m)) return 0;
    if (out_frame) *out_frame = f;
    if (out_player_slot) *out_player_slot = s;
    if (out_pad_mask) *out_pad_mask = m;
    return 1;
}

STORM_SATURN_API int storm_saturn_netplay_set_relay_info(StormSaturnContext* ctx, int player_count, int ping_ms) {
    if (!ctx) return -1;
    ctx->netplay.set_relay_player_count(player_count, ping_ms);
    return 0;
}

STORM_SATURN_API const char* storm_saturn_b2_detect_simd(int* out_hw_simd) {
    bool hw = false;
    const char* name = storm::storm_saturn_detect_simd_backend(&hw);
    if (out_hw_simd) *out_hw_simd = hw ? 1 : 0;
    return name;
}

STORM_SATURN_API void storm_saturn_b2_swizzle_rgba_to_bgra(const uint32_t* src, uint32_t* dst, int count, int use_simd) {
    storm::storm_saturn_swizzle_rgba_to_bgra(src, dst, count, use_simd != 0);
}

STORM_SATURN_API void storm_saturn_b2_upscale_nearest(const uint32_t* src, int sw, int sh, int scale, uint32_t* dst, int dst_stride_px, int use_simd) {
    storm::storm_saturn_upscale_nearest(src, sw, sh, scale, dst, dst_stride_px, use_simd != 0);
}

} // extern "C"
