#include "storm_sh2_jit_a64.hpp"
#include "storm_compiler.h"
#include "libretro.h"

#include <ymir/hw/sh2/sh2.hpp>
#include <ymir/sys/saturn.hpp>

#include <algorithm>
#include <cstddef>
#include <cstring>

#if defined(__aarch64__) && !defined(_WIN32)
#include <sys/mman.h>
#endif

namespace storm::jit {
namespace {

uint32_t sh2_bus_read8_trampoline(void* sh2_ptr, uint32_t addr) {
    return static_cast<ymir::sh2::SH2*>(sh2_ptr)->StormBusRead8(addr);
}
uint32_t sh2_bus_read16_trampoline(void* sh2_ptr, uint32_t addr) {
    return static_cast<ymir::sh2::SH2*>(sh2_ptr)->StormBusRead16(addr);
}
uint32_t sh2_bus_read32_trampoline(void* sh2_ptr, uint32_t addr) {
    return static_cast<ymir::sh2::SH2*>(sh2_ptr)->StormBusRead32(addr);
}
void sh2_bus_write8_trampoline(void* sh2_ptr, uint32_t addr, uint32_t val) {
    static_cast<ymir::sh2::SH2*>(sh2_ptr)->StormBusWrite8(addr, static_cast<uint8_t>(val));
}
void sh2_bus_write16_trampoline(void* sh2_ptr, uint32_t addr, uint32_t val) {
    static_cast<ymir::sh2::SH2*>(sh2_ptr)->StormBusWrite16(addr, static_cast<uint16_t>(val));
}
void sh2_bus_write32_trampoline(void* sh2_ptr, uint32_t addr, uint32_t val) {
    static_cast<ymir::sh2::SH2*>(sh2_ptr)->StormBusWrite32(addr, val);
}

inline uint64_t hash_bytes(const uint8_t* data, uint32_t len) {
    if (!data || len == 0) return 0u;
    uint64_t h = 0xCBF29CE484222325ull;
    uint32_t i = 0;
    for (; i + 4u <= len; i += 4u) {
        uint32_t w = 0;
        std::memcpy(&w, data + i, 4u);
        h ^= w;
        h *= 0x100000001B3ull;
    }
    for (; i < len; ++i) {
        h ^= data[i];
        h *= 0x100000001B3ull;
    }
    return h ? h : 1ull;
}

inline uint16_t read_be16(const uint8_t* p) {
    return static_cast<uint16_t>((static_cast<uint16_t>(p[0]) << 8u) | p[1]);
}

inline uint32_t read_be32(const uint8_t* p) {
    return (static_cast<uint32_t>(p[0]) << 24u) | (static_cast<uint32_t>(p[1]) << 16u) |
           (static_cast<uint32_t>(p[2]) << 8u) | p[3];
}

#if defined(__aarch64__)

// AArch64 Emitter writing directly to RW alias and flushing I-cache cleanly
class A64Emitter {
public:
    A64Emitter(uint32_t* buf, size_t max_insns)
        : buf_(buf), cap_(max_insns) {}

    bool ok() const { return !overflow_; }
    size_t count() const { return pos_; }
    uint32_t* cursor() const { return buf_ + pos_; }

    void emit(uint32_t insn) {
        if (pos_ >= cap_) {
            overflow_ = true;
            return;
        }
        buf_[pos_++] = insn;
    }

    void patch(size_t idx, uint32_t insn) {
        if (idx < cap_) buf_[idx] = insn;
    }

    // Registers
    static constexpr uint32_t kZero = 31;
    static constexpr uint32_t kLR = 30;
    static constexpr uint32_t kRegs = 19;  // X19 = Sh2JitRegs*
    static constexpr uint32_t kCyc = 20;   // W20 = cycle accumulator
    static constexpr uint32_t kNext = 21;  // W21 = next PC

    // Basic moves & ALU
    void nop() { emit(0xD503201Fu); }
    void ret() { emit(0xD65F03C0u); }
    void blr(uint32_t xn) { emit(0xD63F0000u | ((xn & 31u) << 5u)); }

    void movz_x(uint32_t rd, uint16_t imm16, uint32_t shift16 = 0) {
        emit(0xD2800000u | ((shift16 & 3u) << 21u) | (static_cast<uint32_t>(imm16) << 5u) | (rd & 31u));
    }
    void movk_x(uint32_t rd, uint16_t imm16, uint32_t shift16) {
        emit(0xF2800000u | ((shift16 & 3u) << 21u) | (static_cast<uint32_t>(imm16) << 5u) | (rd & 31u));
    }
    void movz_w(uint32_t rd, uint16_t imm16, uint32_t shift16 = 0) {
        emit(0x52800000u | ((shift16 & 3u) << 21u) | (static_cast<uint32_t>(imm16) << 5u) | (rd & 31u));
    }
    void movk_w(uint32_t rd, uint16_t imm16, uint32_t shift16) {
        emit(0x72800000u | ((shift16 & 3u) << 21u) | (static_cast<uint32_t>(imm16) << 5u) | (rd & 31u));
    }
    void mov_imm32(uint32_t wd, uint32_t val) {
        movz_w(wd, static_cast<uint16_t>(val & 0xFFFFu), 0);
        if ((val >> 16u) != 0) movk_w(wd, static_cast<uint16_t>(val >> 16u), 1);
    }
    void mov_imm64(uint32_t xd, uint64_t val) {
        movz_x(xd, static_cast<uint16_t>(val & 0xFFFFu), 0);
        if ((val >> 16u) & 0xFFFFu) movk_x(xd, static_cast<uint16_t>((val >> 16u) & 0xFFFFu), 1);
        if ((val >> 32u) & 0xFFFFu) movk_x(xd, static_cast<uint16_t>((val >> 32u) & 0xFFFFu), 2);
        if ((val >> 48u) & 0xFFFFu) movk_x(xd, static_cast<uint16_t>((val >> 48u) & 0xFFFFu), 3);
    }
    void mov_w(uint32_t wd, uint32_t wm) {
        emit(0x2A0003E0u | ((wm & 31u) << 16u) | (wd & 31u));
    }
    void mov_x(uint32_t xd, uint32_t xm) {
        emit(0xAA0003E0u | ((xm & 31u) << 16u) | (xd & 31u));
    }

    // Stack save/restore
    void stp_pre(uint32_t xt1, uint32_t xt2, int32_t imm_bytes) {
        const uint32_t imm7 = static_cast<uint32_t>((imm_bytes / 8) & 0x7F);
        emit(0xA9800000u | (imm7 << 15u) | ((xt2 & 31u) << 10u) | (31u << 5u) | (xt1 & 31u));
    }
    void ldp_post(uint32_t xt1, uint32_t xt2, int32_t imm_bytes) {
        const uint32_t imm7 = static_cast<uint32_t>((imm_bytes / 8) & 0x7F);
        emit(0xA8C00000u | (imm7 << 15u) | ((xt2 & 31u) << 10u) | (31u << 5u) | (xt1 & 31u));
    }

    // Sh2JitRegs struct access (offsets divisible by 4 or 8)
    void ldr_w_off(uint32_t wt, uint32_t xn, uint32_t byte_off) {
        emit(0xB9400000u | (((byte_off / 4u) & 0xFFFu) << 10u) | ((xn & 31u) << 5u) | (wt & 31u));
    }
    void str_w_off(uint32_t wt, uint32_t xn, uint32_t byte_off) {
        emit(0xB9000000u | (((byte_off / 4u) & 0xFFFu) << 10u) | ((xn & 31u) << 5u) | (wt & 31u));
    }
    void ldr_x_off(uint32_t xt, uint32_t xn, uint32_t byte_off) {
        emit(0xF9400000u | (((byte_off / 8u) & 0xFFFu) << 10u) | ((xn & 31u) << 5u) | (xt & 31u));
    }

    // ALU 32-bit
    void add_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x0B000000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void adds_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x2B000000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void sub_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x4B000000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void subs_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x6B000000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void add_w_imm(uint32_t wd, uint32_t wn, uint32_t imm12) {
        emit(0x11000000u | ((imm12 & 0xFFFu) << 10u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void sub_w_imm(uint32_t wd, uint32_t wn, uint32_t imm12) {
        emit(0x51000000u | ((imm12 & 0xFFFu) << 10u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void add_x_imm(uint32_t xd, uint32_t xn, uint32_t imm12) {
        emit(0x91000000u | ((imm12 & 0xFFFu) << 10u) | ((xn & 31u) << 5u) | (xd & 31u));
    }
    void add_x(uint32_t xd, uint32_t xn, uint32_t xm) {
        emit(0x8B000000u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (xd & 31u));
    }
    void sub_x(uint32_t xd, uint32_t xn, uint32_t xm) {
        emit(0xCB000000u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (xd & 31u));
    }
    void and_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x0A000000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void orr_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x2A000000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void orr_w_lsl(uint32_t wd, uint32_t wn, uint32_t wm, uint32_t lsl_amt) {
        emit(0x2A000000u | ((wm & 31u) << 16u) | ((lsl_amt & 31u) << 10u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void eor_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x4A000000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void mvn_w(uint32_t wd, uint32_t wm) {
        emit(0x2A2003E0u | ((wm & 31u) << 16u) | (wd & 31u));
    }
    void and_w_1(uint32_t wd, uint32_t wn) {
        emit(0x12000000u | ((wn & 31u) << 5u) | (wd & 31u)); // AND Wd, Wn, #1 (immr=0, imms=0)
    }
    void bic_w_1(uint32_t wd, uint32_t wn) {
        emit(0x121F7800u | ((wn & 31u) << 5u) | (wd & 31u)); // AND Wd, Wn, #0xFFFFFFFE (immr=1, imms=30)
    }
    void orr_w_1(uint32_t wd, uint32_t wn) {
        emit(0x32000000u | ((wn & 31u) << 5u) | (wd & 31u)); // ORR Wd, Wn, #1
    }
    void eor_w_1(uint32_t wd, uint32_t wn) {
        emit(0x52000000u | ((wn & 31u) << 5u) | (wd & 31u)); // EOR Wd, Wn, #1
    }
    void cmp_w(uint32_t wn, uint32_t wm) {
        emit(0x6B00001Fu | ((wm & 31u) << 16u) | ((wn & 31u) << 5u));
    }
    void cmp_w_0(uint32_t wn) {
        emit(0x7100001Fu | ((wn & 31u) << 5u));
    }
    void tst_w(uint32_t wn, uint32_t wm) {
        emit(0x6A00001Fu | ((wm & 31u) << 16u) | ((wn & 31u) << 5u));
    }
    void tst_w_1(uint32_t wn) {
        emit(0x7200001Fu | ((wn & 31u) << 5u));
    }
    void sxtb_w(uint32_t wd, uint32_t wn) { emit(0x13001C00u | ((wn & 31u) << 5u) | (wd & 31u)); }
    void sxth_w(uint32_t wd, uint32_t wn) { emit(0x13003C00u | ((wn & 31u) << 5u) | (wd & 31u)); }
    void uxtb_w(uint32_t wd, uint32_t wn) { emit(0x53001C00u | ((wn & 31u) << 5u) | (wd & 31u)); }
    void uxth_w(uint32_t wd, uint32_t wn) { emit(0x53003C00u | ((wn & 31u) << 5u) | (wd & 31u)); }
    void lsl_w_imm(uint32_t wd, uint32_t wn, uint32_t sh) {
        if ((sh & 31u) == 0) { mov_w(wd, wn); return; }
        const uint32_t immr = (32u - sh) & 31u;
        const uint32_t imms = 31u - (sh & 31u);
        emit(0x53000000u | (immr << 16u) | (imms << 10u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void lsr_w_imm(uint32_t wd, uint32_t wn, uint32_t sh) {
        emit(0x53007C00u | ((sh & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void asr_w_imm(uint32_t wd, uint32_t wn, uint32_t sh) {
        emit(0x13007C00u | ((sh & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void ror_w_imm(uint32_t wd, uint32_t wn, uint32_t sh) {
        emit(0x13800000u | ((wn & 31u) << 16u) | ((sh & 31u) << 10u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void lslv_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x1AC02000u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void lsrv_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x1AC02400u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void asrv_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x1AC02800u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void rev16_w(uint32_t wd, uint32_t wn) { emit(0x5AC00400u | ((wn & 31u) << 5u) | (wd & 31u)); }
    void rev32_w(uint32_t wd, uint32_t wn) { emit(0x5AC00800u | ((wn & 31u) << 5u) | (wd & 31u)); }
    void mul_w(uint32_t wd, uint32_t wn, uint32_t wm) {
        emit(0x1B007C00u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void smull_x(uint32_t xd, uint32_t wn, uint32_t wm) {
        emit(0x9B207C00u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (xd & 31u));
    }
    void umull_x(uint32_t xd, uint32_t wn, uint32_t wm) {
        emit(0x9BA07C00u | ((wm & 31u) << 16u) | ((wn & 31u) << 5u) | (xd & 31u));
    }
    void lsr_x_imm(uint32_t xd, uint32_t xn, uint32_t sh) {
        emit(0xD340FC00u | ((sh & 63u) << 16u) | ((xn & 31u) << 5u) | (xd & 31u));
    }
    void ubfx_x(uint32_t xd, uint32_t xn, uint32_t lsb, uint32_t width) {
        const uint32_t imms = (lsb + width - 1u) & 63u;
        emit(0xD3400000u | ((lsb & 63u) << 16u) | (imms << 10u) | ((xn & 31u) << 5u) | (xd & 31u));
    }
    void ubfx_w(uint32_t wd, uint32_t wn, uint32_t lsb, uint32_t width) {
        const uint32_t imms = (lsb + width - 1u) & 31u;
        emit(0x53000000u | ((lsb & 31u) << 16u) | (imms << 10u) | ((wn & 31u) << 5u) | (wd & 31u));
    }
    void orr_x_lsl(uint32_t xd, uint32_t xn, uint32_t xm, uint32_t lsl_amt) {
        emit(0xAA000000u | ((xm & 31u) << 16u) | ((lsl_amt & 63u) << 10u) | ((xn & 31u) << 5u) | (xd & 31u));
    }
    void ldr_x_idx_lsl3(uint32_t xt, uint32_t xn, uint32_t xm) {
        emit(0xF8607800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (xt & 31u));
    }
    void str_x_idx_lsl3(uint32_t xt, uint32_t xn, uint32_t xm) {
        emit(0xF8207800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (xt & 31u));
    }
    void ldrb_w_idx(uint32_t wt, uint32_t xn, uint32_t xm) {
        emit(0x38606800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (wt & 31u));
    }
    void ldrh_w_idx(uint32_t wt, uint32_t xn, uint32_t xm) {
        emit(0x78606800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (wt & 31u));
    }
    void ldr_w_idx(uint32_t wt, uint32_t xn, uint32_t xm) {
        emit(0xB8606800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (wt & 31u));
    }
    void strb_w_idx(uint32_t wt, uint32_t xn, uint32_t xm) {
        emit(0x38206800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (wt & 31u));
    }
    void strh_w_idx(uint32_t wt, uint32_t xn, uint32_t xm) {
        emit(0x78206800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (wt & 31u));
    }
    void str_w_idx(uint32_t wt, uint32_t xn, uint32_t xm) {
        emit(0xB8206800u | ((xm & 31u) << 16u) | ((xn & 31u) << 5u) | (wt & 31u));
    }

    // Condition codes
    enum Cond : uint32_t {
        EQ = 0, NE = 1, CS = 2, CC = 3, MI = 4, PL = 5, VS = 6, VC = 7,
        HI = 8, LS = 9, GE = 10, LT = 11, GT = 12, LE = 13, AL = 14
    };
    void cset_w(uint32_t wd, Cond c) {
        emit(0x1A9F07E0u | (((static_cast<uint32_t>(c) ^ 1u) & 15u) << 12u) | (wd & 31u));
    }
    void csel_w(uint32_t wd, uint32_t wn, uint32_t wm, Cond c) {
        emit(0x1A800000u | ((wm & 31u) << 16u) | ((static_cast<uint32_t>(c) & 15u) << 12u) | ((wn & 31u) << 5u) | (wd & 31u));
    }

    size_t emit_cbz_w(uint32_t wt) {
        const size_t idx = pos_;
        emit(0x34000000u | (wt & 31u));
        return idx;
    }
    size_t emit_cbnz_w(uint32_t wt) {
        const size_t idx = pos_;
        emit(0x35000000u | (wt & 31u));
        return idx;
    }
    size_t emit_cbz_x(uint32_t xt) {
        const size_t idx = pos_;
        emit(0xB4000000u | (xt & 31u));
        return idx;
    }
    size_t emit_b() {
        const size_t idx = pos_;
        emit(0x14000000u);
        return idx;
    }
    void patch_cbz_w(size_t idx, uint32_t wt, size_t target_idx) {
        const int32_t off = static_cast<int32_t>(target_idx) - static_cast<int32_t>(idx);
        patch(idx, 0x34000000u | ((static_cast<uint32_t>(off) & 0x7FFFFu) << 5u) | (wt & 31u));
    }
    void patch_cbnz_w(size_t idx, uint32_t wt, size_t target_idx) {
        const int32_t off = static_cast<int32_t>(target_idx) - static_cast<int32_t>(idx);
        patch(idx, 0x35000000u | ((static_cast<uint32_t>(off) & 0x7FFFFu) << 5u) | (wt & 31u));
    }
    void patch_cbz_x(size_t idx, uint32_t xt, size_t target_idx) {
        const int32_t off = static_cast<int32_t>(target_idx) - static_cast<int32_t>(idx);
        patch(idx, 0xB4000000u | ((static_cast<uint32_t>(off) & 0x7FFFFu) << 5u) | (xt & 31u));
    }
    void patch_b(size_t idx, size_t target_idx) {
        const int32_t off = static_cast<int32_t>(target_idx) - static_cast<int32_t>(idx);
        patch(idx, 0x14000000u | (static_cast<uint32_t>(off) & 0x3FFFFFFu));
    }

    // Load/Store SH-2 registers from X19 (Sh2JitRegs*)
    void load_r(uint32_t wd, uint32_t sh_rn) { ldr_w_off(wd, kRegs, static_cast<uint32_t>(offsetof(Sh2JitRegs, r)) + sh_rn * 4u); }
    void store_r(uint32_t ws, uint32_t sh_rn) { str_w_off(ws, kRegs, static_cast<uint32_t>(offsetof(Sh2JitRegs, r)) + sh_rn * 4u); }
    void load_sr(uint32_t wd) { ldr_w_off(wd, kRegs, offsetof(Sh2JitRegs, sr)); }
    void store_sr(uint32_t ws) { str_w_off(ws, kRegs, offsetof(Sh2JitRegs, sr)); }
    void load_pr(uint32_t wd) { ldr_w_off(wd, kRegs, offsetof(Sh2JitRegs, pr)); }
    void store_pr(uint32_t ws) { str_w_off(ws, kRegs, offsetof(Sh2JitRegs, pr)); }
    void load_gbr(uint32_t wd) { ldr_w_off(wd, kRegs, offsetof(Sh2JitRegs, gbr)); }
    void store_gbr(uint32_t ws) { str_w_off(ws, kRegs, offsetof(Sh2JitRegs, gbr)); }
    void load_vbr(uint32_t wd) { ldr_w_off(wd, kRegs, offsetof(Sh2JitRegs, vbr)); }
    void store_vbr(uint32_t ws) { str_w_off(ws, kRegs, offsetof(Sh2JitRegs, vbr)); }
    void load_mach(uint32_t wd) { ldr_w_off(wd, kRegs, offsetof(Sh2JitRegs, mach)); }
    void store_mach(uint32_t ws) { str_w_off(ws, kRegs, offsetof(Sh2JitRegs, mach)); }
    void load_macl(uint32_t wd) { ldr_w_off(wd, kRegs, offsetof(Sh2JitRegs, macl)); }
    void store_macl(uint32_t ws) { str_w_off(ws, kRegs, offsetof(Sh2JitRegs, macl)); }

    // Set SR.T (bit 0) from AArch64 flags Cond (preserves upper SR bits in W2!)
    void set_t_from_cond(Cond c) {
        cset_w(1, c);
        load_sr(2);
        bic_w_1(2, 2);
        orr_w(2, 2, 1);
        store_sr(2);
    }

    // FastMem + C slow-path read (W0 = Saturn addr, returns value in W0)
    // size: 1, 2, 4; sign_ext: bool
    void emit_mem_read(uint32_t addr_reg, uint32_t dst_sh_reg, int size_bytes, bool sign_ext) {
        if (addr_reg != 0) mov_w(0, addr_reg);
        // Only cached [0x00000000..0x07FFFFFF] (top5 == 0) or uncached [0x20000000..0x27FFFFFF] (top5 == 4) may hit fast_r;
        // on-chip registers (0xFFFFFE00..0xFFFFFFFF) and cache array regions must route to slow path.
        ubfx_w(4, 0, 27, 5);
        const size_t br_top0 = emit_cbz_w(4);
        sub_w_imm(4, 4, 4u);
        const size_t br_top_bad = emit_cbnz_w(4);
        patch_cbz_w(br_top0, 4, count());

        // W1 = (addr & 0x07FFFFFF) >> 12
        ubfx_x(1, 0, 12, 15);
        ldr_x_off(2, kRegs, offsetof(Sh2JitRegs, fast_r));
        ldr_x_idx_lsl3(2, 2, 1); // X2 = fast_r[page]
        const size_t br_slow = emit_cbz_x(2);

        // Fast path: X3 = addr & 0xFFF (safe aligned for 2/4 by masking alignment bits)
        ubfx_x(3, 0, 0, 12);
        if (size_bytes == 1) {
            ldrb_w_idx(0, 2, 3);
            if (sign_ext) sxtb_w(0, 0);
        } else if (size_bytes == 2) {
            bic_w_1(3, 3);
            ldrh_w_idx(0, 2, 3);
            rev16_w(0, 0);
            if (sign_ext) sxth_w(0, 0);
        } else {
            // align down to 4 bytes: clear bit 0 and bit 1 cleanly via and_w_imm or ubfx
            ubfx_w(3, 3, 2, 10);
            lsl_w_imm(3, 3, 2);
            ldr_w_idx(0, 2, 3);
            rev32_w(0, 0);
        }
        const size_t br_done = emit_b();

        // Slow path: call helper_read*(sh2_ptr, addr)
        const size_t slow_idx = count();
        patch_cbnz_w(br_top_bad, 4, slow_idx);
        patch_cbz_x(br_slow, 2, slow_idx);
        mov_w(1, 0); // arg1 = addr
        ldr_x_off(0, kRegs, offsetof(Sh2JitRegs, sh2_ptr));
        const uint32_t h_off = (size_bytes == 1) ? offsetof(Sh2JitRegs, helper_read8)
                             : (size_bytes == 2) ? offsetof(Sh2JitRegs, helper_read16)
                                                 : offsetof(Sh2JitRegs, helper_read32);
        ldr_x_off(9, kRegs, h_off);
        blr(9);
        if (size_bytes == 1 && sign_ext) sxtb_w(0, 0);
        else if (size_bytes == 2 && sign_ext) sxth_w(0, 0);

        patch_b(br_done, count());
        store_r(0, dst_sh_reg);
    }

    // FastMem + C slow-path write (addr in W0, val in W1)
    void emit_mem_write(int size_bytes) {
        // Guard: only cached [0x00000000..0x07FFFFFF] or uncached [0x20000000..0x27FFFFFF] may hit fast_w
        ubfx_w(4, 0, 27, 5);
        const size_t br_top0 = emit_cbz_w(4);
        sub_w_imm(4, 4, 4u);
        const size_t br_top_bad = emit_cbnz_w(4);
        patch_cbz_w(br_top0, 4, count());

        ubfx_x(2, 0, 12, 15);
        ldr_x_off(3, kRegs, offsetof(Sh2JitRegs, fast_w));
        ldr_x_idx_lsl3(3, 3, 2); // X3 = fast_w[page]
        const size_t br_slow = emit_cbz_x(3);

        ubfx_x(4, 0, 0, 12);
        if (size_bytes == 1) {
            strb_w_idx(1, 3, 4);
        } else if (size_bytes == 2) {
            bic_w_1(4, 4);
            rev16_w(5, 1);
            strh_w_idx(5, 3, 4);
        } else {
            ubfx_w(4, 4, 2, 10);
            lsl_w_imm(4, 4, 2);
            rev32_w(5, 1);
            str_w_idx(5, 3, 4);
        }
        // Dirty-page write-invalidation tracking for physical WRAM pages (0..511)
        ubfx_w(4, 0, 12, 8);
        ubfx_w(5, 0, 26, 1);
        orr_w_lsl(4, 4, 5, 8);
        ldr_x_off(5, kRegs, offsetof(Sh2JitRegs, page_epochs));
        ldr_x_idx_lsl3(2, 5, 4);
        add_x_imm(2, 2, 1u);
        str_x_idx_lsl3(2, 5, 4);
        const size_t br_done = emit_b();

        const size_t slow_idx = count();
        patch_cbnz_w(br_top_bad, 4, slow_idx);
        patch_cbz_x(br_slow, 3, slow_idx);
        mov_w(2, 1); // arg2 = val
        mov_w(1, 0); // arg1 = addr
        ldr_x_off(0, kRegs, offsetof(Sh2JitRegs, sh2_ptr));
        const uint32_t h_off = (size_bytes == 1) ? offsetof(Sh2JitRegs, helper_write8)
                             : (size_bytes == 2) ? offsetof(Sh2JitRegs, helper_write16)
                                                 : offsetof(Sh2JitRegs, helper_write32);
        ldr_x_off(9, kRegs, h_off);
        blr(9);

        patch_b(br_done, count());
    }

private:
    uint32_t* buf_ = nullptr;
    size_t cap_ = 0;
    size_t pos_ = 0;
    bool overflow_ = false;
};

#endif // __aarch64__

} // namespace

uint32_t Sh2JitEngine::encode_a64_add_imm(uint32_t rd, uint32_t rn, uint32_t imm12) {
    return 0x11000000u | ((imm12 & 0xFFFu) << 10u) | ((rn & 31u) << 5u) | (rd & 31u);
}

uint32_t Sh2JitEngine::encode_a64_rev16(uint32_t rd, uint32_t rn) {
    return 0x5AC00400u | ((rn & 31u) << 5u) | (rd & 31u);
}

uint32_t Sh2JitEngine::encode_a64_rev32(uint32_t rd, uint32_t rn) {
    return 0x5AC00800u | ((rn & 31u) << 5u) | (rd & 31u);
}

uint32_t Sh2JitEngine::wram_phys_page(uint32_t masked_addr) noexcept {
    const uint32_t m = masked_addr & 0x07FFFFFFu;
    if ((m & 0x06000000u) == 0x06000000u) {
        return 256u + ((m >> 12u) & 0xFFu);
    }
    if ((m & 0x07F00000u) == 0x00200000u) {
        return (m >> 12u) & 0xFFu;
    }
    return kInvalidPhysPage;
}

uint64_t Sh2JitEngine::hash_code_bytes(const uint8_t* data, uint32_t len) {
    return hash_bytes(data, len);
}

bool Sh2JitEngine::is_block_valid(Sh2CompiledBlock& blk, uint32_t start_pc,
                                  const uint64_t* page_epochs, uint64_t& invalidations_out) {
    if (blk.fn == nullptr || blk.start_pc != start_pc || blk.host_code == nullptr) {
        return false;
    }
    if (blk.code_page < kWramPages && page_epochs != nullptr) {
        const uint64_t cur_epoch = page_epochs[blk.code_page];
        if (cur_epoch != blk.code_epoch) {
            if (hash_bytes(blk.host_code, blk.byte_len) != blk.code_hash) {
                ++invalidations_out;
                return false;
            }
            blk.code_epoch = cur_epoch;
        }
    }
    if (blk.host_lit != nullptr && blk.lit_len > 0 && blk.lit_page < kWramPages && page_epochs != nullptr) {
        const uint64_t cur_lit_epoch = page_epochs[blk.lit_page];
        if (cur_lit_epoch != blk.lit_epoch) {
            if (hash_bytes(blk.host_lit, blk.lit_len) != blk.lit_hash) {
                ++invalidations_out;
                return false;
            }
            blk.lit_epoch = cur_lit_epoch;
        }
    }
    return true;
}

Sh2JitEngine::Sh2JitEngine()
    : fast_r_(kFastPages, nullptr)
    , fast_w_(kFastPages, nullptr)
    , l1_cache_(kL1Slots) {}

Sh2JitEngine::~Sh2JitEngine() {
    shutdown();
}

void Sh2JitEngine::init(ymir::Saturn& saturn, size_t cache_mb) {
    shutdown();
    saturn_ = &saturn;
    page_epochs_ = saturn.mainBus.StormWramPageEpochsPtr();
    if (!page_epochs_) {
        fallback_page_epochs_.fill(0);
        page_epochs_ = fallback_page_epochs_.data();
    }

    // Populate 4 KiB FastMem host pointer map over 128 MiB masked address space
    if (fast_r_.size() != kFastPages) fast_r_.assign(kFastPages, nullptr); else std::fill(fast_r_.begin(), fast_r_.end(), nullptr);
    if (fast_w_.size() != kFastPages) fast_w_.assign(kFastPages, nullptr); else std::fill(fast_w_.begin(), fast_w_.end(), nullptr);

    // 0x00000000..0x0007FFFF: 512 KiB IPL ROM (read-only)
    for (uint32_t addr = 0; addr < 0x00080000u; addr += 4096u) {
        fast_r_[addr >> 12u] = saturn.mem.IPL.data() + addr;
    }
    // 0x00200000..0x002FFFFF: 1 MiB WRAM Low (read/write, mirrored across 0x0200000..0x02FFFFF? Ymir maps 0x0200000..0x02FFFFF)
    for (uint32_t addr = 0; addr < 0x00100000u; addr += 4096u) {
        const uint32_t page = (0x00200000u + addr) >> 12u;
        uint8_t* ptr = saturn.mem.WRAMLow.data() + addr;
        fast_r_[page] = ptr;
        fast_w_[page] = ptr;
    }
    // 0x06000000..0x07FFFFFF: 1 MiB WRAM High mirrored every 1 MiB across CS3
    for (uint32_t base = 0x06000000u; base < 0x08000000u; base += 0x00100000u) {
        for (uint32_t addr = 0; addr < 0x00100000u; addr += 4096u) {
            const uint32_t page = (base + addr) >> 12u;
            uint8_t* ptr = saturn.mem.WRAMHigh.data() + addr;
            fast_r_[page] = ptr;
            fast_w_[page] = ptr;
        }
    }

#if defined(__aarch64__)
    const size_t req_bytes = std::clamp<size_t>(cache_mb, 8u, 64u) * 1024u * 1024u;
    unsigned mode = RETRO_EXEC_MEM_MODE_UNAVAILABLE;
    void* rw = nullptr;
    void* rx = storm_jit_exec_mem_alloc(req_bytes, &mode, &rw);
    if (rx && rw && mode != RETRO_EXEC_MEM_MODE_UNAVAILABLE && mode != RETRO_EXEC_MEM_MODE_WX_TOGGLE) {
        auto* probe_rw = static_cast<uint32_t*>(rw);
        probe_rw[0] = 0x52800540u; // MOV W0, #42
        probe_rw[1] = 0xD65F03C0u; // RET
#if defined(__clang__) || defined(__GNUC__)
        __builtin___clear_cache(static_cast<char*>(rw), static_cast<char*>(rw) + 8);
        if (rx != rw) {
            __builtin___clear_cache(static_cast<char*>(rx), static_cast<char*>(rx) + 8);
        }
#endif
        using ProbeFn = int (*)();
        if (reinterpret_cast<ProbeFn>(rx)() == 42) {
            exec_base_ = rx;
            rw_base_ = rw;
            cache_bytes_ = req_bytes;
            write_offset_ = 0;
            dual_wx_ = (mode == RETRO_EXEC_MEM_MODE_DUAL_MAP);
            available_ = true;
        } else {
            storm_jit_exec_mem_free(rx, req_bytes);
            available_ = false;
        }
    } else {
        if (rx) {
            storm_jit_exec_mem_free(rx, req_bytes);
        }
        available_ = false;
    }
#else
    (void)cache_mb;
    available_ = false;
#endif
    stats_ = {};
    stats_.active = is_enabled();
    stats_.rw_dual_mode = dual_wx_;
    stats_.code_bytes_capacity = cache_bytes_;
}

void Sh2JitEngine::set_stv_rom(const uint8_t* rom_data, size_t rom_size) {
    constexpr uint32_t kStvCartBase = 0x02000000u;
    constexpr uint32_t kStvCartMaxBytes = 0x03000000u; // 48 MiB (0x02000000..0x04FFFFFF)
    // SAT-019: Strictly exclude the top 4 KiB page (0x04FFF000..0x04FFFFFF) from JIT fast_r_
    // so Sega 315-5881 decryption MMIO (0x04FFFFF0..0x04FFFFFF, used by Radiant Silvergun etc.)
    // ALWAYS traps cleanly through the SH-2 MMIO bus handler instead of reading raw ROM bytes!
    constexpr uint32_t kStvFastMemLimit = 0x02FFF000u;
    const size_t clamped_bytes = (rom_data && rom_size > 0)
        ? std::min<size_t>(rom_size, kStvFastMemLimit)
        : 0u;
    for (uint32_t off = 0; off < kStvCartMaxBytes; off += 4096u) {
        const uint32_t page = (kStvCartBase + off) >> 12u;
        if (off < kStvFastMemLimit && off + 4096u <= clamped_bytes) {
            fast_r_[page] = rom_data + off;
        } else {
            fast_r_[page] = nullptr;
        }
        fast_w_[page] = nullptr;
    }
    if (stats_.blocks_compiled > 0 || write_offset_ > 0) {
        flush_all();
    }
}

void Sh2JitEngine::shutdown() {
    if (exec_base_) {
        storm_jit_exec_mem_free(exec_base_, cache_bytes_);
    }
    exec_base_ = nullptr;
    rw_base_ = nullptr;
    cache_bytes_ = 0;
    write_offset_ = 0;
    available_ = false;
    if (fast_r_.size() != kFastPages) fast_r_.assign(kFastPages, nullptr); else std::fill(fast_r_.begin(), fast_r_.end(), nullptr);
    if (fast_w_.size() != kFastPages) fast_w_.assign(kFastPages, nullptr); else std::fill(fast_w_.begin(), fast_w_.end(), nullptr);
    for (auto& slot : l1_cache_) {
        slot = {};
    }
    page_epochs_ = nullptr;
    saturn_ = nullptr;
}

void Sh2JitEngine::flush_all() {
    for (auto& slot : l1_cache_) {
        slot = {};
    }
    write_offset_ = 0;
    ++stats_.invalidations;
    stats_.code_bytes_used = 0;
}

const uint8_t* Sh2JitEngine::resolve_read_ptr(uint32_t masked_addr) const {
    const uint32_t page = (masked_addr & 0x07FFFFFFu) >> 12u;
    const uint8_t* base = fast_r_[page];
    return base ? (base + (masked_addr & 0xFFFu)) : nullptr;
}

Sh2JitStats Sh2JitEngine::stats() const {
    Sh2JitStats s = stats_;
    s.active = is_enabled();
    s.rw_dual_mode = dual_wx_;
    s.code_bytes_used = write_offset_;
    s.code_bytes_capacity = cache_bytes_;
    return s;
}

#if defined(__aarch64__)

static bool emit_single_sh2_insn(A64Emitter& a, uint16_t op, uint32_t cur_pc,
                                 bool in_delay_slot, bool& ends_block,
                                 bool& has_delay_slot, uint32_t& branch_cycles,
                                 const uint8_t* (*resolve_ptr)(void*, uint32_t), void* rctx,
                                 uint64_t& out_lit_addr, uint32_t& out_lit_len) {
    const uint32_t n = (op >> 8u) & 0xFu;
    const uint32_t m = (op >> 4u) & 0xFu;
    const uint32_t d4 = op & 0xFu;
    const uint32_t i8 = op & 0xFFu;
    const int32_t si8 = static_cast<int8_t>(i8);

    switch (op >> 12u) {
    case 0x0: {
        if (op == 0x0009u) { // NOP
            return true;
        }
        if (op == 0x0008u) { // CLRT
            a.load_sr(0);
            a.bic_w_1(0, 0);
            a.store_sr(0);
            return true;
        }
        if (op == 0x0018u) { // SETT
            a.load_sr(0);
            a.orr_w_1(0, 0);
            a.store_sr(0);
            return true;
        }
        if (op == 0x0028u) { // CLRMAC
            a.mov_imm32(0, 0);
            a.store_mach(0);
            a.store_macl(0);
            return true;
        }
        if (!in_delay_slot && op == 0x000Bu) { // RTS
            a.load_pr(a.kNext);
            ends_block = true;
            has_delay_slot = true;
            branch_cycles = 2;
            return true;
        }
        if (op == 0x0019u) { // DIV0U (M=0, Q=0, T=0)
            a.load_sr(0);
            a.mov_imm32(1, ~0x301u);
            a.and_w(0, 0, 1);
            a.store_sr(0);
            return true;
        }
        if (!in_delay_slot && (op & 0x00FFu) == 0x0003u) { // BSRF Rm
            a.mov_imm32(1, cur_pc + 4u);
            a.store_pr(1);
            a.load_r(0, n);
            a.add_w(a.kNext, 0, 1);
            ends_block = true;
            has_delay_slot = true;
            branch_cycles = 2;
            return true;
        }
        if (!in_delay_slot && (op & 0x00FFu) == 0x0023u) { // BRAF Rm
            a.load_r(0, n);
            a.mov_imm32(1, cur_pc + 4u);
            a.add_w(a.kNext, 0, 1);
            ends_block = true;
            has_delay_slot = true;
            branch_cycles = 2;
            return true;
        }
        if ((op & 0x00FFu) == 0x0029u) { // MOVT Rn
            a.load_sr(0);
            a.and_w_1(0, 0);
            a.store_r(0, n);
            return true;
        }
        if ((op & 0x00FFu) == 0x0002u) { // STC SR, Rn
            a.load_sr(0);
            a.store_r(0, n);
            return true;
        }
        if ((op & 0x00FFu) == 0x0012u) { // STC GBR, Rn
            a.load_gbr(0);
            a.store_r(0, n);
            return true;
        }
        if ((op & 0x00FFu) == 0x0022u) { // STC VBR, Rn
            a.load_vbr(0);
            a.store_r(0, n);
            return true;
        }
        if ((op & 0x00FFu) == 0x000Au) { // STS MACH, Rn
            a.load_mach(0);
            a.store_r(0, n);
            return true;
        }
        if ((op & 0x00FFu) == 0x001Au) { // STS MACL, Rn
            a.load_macl(0);
            a.store_r(0, n);
            return true;
        }
        if ((op & 0x00FFu) == 0x002Au) { // STS PR, Rn
            a.load_pr(0);
            a.store_r(0, n);
            return true;
        }
        switch (op & 0xFu) {
        case 0x4: // MOV.B Rm, @(R0, Rn)
        case 0x5: // MOV.W Rm, @(R0, Rn)
        case 0x6: { // MOV.L Rm, @(R0, Rn)
            a.load_r(0, 0);
            a.load_r(1, n);
            a.add_w(0, 0, 1);
            a.load_r(1, m);
            const int sz = ((op & 0xFu) == 0x4) ? 1 : ((op & 0xFu) == 0x5) ? 2 : 4;
            a.emit_mem_write(sz);
            return true;
        }
        case 0xC: // MOV.B @(R0, Rm), Rn
        case 0xD: // MOV.W @(R0, Rm), Rn
        case 0xE: { // MOV.L @(R0, Rm), Rn
            a.load_r(0, 0);
            a.load_r(1, m);
            a.add_w(0, 0, 1);
            const int sz = ((op & 0xFu) == 0xC) ? 1 : ((op & 0xFu) == 0xD) ? 2 : 4;
            a.emit_mem_read(0, n, sz, sz != 4);
            return true;
        }
        case 0x7: { // MUL.L Rm, Rn -> MACL = Rm * Rn
            a.load_r(0, m);
            a.load_r(1, n);
            a.mul_w(0, 0, 1);
            a.store_macl(0);
            branch_cycles += 1;
            return true;
        }
        default:
            return false;
        }
    }
    case 0x1: { // MOV.L Rm, @(disp4, Rn)
        a.load_r(0, n);
        a.add_w_imm(0, 0, d4 * 4u);
        a.load_r(1, m);
        a.emit_mem_write(4);
        return true;
    }
    case 0x2: {
        switch (op & 0xFu) {
        case 0x0: case 0x1: case 0x2: { // MOV.B/W/L Rm, @Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.emit_mem_write((op & 3u) == 0 ? 1 : (op & 3u) == 1 ? 2 : 4);
            return true;
        }
        case 0x4: case 0x5: case 0x6: { // MOV.B/W/L Rm, @-Rn
            const int sz = (op & 3u) == 0 ? 1 : (op & 3u) == 1 ? 2 : 4;
            // Load Rm BEFORE overwriting Rn so Rm == Rn writes original pre-decrement value
            a.load_r(1, m);
            a.load_r(0, n);
            a.sub_w_imm(0, 0, static_cast<uint32_t>(sz));
            a.store_r(0, n);
            a.emit_mem_write(sz);
            return true;
        }
        case 0x7: { // DIV0S Rm, Rn
            a.load_r(0, m);
            a.lsr_w_imm(0, 0, 31);          // W0 = M
            a.load_r(1, n);
            a.lsr_w_imm(1, 1, 31);          // W1 = Q
            a.eor_w(2, 0, 1);               // W2 = T = M ^ Q
            a.load_sr(3);
            a.mov_imm32(4, ~0x301u);
            a.and_w(3, 3, 4);
            a.orr_w(3, 3, 2);
            a.orr_w_lsl(3, 3, 1, 8);
            a.orr_w_lsl(3, 3, 0, 9);
            a.store_sr(3);
            return true;
        }
        case 0x8: { // TST Rm, Rn
            a.load_r(0, m);
            a.load_r(1, n);
            a.tst_w(0, 1);
            a.set_t_from_cond(A64Emitter::EQ);
            return true;
        }
        case 0x9: { // AND Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.and_w(0, 0, 1);
            a.store_r(0, n);
            return true;
        }
        case 0xA: { // XOR Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.eor_w(0, 0, 1);
            a.store_r(0, n);
            return true;
        }
        case 0xB: { // OR Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.orr_w(0, 0, 1);
            a.store_r(0, n);
            return true;
        }
        case 0xD: { // XTRCT Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.lsr_w_imm(0, 0, 16);
            a.orr_w_lsl(0, 0, 1, 16);
            a.store_r(0, n);
            return true;
        }
        case 0xE: { // MULU.W Rm, Rn
            a.load_r(0, m);
            a.load_r(1, n);
            a.uxth_w(0, 0);
            a.uxth_w(1, 1);
            a.mul_w(0, 0, 1);
            a.store_macl(0);
            return true;
        }
        case 0xF: { // MULS.W Rm, Rn
            a.load_r(0, m);
            a.load_r(1, n);
            a.sxth_w(0, 0);
            a.sxth_w(1, 1);
            a.mul_w(0, 0, 1);
            a.store_macl(0);
            return true;
        }
        default:
            return false;
        }
    }
    case 0x3: {
        switch (op & 0xFu) {
        case 0x0: // CMP/EQ Rm, Rn
        case 0x2: // CMP/HS Rm, Rn
        case 0x3: // CMP/GE Rm, Rn
        case 0x6: // CMP/HI Rm, Rn
        case 0x7: { // CMP/GT Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.cmp_w(0, 1);
            const auto c = ((op & 0xFu) == 0x0) ? A64Emitter::EQ
                         : ((op & 0xFu) == 0x2) ? A64Emitter::CS
                         : ((op & 0xFu) == 0x3) ? A64Emitter::GE
                         : ((op & 0xFu) == 0x6) ? A64Emitter::HI
                                                : A64Emitter::GT;
            a.set_t_from_cond(c);
            return true;
        }
        case 0x4: { // DIV1 Rm, Rn
            a.load_r(0, n);
            a.load_sr(2);
            a.lsr_w_imm(3, 0, 31);          // W3 = Q_init
            a.and_w_1(4, 2);                // W4 = oldT
            a.lsl_w_imm(0, 0, 1);
            a.orr_w(0, 0, 4);               // W0 = prevVal = (R[n] << 1) | oldT
            if (m == n) {
                a.mov_w(1, 0);
            } else {
                a.load_r(1, m);
            }
            a.ubfx_w(4, 2, 8, 1);           // W4 = oldQ
            a.ubfx_w(5, 2, 9, 1);           // W5 = M
            a.eor_w(6, 4, 5);               // W6 = oldQ ^ M (0=sub, 1=add)
            a.sub_w(7, 0, 1);
            a.cmp_w(7, 0);
            a.cset_w(8, A64Emitter::HI);
            a.add_w(9, 0, 1);
            a.cmp_w(9, 0);
            a.cset_w(10, A64Emitter::CC);
            a.cmp_w_0(6);
            a.csel_w(7, 7, 9, A64Emitter::EQ);
            a.csel_w(8, 8, 10, A64Emitter::EQ);
            a.store_r(7, n);
            a.eor_w(3, 3, 8);               // W3 = Q_init ^ wrap
            a.eor_w(4, 3, 5);               // W4 = Q_new = Q_init ^ wrap ^ M
            a.eor_w_1(3, 3);                // W3 = T_new = !(Q_init ^ wrap)
            a.mov_imm32(0, ~0x101u);
            a.and_w(2, 2, 0);
            a.orr_w(2, 2, 3);
            a.orr_w_lsl(2, 2, 4, 8);
            a.store_sr(2);
            return true;
        }
        case 0x5: { // DMULU.L Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.umull_x(0, 0, 1);
            a.store_macl(0);
            a.lsr_x_imm(1, 0, 32);
            a.store_mach(1);
            branch_cycles += 1;
            return true;
        }
        case 0xD: { // DMULS.L Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.smull_x(0, 0, 1);
            a.store_macl(0);
            a.lsr_x_imm(1, 0, 32);
            a.store_mach(1);
            branch_cycles += 1;
            return true;
        }
        case 0x8: { // SUB Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.sub_w(0, 0, 1);
            a.store_r(0, n);
            return true;
        }
        case 0xA: { // SUBC Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.load_sr(2);
            a.and_w_1(3, 2);
            a.sub_x(0, 0, 1);
            a.sub_x(0, 0, 3);
            a.store_r(0, n);
            a.lsr_x_imm(1, 0, 63);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0xB: { // SUBV Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.subs_w(0, 0, 1);
            a.store_r(0, n);
            a.set_t_from_cond(A64Emitter::VS);
            return true;
        }
        case 0xC: { // ADD Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.add_w(0, 0, 1);
            a.store_r(0, n);
            return true;
        }
        case 0xE: { // ADDC Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.load_sr(2);
            a.and_w_1(3, 2);
            a.add_x(0, 0, 1);
            a.add_x(0, 0, 3);
            a.store_r(0, n);
            a.lsr_x_imm(1, 0, 32);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0xF: { // ADDV Rm, Rn
            a.load_r(0, n);
            a.load_r(1, m);
            a.adds_w(0, 0, 1);
            a.store_r(0, n);
            a.set_t_from_cond(A64Emitter::VS);
            return true;
        }
        default:
            return false;
        }
    }
    case 0x4: {
        const uint32_t low8 = op & 0xFFu;
        if (!in_delay_slot && low8 == 0x2Bu) { // JMP @Rm
            a.load_r(a.kNext, n);
            ends_block = true;
            has_delay_slot = true;
            branch_cycles = 2;
            return true;
        }
        if (!in_delay_slot && low8 == 0x0Bu) { // JSR @Rm
            a.mov_imm32(0, cur_pc + 4u);
            a.store_pr(0);
            a.load_r(a.kNext, n);
            ends_block = true;
            has_delay_slot = true;
            branch_cycles = 2;
            return true;
        }
        switch (low8) {
        case 0x00u: // SHLL Rn (shifts MSB into T)
        case 0x20u: { // SHAL Rn (identical to SHLL)
            a.load_r(0, n);
            a.lsr_w_imm(1, 0, 31);
            a.lsl_w_imm(0, 0, 1);
            a.store_r(0, n);
            a.load_sr(2);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0x01u: { // SHLR Rn (shifts LSB into T)
            a.load_r(0, n);
            a.and_w_1(1, 0);
            a.lsr_w_imm(0, 0, 1);
            a.store_r(0, n);
            a.load_sr(2);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0x04u: { // ROTL Rn
            a.load_r(0, n);
            a.lsr_w_imm(1, 0, 31);
            a.ror_w_imm(0, 0, 31);
            a.store_r(0, n);
            a.load_sr(2);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0x05u: { // ROTR Rn
            a.load_r(0, n);
            a.and_w_1(1, 0);
            a.ror_w_imm(0, 0, 1);
            a.store_r(0, n);
            a.load_sr(2);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0x24u: { // ROTCL Rn
            a.load_r(0, n);
            a.load_sr(2);
            a.and_w_1(3, 2);
            a.lsr_w_imm(1, 0, 31);
            a.lsl_w_imm(0, 0, 1);
            a.orr_w(0, 0, 3);
            a.store_r(0, n);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0x25u: { // ROTCR Rn
            a.load_r(0, n);
            a.load_sr(2);
            a.and_w_1(3, 2);
            a.and_w_1(1, 0);
            a.lsr_w_imm(0, 0, 1);
            a.orr_w_lsl(0, 0, 3, 31);
            a.store_r(0, n);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0x08u: // SHLL2
        case 0x18u: // SHLL8
        case 0x28u: { // SHLL16
            const uint32_t sh = (low8 == 0x08u) ? 2u : (low8 == 0x18u) ? 8u : 16u;
            a.load_r(0, n);
            a.lsl_w_imm(0, 0, sh);
            a.store_r(0, n);
            return true;
        }
        case 0x09u: // SHLR2
        case 0x19u: // SHLR8
        case 0x29u: { // SHLR16
            const uint32_t sh = (low8 == 0x09u) ? 2u : (low8 == 0x19u) ? 8u : 16u;
            a.load_r(0, n);
            a.lsr_w_imm(0, 0, sh);
            a.store_r(0, n);
            return true;
        }
        case 0x21u: { // SHAR Rn
            a.load_r(0, n);
            a.and_w_1(1, 0);
            a.asr_w_imm(0, 0, 1);
            a.store_r(0, n);
            a.load_sr(2);
            a.bic_w_1(2, 2);
            a.orr_w(2, 2, 1);
            a.store_sr(2);
            return true;
        }
        case 0x10u: { // DT Rn
            a.load_r(0, n);
            a.sub_w_imm(0, 0, 1);
            a.store_r(0, n);
            a.cmp_w_0(0);
            a.set_t_from_cond(A64Emitter::EQ);
            return true;
        }
        case 0x11u: { // CMP/PZ Rn
            a.load_r(0, n);
            a.cmp_w_0(0);
            a.set_t_from_cond(A64Emitter::GE);
            return true;
        }
        case 0x15u: { // CMP/PL Rn
            a.load_r(0, n);
            a.cmp_w_0(0);
            a.set_t_from_cond(A64Emitter::GT);
            return true;
        }
        case 0x0Eu: // LDC Rm, SR -> interpreter fallback so 1-instruction IRQ inhibition is honored
            return false;
        case 0x1Eu: // LDC Rm, GBR
        case 0x2Eu: // LDC Rm, VBR
        case 0x0Au: // LDS Rm, MACH
        case 0x1Au: // LDS Rm, MACL
        case 0x2Au: { // LDS Rm, PR
            a.load_r(0, n);
            if (low8 == 0x1Eu) a.store_gbr(0);
            else if (low8 == 0x2Eu) a.store_vbr(0);
            else if (low8 == 0x0Au) a.store_mach(0);
            else if (low8 == 0x1Au) a.store_macl(0);
            else a.store_pr(0);
            return true;
        }
        case 0x26u: { // LDS.L @Rm+, PR
            a.load_r(0, n);
            a.add_w_imm(5, 0, 4);
            a.store_r(5, n);
            // Guard: only cached [0x00000000..0x07FFFFFF] (top5 == 0) or uncached [0x20000000..0x27FFFFFF] (top5 == 4)
            a.ubfx_w(4, 0, 27, 5);
            const size_t br_top0 = a.emit_cbz_w(4);
            a.sub_w_imm(4, 4, 4u);
            const size_t br_top_bad = a.emit_cbnz_w(4);
            a.patch_cbz_w(br_top0, 4, a.count());
            // Fast path read 32-bit into temp and store_pr
            a.ubfx_x(1, 0, 12, 15);
            a.ldr_x_off(2, a.kRegs, offsetof(Sh2JitRegs, fast_r));
            a.ldr_x_idx_lsl3(2, 2, 1);
            const size_t br_slow = a.emit_cbz_x(2);
            a.ubfx_x(3, 0, 0, 12);
            a.ubfx_w(3, 3, 2, 10);
            a.lsl_w_imm(3, 3, 2);
            a.ldr_w_idx(0, 2, 3);
            a.rev32_w(0, 0);
            const size_t br_done = a.emit_b();
            const size_t slow_idx = a.count();
            a.patch_cbnz_w(br_top_bad, 4, slow_idx);
            a.patch_cbz_x(br_slow, 2, slow_idx);
            a.mov_w(1, 0);
            a.ldr_x_off(0, a.kRegs, offsetof(Sh2JitRegs, sh2_ptr));
            a.ldr_x_off(9, a.kRegs, offsetof(Sh2JitRegs, helper_read32));
            a.blr(9);
            a.patch_b(br_done, a.count());
            a.store_pr(0);
            return true;
        }
        case 0x22u: { // STS.L PR, @-Rn
            a.load_r(0, n);
            a.sub_w_imm(0, 0, 4);
            a.store_r(0, n);
            a.load_pr(1);
            a.emit_mem_write(4);
            return true;
        }
        default:
            return false;
        }
    }
    case 0x5: { // MOV.L @(disp4, Rm), Rn
        a.load_r(0, m);
        a.add_w_imm(0, 0, d4 * 4u);
        a.emit_mem_read(0, n, 4, false);
        return true;
    }
    case 0x6: {
        switch (op & 0xFu) {
        case 0x0: case 0x1: case 0x2: { // MOV.B/W/L @Rm, Rn
            const int sz = (op & 3u) == 0 ? 1 : (op & 3u) == 1 ? 2 : 4;
            a.load_r(0, m);
            a.emit_mem_read(0, n, sz, sz != 4);
            return true;
        }
        case 0x3: { // MOV Rm, Rn
            a.load_r(0, m);
            a.store_r(0, n);
            return true;
        }
        case 0x4: case 0x5: case 0x6: { // MOV.B/W/L @Rm+, Rn
            const int sz = (op & 3u) == 0 ? 1 : (op & 3u) == 1 ? 2 : 4;
            a.load_r(0, m);
            if (m != n) {
                a.add_w_imm(1, 0, static_cast<uint32_t>(sz));
                a.store_r(1, m);
            } else {
                // If Rm == Rn, increment only if load didn't overwrite? SH-2 spec writes loaded value to Rn (overwriting)
            }
            a.emit_mem_read(0, n, sz, sz != 4);
            return true;
        }
        case 0x7: { // NOT Rm, Rn
            a.load_r(0, m);
            a.mvn_w(0, 0);
            a.store_r(0, n);
            return true;
        }
        case 0x8: { // SWAP.B Rm, Rn
            a.load_r(0, m);
            a.rev16_w(1, 0);
            a.ubfx_w(1, 1, 0, 16);
            a.lsr_w_imm(2, 0, 16);
            a.lsl_w_imm(2, 2, 16);
            a.orr_w(0, 2, 1);
            a.store_r(0, n);
            return true;
        }
        case 0x9: { // SWAP.W Rm, Rn
            a.load_r(0, m);
            a.ror_w_imm(0, 0, 16);
            a.store_r(0, n);
            return true;
        }
        case 0xB: { // NEG Rm, Rn
            a.load_r(1, m);
            a.sub_w(0, a.kZero, 1);
            a.store_r(0, n);
            return true;
        }
        case 0xC: { // EXTU.B Rm, Rn
            a.load_r(0, m);
            a.uxtb_w(0, 0);
            a.store_r(0, n);
            return true;
        }
        case 0xD: { // EXTU.W Rm, Rn
            a.load_r(0, m);
            a.uxth_w(0, 0);
            a.store_r(0, n);
            return true;
        }
        case 0xE: { // EXTS.B Rm, Rn
            a.load_r(0, m);
            a.sxtb_w(0, 0);
            a.store_r(0, n);
            return true;
        }
        case 0xF: { // EXTS.W Rm, Rn
            a.load_r(0, m);
            a.sxth_w(0, 0);
            a.store_r(0, n);
            return true;
        }
        default:
            return false;
        }
    }
    case 0x7: { // ADD #imm, Rn
        a.load_r(0, n);
        if (si8 >= 0) {
            a.add_w_imm(0, 0, static_cast<uint32_t>(si8));
        } else {
            a.sub_w_imm(0, 0, static_cast<uint32_t>(-si8));
        }
        a.store_r(0, n);
        return true;
    }
    case 0x8: {
        const uint32_t sub = (op >> 8u) & 0xFu;
        if (sub == 0x0u) { // MOV.B R0, @(disp4, Rm)
            a.load_r(0, m);
            a.add_w_imm(0, 0, d4);
            a.load_r(1, 0);
            a.emit_mem_write(1);
            return true;
        }
        if (sub == 0x1u) { // MOV.W R0, @(disp4, Rm)
            a.load_r(0, m);
            a.add_w_imm(0, 0, d4 * 2u);
            a.load_r(1, 0);
            a.emit_mem_write(2);
            return true;
        }
        if (sub == 0x4u) { // MOV.B @(disp4, Rm), R0
            a.load_r(0, m);
            a.add_w_imm(0, 0, d4);
            a.emit_mem_read(0, 0, 1, true);
            return true;
        }
        if (sub == 0x5u) { // MOV.W @(disp4, Rm), R0
            a.load_r(0, m);
            a.add_w_imm(0, 0, d4 * 2u);
            a.emit_mem_read(0, 0, 2, true);
            return true;
        }
        if (sub == 0x8u) { // CMP/EQ #imm, R0
            a.load_r(0, 0);
            a.mov_imm32(1, static_cast<uint32_t>(si8));
            a.cmp_w(0, 1);
            a.set_t_from_cond(A64Emitter::EQ);
            return true;
        }
        if (!in_delay_slot && (sub == 0x9u || sub == 0xBu || sub == 0xDu || sub == 0xFu)) {
            // BT (89), BF (8B), BT/S (8D), BF/S (8F)
            const bool is_bt = (sub == 0x9u || sub == 0xDu);
            const bool ds = (sub == 0xDu || sub == 0xFu);
            const uint32_t taken_pc = cur_pc + 4u + static_cast<uint32_t>(si8 * 2);
            const uint32_t fallthrough_pc = cur_pc + (ds ? 4u : 2u);
            a.load_sr(0);
            a.tst_w_1(0);
            a.mov_imm32(1, taken_pc);
            a.mov_imm32(2, fallthrough_pc);
            a.csel_w(a.kNext, 1, 2, is_bt ? A64Emitter::NE : A64Emitter::EQ);
            ends_block = true;
            has_delay_slot = ds;
            branch_cycles = ds ? 2 : 2;
            return true;
        }
        return false;
    }
    case 0x9: { // MOV.W @(disp8, PC), Rn (only constant-fold ROM literals; WRAM literals load live)
        if (in_delay_slot) return false;
        const uint32_t lit = (cur_pc + 4u) + i8 * 2u;
        const uint32_t lit_m = lit & 0x07FFFFFFu;
        const bool is_const_rom = (lit_m < 0x00200000u) || (lit_m >= 0x02000000u && lit_m < 0x04FFF000u);
        const uint8_t* ptr = is_const_rom ? resolve_ptr(rctx, lit) : nullptr;
        if (ptr) {
            const int32_t val = static_cast<int16_t>(read_be16(ptr));
            a.mov_imm32(0, static_cast<uint32_t>(val));
            a.store_r(0, n);
        } else {
            a.mov_imm32(0, lit);
            a.emit_mem_read(0, n, 2, true);
        }
        return true;
    }
    case 0xA: { // BRA disp12
        if (in_delay_slot) return false;
        int32_t d12 = static_cast<int32_t>(op & 0xFFFu);
        if (d12 & 0x800) d12 |= ~0xFFF;
        const uint32_t target = cur_pc + 4u + static_cast<uint32_t>(d12 * 2);
        a.mov_imm32(a.kNext, target);
        ends_block = true;
        has_delay_slot = true;
        branch_cycles = 2;
        return true;
    }
    case 0xB: { // BSR disp12
        if (in_delay_slot) return false;
        int32_t d12 = static_cast<int32_t>(op & 0xFFFu);
        if (d12 & 0x800) d12 |= ~0xFFF;
        const uint32_t target = cur_pc + 4u + static_cast<uint32_t>(d12 * 2);
        a.mov_imm32(0, cur_pc + 4u);
        a.store_pr(0);
        a.mov_imm32(a.kNext, target);
        ends_block = true;
        has_delay_slot = true;
        branch_cycles = 2;
        return true;
    }
    case 0xC: {
        const uint32_t sub = (op >> 8u) & 0xFu;
        if (sub == 0x7u) { // MOVA @(disp8, PC), R0
            if (in_delay_slot) return false;
            const uint32_t target = ((cur_pc + 4u) & ~3u) + i8 * 4u;
            a.mov_imm32(0, target);
            a.store_r(0, 0);
            return true;
        }
        if (sub == 0x8u) { // TST #imm, R0
            a.load_r(0, 0);
            a.mov_imm32(1, i8);
            a.tst_w(0, 1);
            a.set_t_from_cond(A64Emitter::EQ);
            return true;
        }
        if (sub == 0x9u) { // AND #imm, R0
            a.load_r(0, 0);
            a.mov_imm32(1, i8);
            a.and_w(0, 0, 1);
            a.store_r(0, 0);
            return true;
        }
        if (sub == 0xAu) { // XOR #imm, R0
            a.load_r(0, 0);
            a.mov_imm32(1, i8);
            a.eor_w(0, 0, 1);
            a.store_r(0, 0);
            return true;
        }
        if (sub == 0xBu) { // OR #imm, R0
            a.load_r(0, 0);
            a.mov_imm32(1, i8);
            a.orr_w(0, 0, 1);
            a.store_r(0, 0);
            return true;
        }
        if (sub <= 0x2u) { // MOV.B/W/L R0, @(disp8, GBR)
            const int sz = (sub == 0) ? 1 : (sub == 1) ? 2 : 4;
            a.load_gbr(0);
            a.add_w_imm(0, 0, i8 * static_cast<uint32_t>(sz));
            a.load_r(1, 0);
            a.emit_mem_write(sz);
            return true;
        }
        if (sub >= 0x4u && sub <= 0x6u) { // MOV.B/W/L @(disp8, GBR), R0
            const int sz = (sub == 4) ? 1 : (sub == 5) ? 2 : 4;
            a.load_gbr(0);
            a.add_w_imm(0, 0, i8 * static_cast<uint32_t>(sz));
            a.emit_mem_read(0, 0, sz, sz != 4);
            return true;
        }
        return false;
    }
    case 0xD: { // MOV.L @(disp8, PC), Rn (only constant-fold ROM literals; WRAM literals load live)
        if (in_delay_slot) return false;
        const uint32_t lit = ((cur_pc + 4u) & ~3u) + i8 * 4u;
        const uint32_t lit_m = lit & 0x07FFFFFFu;
        const bool is_const_rom = (lit_m < 0x00200000u) || (lit_m >= 0x02000000u && lit_m < 0x04FFF000u);
        const uint8_t* ptr = is_const_rom ? resolve_ptr(rctx, lit) : nullptr;
        if (ptr) {
            const uint32_t val = read_be32(ptr);
            a.mov_imm32(0, val);
            a.store_r(0, n);
        } else {
            a.mov_imm32(0, lit);
            a.emit_mem_read(0, n, 4, false);
        }
        return true;
    }
    case 0xE: { // MOV #imm, Rn
        a.mov_imm32(0, static_cast<uint32_t>(si8));
        a.store_r(0, n);
        return true;
    }
    default:
        return false;
    }
}

#endif // __aarch64__

bool Sh2JitEngine::compile_block(uint32_t start_pc, Sh2CompiledBlock& out_block) {
#if defined(__aarch64__)
    if (!available_) return false;
    const uint8_t* code_ptr = resolve_read_ptr(start_pc);
    if (!code_ptr) return false;

    // Ensure scratch buffer room; reset cache cleanly when near full
    constexpr size_t kMaxBlockBytes = 4096u;
    if (write_offset_ + kMaxBlockBytes > cache_bytes_) {
        flush_all();
    }

    const size_t start_off = (write_offset_ + 15u) & ~size_t(15u);
    auto* rw_insns = reinterpret_cast<uint32_t*>(static_cast<uint8_t*>(rw_base_) + start_off);
    auto* rx_insns = reinterpret_cast<uint32_t*>(static_cast<uint8_t*>(exec_base_) + start_off);

    A64Emitter a(rw_insns, kMaxBlockBytes / 4u);
    // Clean prologue preserving X19, X20, X21, X30
    a.stp_pre(19, 20, -32);
    a.stp_pre(21, 30, -16);
    a.mov_x(a.kRegs, 0);
    a.mov_imm32(a.kCyc, 0);

    uint32_t cur_pc = start_pc;
    uint32_t cycles = 0;
    uint16_t insns = 0;
    uint32_t byte_len = 0;
    uint64_t lit_addr = 0;
    uint32_t lit_len = 0;
    bool next_pc_written = false;

    auto resolve_cb = [](void* self, uint32_t addr) -> const uint8_t* {
        return static_cast<Sh2JitEngine*>(self)->resolve_read_ptr(addr);
    };

    const uint32_t page_end = (start_pc & ~0xFFFu) + 4096u;
    const uint16_t max_insns = max_block_insns_;

    while (insns < max_insns && cur_pc + 2u <= page_end) {
        const uint8_t* op_ptr = resolve_read_ptr(cur_pc);
        if (!op_ptr) break;
        const uint16_t op = read_be16(op_ptr);

        bool ends_block = false;
        bool has_delay_slot = false;
        uint32_t extra_cycles = 0;
        uint64_t tmp_lit_addr = 0;
        uint32_t tmp_lit_len = 0;

        // If this instruction is a branch with a delay slot, verify delay slot is readable BEFORE emitting branch
        if (has_delay_slot) {
            (void)has_delay_slot;
        }
        const size_t saved_pos = a.count();
        if (!emit_single_sh2_insn(a, op, cur_pc, false, ends_block, has_delay_slot, extra_cycles,
                                  resolve_cb, this, tmp_lit_addr, tmp_lit_len)) {
            break;
        }

        if (ends_block && has_delay_slot) {
            const uint8_t* ds_ptr = (cur_pc + 4u <= page_end) ? resolve_read_ptr(cur_pc + 2u) : nullptr;
            if (!ds_ptr) {
                // Rollback branch if delay slot crosses page/MMIO boundary
                a = A64Emitter(rw_insns, kMaxBlockBytes / 4u);
                (void)saved_pos;
                return false;
            }
        }

        if (tmp_lit_len > 0 && lit_len == 0) {
            lit_addr = tmp_lit_addr;
            lit_len = tmp_lit_len;
        } else if (tmp_lit_len > 0) {
            const uint32_t lo = std::min<uint32_t>(static_cast<uint32_t>(lit_addr), static_cast<uint32_t>(tmp_lit_addr));
            const uint32_t hi = std::max<uint32_t>(static_cast<uint32_t>(lit_addr) + lit_len, static_cast<uint32_t>(tmp_lit_addr) + tmp_lit_len);
            if (hi - lo <= 1024u) {
                lit_addr = lo;
                lit_len = hi - lo;
            }
        }

        cycles += 1u + extra_cycles;
        ++insns;
        byte_len += 2u;
        cur_pc += 2u;

        if (ends_block) {
            next_pc_written = true;
            if (has_delay_slot) {
                const uint8_t* ds_ptr = resolve_read_ptr(cur_pc);
                if (!ds_ptr) return false;
                const uint16_t ds_op = read_be16(ds_ptr);
                bool ds_end = false, ds_has_ds = false;
                uint32_t ds_extra = 0;
                uint64_t ds_la = 0;
                uint32_t ds_ll = 0;
                if (!emit_single_sh2_insn(a, ds_op, cur_pc, true, ds_end, ds_has_ds, ds_extra,
                                          resolve_cb, this, ds_la, ds_ll)) {
                    return false;
                }
                cycles += 1u + ds_extra;
                ++insns;
                byte_len += 2u;
                cur_pc += 2u;
            }
            break;
        }
    }

    if (insns == 0 || !a.ok()) {
        return false;
    }

    if (!next_pc_written) {
        a.mov_imm32(a.kNext, cur_pc);
    }
    // Pack X0 = ((uint64_t)W21 << 32) | W20 (next_pc in high 32, cycles in low 32)
    a.mov_imm32(a.kCyc, cycles);
    a.mov_w(0, a.kCyc);
    a.orr_x_lsl(0, 0, a.kNext, 32);

    a.ldp_post(21, 30, 16);
    a.ldp_post(19, 20, 32);
    a.ret();

    if (!a.ok()) {
        return false;
    }

    const size_t emitted_bytes = a.count() * 4u;
#if defined(__clang__) || defined(__GNUC__)
    __builtin___clear_cache(reinterpret_cast<char*>(rw_insns),
                            reinterpret_cast<char*>(rw_insns) + emitted_bytes);
    if (exec_base_ != rw_base_) {
        __builtin___clear_cache(reinterpret_cast<char*>(rx_insns),
                                reinterpret_cast<char*>(rx_insns) + emitted_bytes);
    }
#endif

    write_offset_ = start_off + ((emitted_bytes + 15u) & ~size_t(15u));

    out_block.fn = reinterpret_cast<uint64_t (*)(Sh2JitRegs*)>(rx_insns);
    out_block.start_pc = start_pc;
    out_block.byte_len = byte_len;
    out_block.host_code = code_ptr;
    out_block.code_hash = hash_bytes(code_ptr, byte_len);
    out_block.code_page = wram_phys_page(start_pc);
    out_block.code_epoch = (out_block.code_page < kWramPages && page_epochs_) ? page_epochs_[out_block.code_page] : 0ull;
    out_block.lit_addr = lit_addr;
    out_block.lit_len = lit_len;
    out_block.host_lit = (lit_len > 0) ? resolve_read_ptr(static_cast<uint32_t>(lit_addr)) : nullptr;
    out_block.lit_hash = (out_block.host_lit && lit_len > 0) ? hash_bytes(out_block.host_lit, lit_len) : 0u;
    out_block.lit_page = (lit_len > 0) ? wram_phys_page(static_cast<uint32_t>(lit_addr)) : kInvalidPhysPage;
    out_block.lit_epoch = (out_block.lit_page < kWramPages && page_epochs_) ? page_epochs_[out_block.lit_page] : 0ull;
    out_block.cycles = std::max<uint32_t>(1u, cycles);
    out_block.insn_count = insns;

    ++stats_.blocks_compiled;
    stats_.insns_translated += insns;
    return true;
#else
    (void)start_pc;
    (void)out_block;
    return false;
#endif
}

uint64_t Sh2JitEngine::run(ymir::sh2::SH2& sh2, uint64_t max_cycles) {
    if (!enabled_ || !available_ || max_cycles == 0) {
        return 0;
    }

    auto& probe = sh2.GetProbe();
    Sh2JitRegs regs{};
    regs.r = probe.R();
    regs.pr = probe.PR();
    regs.sr = probe.SR().u32;
    regs.gbr = probe.GBR();
    regs.vbr = probe.VBR();
    regs.mach = probe.MAC().H;
    regs.macl = probe.MAC().L;
    regs.pc = probe.PC();
    regs.sh2_ptr = &sh2;
    regs.fast_r = fast_r_.data();
    regs.fast_w = fast_w_.data();
    regs.helper_read8 = reinterpret_cast<void*>(&sh2_bus_read8_trampoline);
    regs.helper_read16 = reinterpret_cast<void*>(&sh2_bus_read16_trampoline);
    regs.helper_read32 = reinterpret_cast<void*>(&sh2_bus_read32_trampoline);
    regs.helper_write8 = reinterpret_cast<void*>(&sh2_bus_write8_trampoline);
    regs.helper_write16 = reinterpret_cast<void*>(&sh2_bus_write16_trampoline);
    regs.helper_write32 = reinterpret_cast<void*>(&sh2_bus_write32_trampoline);
    regs.page_epochs = page_epochs_ ? page_epochs_ : fallback_page_epochs_.data();

    uint64_t total_cycles = 0;

    while (total_cycles < max_cycles) {
        const uint32_t pc = regs.pc;
        // Do not execute HLE BIOS stub vectors via JIT; let HLE intercept or interpreter handle them
        const uint32_t masked_pc = pc & 0x07FFFFFFu;
        if (masked_pc >= 0x00000300u && masked_pc < 0x00000600u) {
            break;
        }
        // Only run cacheable/uncached WRAM/IPL spaces in JIT
        const uint32_t area = pc >> 29u;
        if (area != 0u && area != 1u) {
            break;
        }
        const uint32_t start_pc = pc & 0x27FFFFFFu;

        const size_t slot_idx = (start_pc >> 1u) & (kL1Slots - 1u);
        Sh2CompiledBlock& blk = l1_cache_[slot_idx];

        const bool hit = is_block_valid(blk, start_pc, regs.page_epochs, stats_.invalidations);

        if (!hit) {
            if (!compile_block(start_pc, blk)) {
                ++stats_.fallbacks;
                break;
            }
        }

        const uint64_t reset_epoch0 = sh2.StormResetEpoch();
        const uint64_t res = blk.fn(&regs);
        if (sh2.StormResetEpoch() != reset_epoch0) {
            // Slow-path MMIO write reset the CPU mid-block; do not overwrite reset state with stale regs
            return total_cycles;
        }
        const uint32_t block_cycles = static_cast<uint32_t>(res & 0xFFFFFFFFu);
        regs.pc = static_cast<uint32_t>(res >> 32u);
        total_cycles += block_cycles;
        ++stats_.blocks_executed;

        // Sync SR (recomputing pending IRQ state) before StormCanRunJit
        sh2.StormSyncSR(regs.sr);
        if (!sh2.StormCanRunJit()) {
            break;
        }
    }

    if (total_cycles > 0) {
        probe.R() = regs.r;
        probe.PR() = regs.pr;
        probe.SR().u32 = regs.sr;
        probe.GBR() = regs.gbr;
        probe.VBR() = regs.vbr;
        probe.MAC().H = regs.mach;
        probe.MAC().L = regs.macl;
        probe.PC() = regs.pc;
        probe.RefillPipeline();
    }

    return total_cycles;
}

} // namespace storm::jit

namespace storm {

STORM_SATURN_API bool storm_test_sh2_smc_invalidation() {
    auto sat = std::make_unique<ymir::Saturn>();
    auto& bus = sat->mainBus;
    uint64_t* epochs = bus.StormWramPageEpochsPtr();
    if (!epochs) return false;

    const uint32_t code_pc = 0x06004000u;
    const uint32_t phys_page = storm::jit::Sh2JitEngine::wram_phys_page(code_pc);
    if (phys_page != 260u) return false;
    if (storm::jit::Sh2JitEngine::wram_phys_page(0x07104000u) != phys_page) return false;
    if (storm::jit::Sh2JitEngine::wram_phys_page(0x00201000u) != 1u) return false;
    if (storm::jit::Sh2JitEngine::wram_phys_page(0x00000000u) != 0xFFFFFFFFu) return false;

    // Write SH-2 NOP; RTS; NOP into WRAMHigh
    bus.Write<uint16>(code_pc + 0u, 0x0009u);
    bus.Write<uint16>(code_pc + 2u, 0x000Bu);
    bus.Write<uint16>(code_pc + 4u, 0x0009u);

    auto dummy_fn = +[](storm::jit::Sh2JitRegs*) -> uint64_t { return 1ull; };
    const uint8_t* code_ptr = sat->mem.WRAMHigh.data() + 0x4000u;

    storm::jit::Sh2CompiledBlock blk{};
    blk.fn = dummy_fn;
    blk.start_pc = code_pc;
    blk.byte_len = 6u;
    blk.host_code = code_ptr;
    blk.code_hash = storm::jit::Sh2JitEngine::hash_code_bytes(code_ptr, blk.byte_len);
    blk.code_page = phys_page;
    blk.code_epoch = epochs[phys_page];

    uint64_t inv = 0;
    // 1. Clean cached hit (epoch matches, no re-hashing needed)
    if (!storm::jit::Sh2JitEngine::is_block_valid(blk, code_pc, epochs, inv) || inv != 0) {
        return false;
    }

    // 2. Write to unrelated data on the same 4 KiB page via mirror address (0x07104800)
    const uint64_t epoch_before = epochs[phys_page];
    bus.Write<uint32>(0x07104800u, 0x12345678u);
    if (epochs[phys_page] == epoch_before) return false;
    if (!storm::jit::Sh2JitEngine::is_block_valid(blk, code_pc, epochs, inv) || inv != 0) {
        return false;
    }
    if (blk.code_epoch != epochs[phys_page]) return false;

    // 3. Self-modifying write to the actual compiled block bytes
    bus.Write<uint16>(code_pc + 0u, 0x0008u); // CLRT overwrites NOP
    if (storm::jit::Sh2JitEngine::is_block_valid(blk, code_pc, epochs, inv) || inv != 1) {
        return false;
    }

    // 4. Poke path (cheats / debugger / storm_saturn_write_memory) also marks page dirty
    blk.code_hash = storm::jit::Sh2JitEngine::hash_code_bytes(code_ptr, blk.byte_len);
    blk.code_epoch = epochs[phys_page];
    bus.Poke<uint16>(code_pc + 2u, 0x0009u);
    if (storm::jit::Sh2JitEngine::is_block_valid(blk, code_pc, epochs, inv) || inv != 2) {
        return false;
    }

    return true;
}

STORM_SATURN_API bool storm_test_sh2_jit_semantics() {
    auto init_sat_cpu = [](ymir::Saturn& sat, uint32_t pc, const std::vector<uint16_t>& ops) {
        auto& bus = sat.mainBus;
        auto& sh2 = sat.masterSH2;
        auto& p = sh2.GetProbe();
        for (size_t i = 0; i < ops.size(); ++i) {
            bus.Write<uint16>(pc + static_cast<uint32_t>(i * 2u), ops[i]);
        }
        p.PC() = pc;
        p.SR().u32 = 0x00000000u;
        p.PR() = 0u;
        p.MAC().H = 0u;
        p.MAC().L = 0u;
        for (uint32_t& reg : p.R()) reg = 0u;
        p.RefillPipeline();
    };

    // 1. MOV.B/W/L Rm, @-Rn when Rm == Rn must store the PRE-decrement value
    {
        auto sat = std::make_unique<ymir::Saturn>();
        const uint32_t pc = 0x06004100u;
        const std::vector<uint16_t> ops = {
            0x2006u, // MOV.L R0, @-R0
            0x2115u, // MOV.W R1, @-R1
            0x2224u, // MOV.B R2, @-R2
            0x0009u, // NOP
        };
        init_sat_cpu(*sat, pc, ops);
        auto& p = sat->masterSH2.GetProbe();
        p.R()[0] = 0x06008010u;
        p.R()[1] = 0x06008020u;
        p.R()[2] = 0x06008035u;
        for (int i = 0; i < 3; ++i) {
            sat->masterSH2.StormInterpreterStep();
        }
        if (p.R()[0] != 0x0600800Cu) return false;
        if (sat->mainBus.Read<uint32>(0x0600800Cu) != 0x06008010u) return false;
        if (p.R()[1] != 0x0600801Eu) return false;
        if (sat->mainBus.Read<uint16>(0x0600801Eu) != 0x8020u) return false;
        if (p.R()[2] != 0x06008034u) return false;
        if (sat->mainBus.Read<uint8>(0x06008034u) != 0x35u) return false;

#if defined(__aarch64__)
        auto sat_jit = std::make_unique<ymir::Saturn>();
        storm::jit::Sh2JitEngine jit;
        jit.init(*sat_jit, 4u);
        jit.set_enabled(true);
        if (jit.is_enabled()) {
            init_sat_cpu(*sat_jit, pc, ops);
            auto& jp = sat_jit->masterSH2.GetProbe();
            jp.R()[0] = 0x06008010u;
            jp.R()[1] = 0x06008020u;
            jp.R()[2] = 0x06008035u;
            sat_jit->mainBus.Write<uint16>(pc + 6u, 0x000Bu); // RTS to terminate block cleanly
            sat_jit->mainBus.Write<uint16>(pc + 8u, 0x0009u); // NOP delay slot
            jp.PR() = pc + 10u;
            jit.run(sat_jit->masterSH2, 16u);
            if (jp.R()[0] != 0x0600800Cu) return false;
            if (sat_jit->mainBus.Read<uint32>(0x0600800Cu) != 0x06008010u) return false;
            if (jp.R()[1] != 0x0600801Eu) return false;
            if (sat_jit->mainBus.Read<uint16>(0x0600801Eu) != 0x8020u) return false;
            if (jp.R()[2] != 0x06008034u) return false;
            if (sat_jit->mainBus.Read<uint8>(0x06008034u) != 0x35u) return false;
        }
#endif
    }

    // 2. LDC Rm, SR must inhibit interrupts for 1 instruction (and force JIT fallback)
    {
        auto sat = std::make_unique<ymir::Saturn>();
        const uint32_t pc = 0x06004200u;
        const std::vector<uint16_t> ops = {
            0x400Eu, // LDC R0, SR
            0x0009u, // NOP
        };
        init_sat_cpu(*sat, pc, ops);
        sat->masterSH2.GetProbe().R()[0] = 0x000000F0u;
        sat->masterSH2.StormInterpreterStep();
        if (sat->masterSH2.GetProbe().SR().ILevel != 0xFu) return false;
        if (sat->masterSH2.StormCanRunJit()) return false;

#if defined(__aarch64__)
        auto sat_jit = std::make_unique<ymir::Saturn>();
        storm::jit::Sh2JitEngine jit;
        jit.init(*sat_jit, 4u);
        jit.set_enabled(true);
        if (jit.is_enabled()) {
            init_sat_cpu(*sat_jit, pc, ops);
            sat_jit->masterSH2.GetProbe().R()[0] = 0x000000F0u;
            const uint64_t cyc = jit.run(sat_jit->masterSH2, 16u);
            if (cyc != 0u || jit.stats().fallbacks == 0u) return false;
        }
#endif
    }

    // 3. Newly added ALU/Shift/Rotate/XTRCT/DIV/BRAF/BSRF instruction parity check
    {
        const uint32_t pc = 0x06004300u;
        const std::vector<uint16_t> ops = {
            0x4108u, // SHLL2 R1
            0x4109u, // SHLR2 R1
            0x4218u, // SHLL8 R2
            0x4219u, // SHLR8 R2
            0x4328u, // SHLL16 R3
            0x4329u, // SHLR16 R3
            0x4420u, // SHAL R4
            0x4504u, // ROTL R5
            0x4505u, // ROTR R5
            0x4624u, // ROTCL R6
            0x4725u, // ROTCR R7
            0x389Eu, // ADDC R9, R8
            0x3ABFu, // ADDV R11, R10
            0x3CDAu, // SUBC R13, R12
            0x3E7Bu, // SUBV R7, R14
            0x212Du, // XTRCT R2, R1
            0x0019u, // DIV0U
            0x2AB7u, // DIV0S R11, R10
            0x3A24u, // DIV1 R2, R10
            0x0009u, // NOP
        };

        auto run_case = [&](ymir::Saturn& s, bool use_jit) -> bool {
            init_sat_cpu(s, pc, ops);
            auto& p = s.masterSH2.GetProbe();
            p.SR().u32 = 0x00000001u; // T = 1
            p.R()[1]  = 0x12345678u;
            p.R()[2]  = 0x89ABCDEFu;
            p.R()[3]  = 0xCAFEBABEu;
            p.R()[4]  = 0x80000001u;
            p.R()[5]  = 0x80000003u;
            p.R()[6]  = 0x40000001u;
            p.R()[7]  = 0x00000003u; // LSB=1 so ROTCR sets SR.T=1 before ADDC
            p.R()[8]  = 0xFFFFFFFFu;
            p.R()[9]  = 0x00000001u;
            p.R()[10] = 0x7FFFFFF0u;
            p.R()[11] = 0x00000020u;
            p.R()[12] = 0x00000000u;
            p.R()[13] = 0x00000001u;
            p.R()[14] = 0x80000000u;

            if (use_jit) {
#if defined(__aarch64__)
                storm::jit::Sh2JitEngine jit;
                jit.init(s, 4u);
                jit.set_enabled(true);
                if (!jit.is_enabled()) return false;
                s.mainBus.Write<uint16>(pc + static_cast<uint32_t>(ops.size() * 2u), 0x000Bu); // RTS
                s.mainBus.Write<uint16>(pc + static_cast<uint32_t>((ops.size() + 1u) * 2u), 0x0009u);
                p.PR() = pc + 0x100u;
                jit.run(s.masterSH2, 64u);
                return jit.stats().blocks_compiled > 0u;
#else
                return false;
#endif
            } else {
                for (size_t i = 0; i < ops.size(); ++i) {
                    s.masterSH2.StormInterpreterStep();
                }
                return true;
            }
        };

        auto sat_ref = std::make_unique<ymir::Saturn>();
        if (!run_case(*sat_ref, false)) return false;
        const auto& rp = sat_ref->masterSH2.GetProbe();
        // Verify interpreter expected values (sanity check on XTRCT/ADDC/ADDV/SUBC)
        if (rp.R()[3] != 0x0000BABEu) return false; // SHLL16+SHLR16 clears high 16 bits
        if (rp.R()[8] != 0x00000001u) return false; // 0xFFFFFFFF + 1 + T(1) == 1

#if defined(__aarch64__)
        auto sat_jit = std::make_unique<ymir::Saturn>();
        if (!run_case(*sat_jit, true)) return false;
        const auto& jp = sat_jit->masterSH2.GetProbe();
        for (int i = 0; i < 16; ++i) {
            if (jp.R()[i] != rp.R()[i]) return false;
        }
        if ((jp.SR().u32 & 0x3F3u) != (rp.SR().u32 & 0x3F3u)) return false;
#endif
    }

    // 4. BRAF / BSRF delay-slot target calculation
    {
        const uint32_t pc = 0x06004400u;
        const std::vector<uint16_t> ops = {
            0x0103u, // BSRF R1 -> PR = pc + 4, target = pc + 4 + R1
            0x7204u, // ADD #4, R2 (delay slot)
            0x0009u, // NOP (skipped)
            0x0009u, // target at pc + 4 + 4
        };
        auto sat = std::make_unique<ymir::Saturn>();
        init_sat_cpu(*sat, pc, ops);
        auto& p = sat->masterSH2.GetProbe();
        p.R()[1] = 4u;
        sat->masterSH2.StormInterpreterStep(); // executes BSRF R1 (enters delay slot)
        sat->masterSH2.StormInterpreterStep(); // executes ADD #4, R2 in delay slot -> jumps to pc+8
        if (p.PR() != pc + 4u) return false;
        if (p.PC() != pc + 8u) return false;
        if (p.R()[2] != 4u) return false;

#if defined(__aarch64__)
        auto sat_jit = std::make_unique<ymir::Saturn>();
        storm::jit::Sh2JitEngine jit;
        jit.init(*sat_jit, 4u);
        jit.set_enabled(true);
        if (jit.is_enabled()) {
            init_sat_cpu(*sat_jit, pc, ops);
            sat_jit->mainBus.Write<uint16>(pc + 8u, 0x0223u); // BRAF R2 (relative from pc+12)
            sat_jit->mainBus.Write<uint16>(pc + 10u, 0x7301u); // ADD #1, R3 (delay slot)
            auto& jp = sat_jit->masterSH2.GetProbe();
            jp.R()[1] = 4u;
            jit.run(sat_jit->masterSH2, 16u);
            if (jp.PR() != pc + 4u) return false;
            if (jp.R()[2] != 4u || jp.R()[3] != 1u) return false;
            if (jp.PC() != (pc + 12u + 4u)) return false;
        }
#endif
    }

    return true;
}

} // namespace storm

