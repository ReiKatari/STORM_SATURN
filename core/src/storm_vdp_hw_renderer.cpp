#include "storm_vdp_hw_renderer.hpp"

#include <ymir/util/data_ops.hpp>

#include <algorithm>
#include <cmath>
#include <cstring>

namespace storm::vdp {
namespace {

using CmdType = ymir::vdp::VDP1Command::CommandType;

inline uint32_t xrgb_to_rgba_le(uint32_t xrgb) {
    // Ymir Color888 stores r in [7:0], g in [15:8], b in [23:16] (already RGBA8888 LE).
    return (xrgb & 0x00FFFFFFu) | 0xFF000000u;
}

inline uint32_t rgb555_to_rgba_le(uint16_t c) {
    const uint8_t r = static_cast<uint8_t>(((c & 0x001Fu) << 3u) | ((c & 0x001Cu) >> 2u));
    const uint8_t g = static_cast<uint8_t>((((c >> 5u) & 0x001Fu) << 3u) | (((c >> 5u) & 0x001Cu) >> 2u));
    const uint8_t b = static_cast<uint8_t>((((c >> 10u) & 0x001Fu) << 3u) | (((c >> 10u) & 0x001Cu) >> 2u));
    return static_cast<uint32_t>(r) |
           (static_cast<uint32_t>(g) << 8u) |
           (static_cast<uint32_t>(b) << 16u) |
           0xFF000000u;
}

inline uint32_t blend_rgba(uint32_t dst, uint32_t src, int alpha_num, int alpha_den) {
    const int sr = static_cast<int>(src & 0xFFu);
    const int sg = static_cast<int>((src >> 8u) & 0xFFu);
    const int sb = static_cast<int>((src >> 16u) & 0xFFu);
    const int dr = static_cast<int>(dst & 0xFFu);
    const int dg = static_cast<int>((dst >> 8u) & 0xFFu);
    const int db = static_cast<int>((dst >> 16u) & 0xFFu);
    const int inv = alpha_den - alpha_num;
    const uint32_t r = static_cast<uint32_t>((sr * alpha_num + dr * inv) / alpha_den);
    const uint32_t g = static_cast<uint32_t>((sg * alpha_num + dg * inv) / alpha_den);
    const uint32_t b = static_cast<uint32_t>((sb * alpha_num + db * inv) / alpha_den);
    return r | (g << 8u) | (b << 16u) | 0xFF000000u;
}

inline uint32_t apply_gouraud_rgba(uint32_t src, int gr, int gg, int gb) {
    int r = static_cast<int>(src & 0xFFu) + gr;
    int g = static_cast<int>((src >> 8u) & 0xFFu) + gg;
    int b = static_cast<int>((src >> 16u) & 0xFFu) + gb;
    r = std::clamp(r, 0, 255);
    g = std::clamp(g, 0, 255);
    b = std::clamp(b, 0, 255);
    return static_cast<uint32_t>(r) | (static_cast<uint32_t>(g) << 8u) |
           (static_cast<uint32_t>(b) << 16u) | 0xFF000000u;
}

inline int16_t sign_ext_13(uint16_t v) {
    v &= 0x1FFFu;
    if (v & 0x1000u) v |= 0xE000u;
    return static_cast<int16_t>(v);
}

struct GouraudVertex {
    int dr = 0, dg = 0, db = 0;
};

} // namespace

StormHybridVDPRenderer::StormHybridVDPRenderer(
    ymir::vdp::VDPState& state,
    const ymir::vdp::config::VDP2DebugRender& debug_opts,
    const ymir::vdp::config::VDP2AccessPatternsConfig& access_cfg,
    FrameOutputFn out_cb)
    : IVDPRenderer(ymir::vdp::VDPRendererType::Custom)
    , state_(state)
    , out_cb_(std::move(out_cb)) {
    sw_ = std::make_unique<ymir::vdp::SoftwareVDPRenderer>(state, debug_opts, access_cfg);
    sw_->SwCallbacks.FrameComplete = ::util::MakeClassMemberOptionalCallback<&StormHybridVDPRenderer::on_sw_frame_complete>(this);
}

void StormHybridVDPRenderer::set_hw_config(const HwRendererConfig& cfg) {
    std::lock_guard<std::mutex> lock(cmds_mu_);
    cfg_ = cfg;
    if (sw_) {
        const bool hw_upscale = (cfg_.resolution_scale > 1 || cfg_.widescreen_16_9);
        // ALWAYS keep VDP1 threaded at 1x native scale; keep VDP1 synchronous during upscaled HW
        // compositing to avoid cross-thread VRAM races. Always keep VDP2 synchronous to eliminate
        // the SoftwareVDPRenderer m_state.state2 data race.
        sw_->EnableThreadedVDP1(!hw_upscale);
        sw_->EnableThreadedVDP2(false);
        sw_->EnableThreadedDeinterlacer(false);
        ymir::vdp::config::Enhancements enh = m_enhancements;
        enh.transparentMeshes = cfg_.transparent_mesh;
        enh.deinterlace = cfg_.deinterlace;
        sw_->ConfigureEnhancements(enh);
    }
}

void StormHybridVDPRenderer::set_output_callback(FrameOutputFn cb) {
    out_cb_ = std::move(cb);
}

void StormHybridVDPRenderer::UpdateEnhancements() {
    if (sw_) {
        sw_->ConfigureEnhancements(m_enhancements);
    }
}

void StormHybridVDPRenderer::Reset(bool hard) {
    {
        std::lock_guard<std::mutex> lock(cmds_mu_);
        draw_cmds_.clear();
        display_cmds_.clear();
        local_x_ = 0;
        local_y_ = 0;
        sys_x0_ = 0;
        sys_y0_ = 0;
        sys_x1_ = 511;
        sys_y1_ = 255;
        usr_x0_ = 0;
        usr_y0_ = 0;
        usr_x1_ = 511;
        usr_y1_ = 255;
    }
    if (sw_) {
        sw_->Callbacks = Callbacks;
        sw_->Reset(hard);
    }
}

void StormHybridVDPRenderer::VDP2SetResolution(uint32 h, uint32 v, bool exclusive) {
    if (sw_) {
        sw_->Callbacks = Callbacks;
        sw_->VDP2SetResolution(h, v, exclusive);
    }
}

void StormHybridVDPRenderer::VDP1BeginFrame() {
    if (sw_) {
        sw_->Callbacks = Callbacks;
        sw_->VDP1BeginFrame();
    }
    std::lock_guard<std::mutex> lock(cmds_mu_);
    local_x_ = 0;
    local_y_ = 0;
    sys_x0_ = 0;
    sys_y0_ = 0;
    sys_x1_ = 511;
    sys_y1_ = 255;
    usr_x0_ = 0;
    usr_y0_ = 0;
    usr_x1_ = 511;
    usr_y1_ = 255;
    if (cfg_.resolution_scale > 1 || cfg_.widescreen_16_9) {
        draw_cmds_.clear();
        draw_cmds_.reserve(512);
    }
}

void StormHybridVDPRenderer::VDP1SwapFramebuffer() {
    if (sw_) {
        sw_->Callbacks = Callbacks;
        sw_->VDP1SwapFramebuffer();
    }
    std::lock_guard<std::mutex> lock(cmds_mu_);
    if (cfg_.resolution_scale > 1 || cfg_.widescreen_16_9) {
        display_cmds_.swap(draw_cmds_);
    } else if (!display_cmds_.empty()) {
        display_cmds_.clear();
    }
}

void StormHybridVDPRenderer::VDP1EndFrame() {
    if (sw_) {
        sw_->Callbacks = Callbacks;
        sw_->VDP1EndFrame();
    }
}

void StormHybridVDPRenderer::VDP2EndFrame() {
    if (sw_) {
        sw_->Callbacks = Callbacks;
        sw_->VDP2EndFrame();
    }
}

void StormHybridVDPRenderer::VDP1ExecuteCommand(uint32 cmdAddress, ymir::vdp::VDP1Command::Control control) {
    if (cfg_.resolution_scale > 1 || cfg_.widescreen_16_9) {
        std::lock_guard<std::mutex> lock(cmds_mu_);
        const auto read_cmd16 = [&](uint32_t off) -> uint16_t {
            return state_.mem1.ReadVRAM<uint16_t>(cmdAddress + off);
        };
        const CmdType type = control.command;
        if (type == CmdType::SystemClipping) {
            sys_x0_ = 0;
            sys_y0_ = 0;
            sys_x1_ = sign_ext_13(read_cmd16(0x14u));
            sys_y1_ = sign_ext_13(read_cmd16(0x16u));
        } else if (type == CmdType::UserClipping || type == CmdType::UserClippingAlt) {
            usr_x0_ = sign_ext_13(read_cmd16(0x0Cu));
            usr_y0_ = sign_ext_13(read_cmd16(0x0Eu));
            usr_x1_ = sign_ext_13(read_cmd16(0x14u));
            usr_y1_ = sign_ext_13(read_cmd16(0x16u));
        } else if (type == CmdType::SetLocalCoordinates) {
            local_x_ = sign_ext_13(read_cmd16(0x0Cu));
            local_y_ = sign_ext_13(read_cmd16(0x0Eu));
        } else if (draw_cmds_.size() < 16384u) {
            RecordedVdp1Cmd cmd{};
            cmd.type = type;
            cmd.flip_h = control.flipH != 0;
            cmd.flip_v = control.flipV != 0;
            cmd.zoom_point = static_cast<uint8_t>(control.zoomPoint);
            cmd.draw_mode = read_cmd16(0x04u);
            cmd.color_word = read_cmd16(0x06u);
            cmd.src_addr_raw = read_cmd16(0x08u);
            cmd.size_word = read_cmd16(0x0Au);
            cmd.xa = sign_ext_13(read_cmd16(0x0Cu));
            cmd.ya = sign_ext_13(read_cmd16(0x0Eu));
            cmd.xb = sign_ext_13(read_cmd16(0x10u));
            cmd.yb = sign_ext_13(read_cmd16(0x12u));
            cmd.xc = sign_ext_13(read_cmd16(0x14u));
            cmd.yc = sign_ext_13(read_cmd16(0x16u));
            cmd.xd = sign_ext_13(read_cmd16(0x18u));
            cmd.yd = sign_ext_13(read_cmd16(0x1Au));
            cmd.gouraud_addr_raw = read_cmd16(0x1Cu);
            cmd.local_x = local_x_;
            cmd.local_y = local_y_;
            cmd.sys_x0 = sys_x0_;
            cmd.sys_y0 = sys_y0_;
            cmd.sys_x1 = sys_x1_;
            cmd.sys_y1 = sys_y1_;
            cmd.usr_x0 = usr_x0_;
            cmd.usr_y0 = usr_y0_;
            cmd.usr_x1 = usr_x1_;
            cmd.usr_y1 = usr_y1_;
            draw_cmds_.push_back(cmd);
        }
    }
    sw_->VDP1ExecuteCommand(cmdAddress, control);
}

uint32_t StormHybridVDPRenderer::sample_vdp1_texel(const RecordedVdp1Cmd& cmd, int tex_x, int tex_y, bool& transparent) const {
    const uint16_t color_mode = (cmd.draw_mode >> 3u) & 7u;
    const bool transp_disable = (cmd.draw_mode & (1u << 6u)) != 0;
    const bool end_code_enabled = (cmd.draw_mode & (1u << 7u)) == 0;
    const uint32_t src_addr = static_cast<uint32_t>(cmd.src_addr_raw) << 3u;
    const uint32_t tex_w = std::max<uint32_t>(8u, ((cmd.size_word >> 8u) & 0x3Fu) << 3u);
    const uint32_t tex_h = std::max<uint32_t>(1u, cmd.size_word & 0xFFu);

    const uint32_t tx = static_cast<uint32_t>(std::clamp<int>(tex_x, 0, static_cast<int>(tex_w) - 1));
    const uint32_t ty = static_cast<uint32_t>(std::clamp<int>(tex_y, 0, static_cast<int>(tex_h) - 1));
    const uint32_t idx = ty * tex_w + tx;

    const uint32_t cram_mode = state_.regs2.vramControl.colorRAMMode;
    auto cram_color = [&](uint32_t cram_idx) -> uint32_t {
        if (cram_mode >= 2u) {
            const uint32_t c32 = state_.mem2.ReadCRAM<uint32_t>((cram_idx & 0x3FFu) * 4u);
            return xrgb_to_rgba_le(c32);
        }
        const uint32_t mask = (cram_mode == 0u) ? 0x3FFu : 0x7FFu;
        const uint16_t c15 = state_.mem2.ReadCRAM<uint16_t>((cram_idx & mask) * 2u);
        return rgb555_to_rgba_le(c15);
    };

    switch (color_mode) {
    case 0: { // 4 bpp bank mode
        const uint8_t b = state_.mem1.ReadVRAM<uint8_t>(src_addr + (idx >> 1u));
        const uint32_t pix = (idx & 1u) ? (b & 0x0Fu) : (b >> 4u);
        if ((pix == 0 && !transp_disable) || (end_code_enabled && pix == 0x0Fu)) { transparent = true; return 0; }
        transparent = false;
        return cram_color((cmd.color_word & 0xFFF0u) | pix);
    }
    case 1: { // 4 bpp CLUT mode
        const uint8_t b = state_.mem1.ReadVRAM<uint8_t>(src_addr + (idx >> 1u));
        const uint32_t pix = (idx & 1u) ? (b & 0x0Fu) : (b >> 4u);
        if ((pix == 0 && !transp_disable) || (end_code_enabled && pix == 0xFFu)) { transparent = true; return 0; }
        const uint32_t lut_addr = (static_cast<uint32_t>(cmd.color_word) << 3u) + pix * 2u;
        if (end_code_enabled && pix == 0x0Fu) { transparent = true; return 0; }
        const uint16_t c15 = state_.mem1.ReadVRAM<uint16_t>(lut_addr);
        if (c15 == 0 && !transp_disable) { transparent = true; return 0; }
        transparent = false;
        return (c15 & 0x8000u) ? rgb555_to_rgba_le(c15) : cram_color(c15);
    }
    case 2: // 8 bpp 64 colors
    case 3: // 8 bpp 128 colors
    case 4: { // 8 bpp 256 colors
        const uint8_t pix = state_.mem1.ReadVRAM<uint8_t>(src_addr + idx);
        if (pix == 0 && !transp_disable) { transparent = true; return 0; }
        const uint32_t mask = (color_mode == 2) ? 0xFFC0u : (color_mode == 3) ? 0xFF80u : 0xFF00u;
        transparent = false;
        return cram_color((cmd.color_word & mask) | pix);
    }
    case 5: { // 16 bpp RGB555
        const uint16_t c15 = state_.mem1.ReadVRAM<uint16_t>(src_addr + idx * 2u);
        if (((c15 & 0x8000u) == 0 && !transp_disable) || (end_code_enabled && c15 == 0x7FFFu)) { transparent = true; return 0; }
        transparent = false;
        return rgb555_to_rgba_le(c15);
    }
    case 6:
    case 7:
    default:
        transparent = true;
        return 0;
    }
}

void StormHybridVDPRenderer::composite_hw_frame(const uint32_t* base_xrgb, int base_w, int base_h, const HwRendererConfig& cfg) {
    if (!base_xrgb || base_w <= 0 || base_h <= 0 || !out_cb_) return;

    const int req_scale = std::clamp(cfg.resolution_scale, 1, 8);
    const float out_aspect = cfg.widescreen_16_9 ? (16.0f / 9.0f) : (4.0f / 3.0f);

    // Preserve mobile GPU memory/bandwidth ceilings while delivering crisp 2x..8x internal resolution
    int raw_out_h = base_h * req_scale;
    int raw_out_w = cfg.widescreen_16_9
                        ? static_cast<int>(std::lroundf(static_cast<float>(raw_out_h) * (16.0f / 9.0f)))
                        : base_w * req_scale;
    if (raw_out_w > 1920 || raw_out_h > 1440) {
        const float shrink = std::min(1920.0f / static_cast<float>(raw_out_w), 1440.0f / static_cast<float>(raw_out_h));
        raw_out_w = std::max(base_w, static_cast<int>(std::lroundf(static_cast<float>(raw_out_w) * shrink)));
        raw_out_h = std::max(base_h, static_cast<int>(std::lroundf(static_cast<float>(raw_out_h) * shrink)));
    }
    const int out_w = (raw_out_w + 1) & ~1;
    const int out_h = (raw_out_h + 1) & ~1;

    hw_rgba_.resize(static_cast<size_t>(out_w) * static_cast<size_t>(out_h));

    // Step 1: Build VDP2/base upscaled canvas (bilinear 2x..8x; clean black pillarbox outside 4:3 in 16:9)
    const float sx_total = static_cast<float>(out_w) / static_cast<float>(base_w);
    const float sy_total = static_cast<float>(out_h) / static_cast<float>(base_h);
    const float inv_sx_total = 1.0f / sx_total;
    const float inv_sy_total = 1.0f / sy_total;
    const float center_4_3_w = static_cast<float>(out_h) * (4.0f / 3.0f);
    const float geo_scale_x = cfg.widescreen_16_9
                                  ? (center_4_3_w / static_cast<float>(base_w))
                                  : sx_total;
    const float inv_geo_scale_x = 1.0f / geo_scale_x;
    const float center_src_x = static_cast<float>(base_w) * 0.5f;
    const float center_dst_x = static_cast<float>(out_w) * 0.5f;
    const float max_src_x = static_cast<float>(base_w - 1);
    const float pillar_hi_x = static_cast<float>(base_w) - 0.5f;

    for (int y = 0; y < out_h; ++y) {
        const float src_yf = (static_cast<float>(y) + 0.5f) * inv_sy_total - 0.5f;
        const int y0 = std::clamp(static_cast<int>(std::floorf(src_yf)), 0, base_h - 1);
        const int y1 = std::min(y0 + 1, base_h - 1);
        const float fy = std::clamp(src_yf - static_cast<float>(y0), 0.0f, 1.0f);
        uint32_t* dst_row = &hw_rgba_[static_cast<size_t>(y) * out_w];
        const uint32_t* row0 = base_xrgb + static_cast<size_t>(y0) * base_w;
        const uint32_t* row1 = base_xrgb + static_cast<size_t>(y1) * base_w;

        for (int x = 0; x < out_w; ++x) {
            float src_xf = 0.0f;
            if (cfg.widescreen_16_9) {
                const float raw_xf = (static_cast<float>(x) + 0.5f - center_dst_x) * inv_geo_scale_x + center_src_x - 0.5f;
                if (raw_xf < -0.5f || raw_xf > pillar_hi_x) {
                    // Clean opaque black pillarbox outside 4:3 VDP2 bounds when 16:9 active (never smear edge pixels)
                    dst_row[x] = 0xFF000000u;
                    continue;
                }
                src_xf = std::clamp(raw_xf, 0.0f, max_src_x);
            } else {
                src_xf = std::clamp((static_cast<float>(x) + 0.5f) * inv_sx_total - 0.5f, 0.0f, max_src_x);
            }
            const int x0 = std::clamp(static_cast<int>(src_xf), 0, base_w - 1);
            const int x1 = std::min(x0 + 1, base_w - 1);
            const uint32_t c00 = row0[x0];
            const uint32_t c10 = row0[x1];
            const uint32_t c01 = row1[x0];
            const uint32_t c11 = row1[x1];
            if (c00 == c10 && c00 == c01 && c00 == c11) {
                dst_row[x] = xrgb_to_rgba_le(c00);
            } else {
                const float fx = src_xf - static_cast<float>(x0);
                // Fast sharp-bilinear weight so crisp 2D pixels stay punchy while diagonals soften
                const float w00 = (1.0f - fx) * (1.0f - fy);
                const float w10 = fx * (1.0f - fy);
                const float w01 = (1.0f - fx) * fy;
                const float w11 = fx * fy;
                const auto ch = [&](uint32_t shift) -> uint32_t {
                    float val = ((c00 >> shift) & 0xFFu) * w00 + ((c10 >> shift) & 0xFFu) * w10 +
                                ((c01 >> shift) & 0xFFu) * w01 + ((c11 >> shift) & 0xFFu) * w11;
                    return static_cast<uint32_t>(std::clamp(static_cast<int>(val + 0.5f), 0, 255));
                };
                dst_row[x] = ch(0u) | (ch(8u) << 8u) | (ch(16u) << 16u) | 0xFF000000u;
            }
        }
    }

    std::vector<RecordedVdp1Cmd> cmds_snapshot;
    {
        std::lock_guard<std::mutex> lock(cmds_mu_);
        cmds_snapshot = display_cmds_;
    }

    // Step 2: Native High-Res VDP1 Polygon / Distorted Sprite / Scaled Sprite / Line Pass
    if (!cmds_snapshot.empty()) {
        const auto& fbram = state_.mem1.FBRAM[state_.fbIndex.display];
        const auto& tvmr = state_.regs1.tvmr;
        const auto& regs2 = state_.regs2;
        const bool excl_mon = (regs2.TVMD.HRESOn & 0b100u) != 0;
        const bool double_res_h = !tvmr.hdtvEnable && !tvmr.pixel8Bits && (regs2.TVMD.HRESOn & 0b110u) == 0b010u;
        const bool half_res_h = !tvmr.hdtvEnable && tvmr.pixel8Bits && (regs2.TVMD.HRESOn & 0b110u) == 0b000u;
        const uint32_t x_out_shift = (double_res_h || excl_mon) ? 1u : 0u;
        const uint32_t x_read_shift = half_res_h ? 1u : 0u;
        const uint32_t fb_stride = tvmr.fbSizeH;
        const uint32_t cram_mode = regs2.vramControl.colorRAMMode;
        const bool vdp1_double_v = cfg.deinterlace &&
                                   (regs2.TVMD.LSMDn == ymir::vdp::InterlaceMode::DoubleDensity) &&
                                   !state_.regs1.dblInterlaceEnable;
        const float vdp1_x_scale = (double_res_h || excl_mon) ? 2.0f : 1.0f;
        const float vdp1_y_scale = vdp1_double_v ? 2.0f : 1.0f;

        auto map_x = [&](float sx) -> float {
            const float bx = sx * vdp1_x_scale;
            if (cfg.widescreen_16_9) {
                return center_dst_x + (bx - center_src_x) * geo_scale_x;
            }
            return bx * sx_total;
        };
        auto map_y = [&](float sy) -> float {
            return sy * vdp1_y_scale * sy_total;
        };

        auto cram_color_at = [&](uint32_t color_idx) -> uint32_t {
            if (cram_mode >= 2u) {
                const uint32_t c32 = state_.mem2.ReadCRAM<uint32_t>((color_idx & 0x3FFu) * 4u);
                return xrgb_to_rgba_le(c32);
            }
            const uint32_t mask = (cram_mode == 0u) ? 0x3FFu : 0x7FFu;
            const uint16_t c15 = state_.mem2.ReadCRAM<uint16_t>((color_idx & mask) * 2u);
            return rgb555_to_rgba_le(c15);
        };

        auto pixel_vdp2_occluded = [&](int hx, int hy) -> bool {
            int bx = 0;
            if (cfg.widescreen_16_9) {
                const float inv_x = (static_cast<float>(hx) - center_dst_x) * inv_geo_scale_x + center_src_x;
                if (inv_x < 0.0f || inv_x >= static_cast<float>(base_w)) return false;
                bx = static_cast<int>(inv_x);
            } else {
                bx = (hx * base_w) / out_w;
            }
            const int by = (hy * base_h) / out_h;
            if (bx < 0 || bx >= base_w || by < 0 || by >= base_h) return false;

            const uint32_t fb_x = (static_cast<uint32_t>(bx) >> x_out_shift) << x_read_shift;
            const uint32_t fb_y = static_cast<uint32_t>(by);
            const uint32_t fb_cell = fb_y * fb_stride + fb_x;

            uint32_t v1 = 0;
            bool has_vdp1 = false;
            auto read_fb_pixel = [&](uint32_t px_x, uint32_t px_y, uint32_t& out_col) -> bool {
                const uint32_t fbx = (px_x >> x_out_shift) << x_read_shift;
                const uint32_t cell = px_y * fb_stride + fbx;
                if (tvmr.pixel8Bits) {
                    const uint8_t raw8 = fbram[cell & 0x3FFFFu];
                    if (raw8 == 0) return false;
                    out_col = cram_color_at(regs2.spriteParams.colorDataOffset + raw8);
                    return true;
                } else {
                    const uint32_t fb_off = (cell * 2u) & 0x3FFFEu;
                    const uint16_t raw = static_cast<uint16_t>((fbram[fb_off] << 8u) | fbram[fb_off + 1u]);
                    if (raw == 0) return false;
                    if ((raw & 0x8000u) != 0 && regs2.spriteParams.mixedFormat) {
                        out_col = rgb555_to_rgba_le(raw);
                        return true;
                    } else {
                        const uint16_t color_bits = (regs2.spriteParams.type >= 8) ? (raw & 0xFFu) : (raw & 0x7FFu);
                        if (color_bits == 0 && (raw & 0x7FFFu) == 0) return false;
                        out_col = cram_color_at(regs2.spriteParams.colorDataOffset + color_bits);
                        return true;
                    }
                }
            };

            has_vdp1 = read_fb_pixel(static_cast<uint32_t>(bx), fb_y, v1);
            if (!has_vdp1) {
                // Allow 1-texel silhouette edge antialiasing if an adjacent base pixel belongs to VDP1
                uint32_t nbr_col = 0;
                const bool nbr =
                    (bx > 0 && read_fb_pixel(static_cast<uint32_t>(bx - 1), fb_y, nbr_col)) ||
                    (bx + 1 < base_w && read_fb_pixel(static_cast<uint32_t>(bx + 1), fb_y, nbr_col)) ||
                    (by > 0 && read_fb_pixel(static_cast<uint32_t>(bx), fb_y - 1u, nbr_col)) ||
                    (by + 1 < base_h && read_fb_pixel(static_cast<uint32_t>(bx), fb_y + 1u, nbr_col));
                if (!nbr) return true; // VDP1 never rendered at or adjacent to this base pixel -> VDP2 owns it
                v1 = nbr_col;
            }

            const uint32_t bpx = xrgb_to_rgba_le(base_xrgb[static_cast<size_t>(by) * base_w + bx]);
            const int dr = std::abs(static_cast<int>(v1 & 0xFFu) - static_cast<int>(bpx & 0xFFu));
            const int dg = std::abs(static_cast<int>((v1 >> 8u) & 0xFFu) - static_cast<int>((bpx >> 8u) & 0xFFu));
            const int db = std::abs(static_cast<int>((v1 >> 16u) & 0xFFu) - static_cast<int>((bpx >> 16u) & 0xFFu));
            // Large difference on VDP1 pixel means VDP2 foreground layer (e.g. dialogue box/BG) hid or blended VDP1
            return (dr + dg + db) > 64;
        };

        auto shade_pixel = [&](int hx, int hy, uint32_t src, uint16_t draw_mode) {
            if (hx < 0 || hx >= out_w || hy < 0 || hy >= out_h) return;
            if (pixel_vdp2_occluded(hx, hy)) return;
            uint32_t& dst = hw_rgba_[static_cast<size_t>(hy) * out_w + hx];
            const bool mesh = (draw_mode & (1u << 8u)) != 0;
            const uint16_t cc = draw_mode & 0x3u;
            if (mesh && cfg.transparent_mesh) {
                dst = blend_rgba(dst, src, 1, 2);
                return;
            }
            if (cc == 3u) { // Half-transparency (50/50)
                dst = blend_rgba(dst, src, 1, 2);
            } else if (cc == 2u) { // Half-luminance (50% brightness)
                const uint32_t r = ((src & 0xFFu) >> 1u);
                const uint32_t g = (((src >> 8u) & 0xFFu) >> 1u);
                const uint32_t b = (((src >> 16u) & 0xFFu) >> 1u);
                dst = r | (g << 8u) | (b << 16u) | 0xFF000000u;
            } else if (cc == 1u) { // MSB shadow
                const uint32_t r = ((dst & 0xFFu) >> 1u);
                const uint32_t g = (((dst >> 8u) & 0xFFu) >> 1u);
                const uint32_t b = (((dst >> 16u) & 0xFFu) >> 1u);
                dst = r | (g << 8u) | (b << 16u) | 0xFF000000u;
            } else {
                dst = src;
            }
        };

        auto raster_tri = [&](float x0, float y0, float u0, float v0, const GouraudVertex& g0,
                              float x1, float y1, float u1, float v1, const GouraudVertex& g1,
                              float x2, float y2, float u2, float v2, const GouraudVertex& g2,
                              int cx0, int cy0, int cx1, int cy1,
                              const RecordedVdp1Cmd& cmd, bool textured, bool gouraud, uint32_t flat_rgba) {
            const float area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
            if (std::fabs(area) < 0.01f) return;
            const int min_x = std::max(cx0, static_cast<int>(std::floor(std::min({x0, x1, x2}))));
            const int max_x = std::min(cx1, static_cast<int>(std::ceil(std::max({x0, x1, x2}))));
            const int min_y = std::max(cy0, static_cast<int>(std::floor(std::min({y0, y1, y2}))));
            const int max_y = std::min(cy1, static_cast<int>(std::ceil(std::max({y0, y1, y2}))));
            if (min_x > max_x || min_y > max_y) return;

            const float inv_area = 1.0f / area;
            const int tex_w = textured ? std::max<int>(8, ((cmd.size_word >> 8u) & 0x3Fu) << 3u) : 1;
            const int tex_h = textured ? std::max<int>(1, cmd.size_word & 0xFFu) : 1;

            for (int py = min_y; py <= max_y; ++py) {
                const float y = py + 0.5f;
                for (int px = min_x; px <= max_x; ++px) {
                    const float x = px + 0.5f;
                    const float w0 = ((x1 - x) * (y2 - y) - (x2 - x) * (y1 - y)) * inv_area;
                    const float w1 = ((x2 - x) * (y0 - y) - (x0 - x) * (y2 - y)) * inv_area;
                    const float w2 = 1.0f - w0 - w1;
                    if (w0 < -0.001f || w1 < -0.001f || w2 < -0.001f) continue;

                    uint32_t px_col = flat_rgba;
                    if (textured) {
                        float u = std::clamp(w0 * u0 + w1 * u1 + w2 * u2, 0.0f, 0.9999f);
                        float v = std::clamp(w0 * v0 + w1 * v1 + w2 * v2, 0.0f, 0.9999f);
                        if (cmd.flip_h) u = 1.0f - u;
                        if (cmd.flip_v) v = 1.0f - v;
                        bool transp = false;
                        px_col = sample_vdp1_texel(cmd, static_cast<int>(u * tex_w), static_cast<int>(v * tex_h), transp);
                        if (transp) continue;
                    }
                    if (gouraud) {
                        const int dr = static_cast<int>(w0 * g0.dr + w1 * g1.dr + w2 * g2.dr);
                        const int dg = static_cast<int>(w0 * g0.dg + w1 * g1.dg + w2 * g2.dg);
                        const int db = static_cast<int>(w0 * g0.db + w1 * g1.db + w2 * g2.db);
                        px_col = apply_gouraud_rgba(px_col, dr, dg, db);
                    }
                    shade_pixel(px, py, px_col, cmd.draw_mode);
                }
            }
        };

        auto raster_line = [&](float lx0, float ly0, float lx1, float ly1,
                               int cx0, int cy0, int cx1, int cy1,
                               uint32_t col, uint16_t draw_mode) {
            const float dx = lx1 - lx0;
            const float dy = ly1 - ly0;
            const int steps = std::clamp(static_cast<int>(std::ceil(std::max(std::fabs(dx), std::fabs(dy)))), 1, 4096);
            const int thick = std::max(1, req_scale / 2);
            for (int i = 0; i <= steps; ++i) {
                const float t = static_cast<float>(i) / steps;
                const int px = static_cast<int>(std::lround(lx0 + dx * t));
                const int py = static_cast<int>(std::lround(ly0 + dy * t));
                for (int oy = 0; oy < thick; ++oy) {
                    for (int ox = 0; ox < thick; ++ox) {
                        const int hx = px + ox;
                        const int hy = py + oy;
                        if (hx >= cx0 && hx <= cx1 && hy >= cy0 && hy <= cy1) {
                            shade_pixel(hx, hy, col, draw_mode);
                        }
                    }
                }
            }
        };

        for (const auto& cmd : cmds_snapshot) {
            const float y_clip_bias = vdp1_double_v ? (1.0f * sy_total) : 0.0f;
            int cx0 = std::clamp(static_cast<int>(std::floor(map_x(static_cast<float>(cmd.sys_x0)))), 0, out_w - 1);
            int cy0 = std::clamp(static_cast<int>(std::floor(map_y(static_cast<float>(cmd.sys_y0)))), 0, out_h - 1);
            int cx1 = std::clamp(static_cast<int>(std::ceil(map_x(static_cast<float>(cmd.sys_x1)))), 0, out_w - 1);
            int cy1 = std::clamp(static_cast<int>(std::ceil(map_y(static_cast<float>(cmd.sys_y1)) + y_clip_bias)), 0, out_h - 1);
            const bool is_3d_prim = (cmd.type == CmdType::DrawPolygon ||
                                     cmd.type == CmdType::DrawDistortedSprite ||
                                     cmd.type == CmdType::DrawDistortedSpriteAlt);
            const uint16_t cc_mode = cmd.draw_mode & 0x3u;
            // Preserve SoftwareVDPRenderer's pixel-accurate 2D sprites, UI, Russian fonts, vignettes, and shadows
            if (!is_3d_prim || cc_mode == 1u) continue;
            // Skip axis-aligned 2D quads (used by SF3 and other games for crisp 2D font glyphs, dialog boxes, and portraits)
            const bool is_axis_aligned_2d =
                (cmd.type != CmdType::DrawPolygon) &&
                (cmd.ya == cmd.yb && cmd.yc == cmd.yd && cmd.xa == cmd.xd && cmd.xb == cmd.xc);
            if (is_axis_aligned_2d) continue;
            if (cfg.widescreen_16_9 && is_3d_prim && static_cast<int>(cmd.sys_x1 * vdp1_x_scale) >= base_w - 2) {
                cx0 = 0;
                cx1 = out_w - 1;
            }
            if ((cmd.draw_mode & (1u << 10u)) != 0 && (cmd.draw_mode & (1u << 9u)) == 0) {
                cx0 = std::max(cx0, static_cast<int>(std::floor(map_x(static_cast<float>(cmd.usr_x0)))));
                cy0 = std::max(cy0, static_cast<int>(std::floor(map_y(static_cast<float>(cmd.usr_y0)) + y_clip_bias)));
                cx1 = std::min(cx1, static_cast<int>(std::ceil(map_x(static_cast<float>(cmd.usr_x1)))));
                cy1 = std::min(cy1, static_cast<int>(std::ceil(map_y(static_cast<float>(cmd.usr_y1)) + y_clip_bias)));
            }
            if (cx0 > cx1 || cy0 > cy1) continue;

            const bool gouraud = (cmd.draw_mode & 4u) != 0;
            std::array<GouraudVertex, 4> gv{};
            if (gouraud) {
                const uint32_t gaddr = static_cast<uint32_t>(cmd.gouraud_addr_raw) << 3u;
                for (int vi = 0; vi < 4; ++vi) {
                    const uint16_t gc = state_.mem1.ReadVRAM<uint16_t>(gaddr + vi * 2u);
                    gv[vi].dr = (static_cast<int>(gc & 0x1Fu) - 16) << 3;
                    gv[vi].dg = (static_cast<int>((gc >> 5u) & 0x1Fu) - 16) << 3;
                    gv[vi].db = (static_cast<int>((gc >> 10u) & 0x1Fu) - 16) << 3;
                }
            }

            uint32_t flat_col = 0xFFFFFFFFu;
            if (cmd.color_word & 0x8000u) {
                flat_col = rgb555_to_rgba_le(cmd.color_word);
            } else {
                flat_col = cram_color_at(cmd.color_word);
            }

            if (cmd.type == CmdType::DrawPolygon || cmd.type == CmdType::DrawDistortedSprite ||
                cmd.type == CmdType::DrawDistortedSpriteAlt) {
                const bool tex = (cmd.type != CmdType::DrawPolygon);
                const float x0 = map_x(static_cast<float>(cmd.xa + cmd.local_x));
                const float y0 = map_y(static_cast<float>(cmd.ya + cmd.local_y));
                const float x1 = map_x(static_cast<float>(cmd.xb + cmd.local_x));
                const float y1 = map_y(static_cast<float>(cmd.yb + cmd.local_y));
                const float x2 = map_x(static_cast<float>(cmd.xc + cmd.local_x));
                const float y2 = map_y(static_cast<float>(cmd.yc + cmd.local_y));
                const float x3 = map_x(static_cast<float>(cmd.xd + cmd.local_x));
                const float y3 = map_y(static_cast<float>(cmd.yd + cmd.local_y));
                raster_tri(x0, y0, 0.0f, 0.0f, gv[0], x1, y1, 1.0f, 0.0f, gv[1], x2, y2, 1.0f, 1.0f, gv[2],
                           cx0, cy0, cx1, cy1, cmd, tex, gouraud, flat_col);
                raster_tri(x0, y0, 0.0f, 0.0f, gv[0], x2, y2, 1.0f, 1.0f, gv[2], x3, y3, 0.0f, 1.0f, gv[3],
                           cx0, cy0, cx1, cy1, cmd, tex, gouraud, flat_col);
            } else if (cmd.type == CmdType::DrawNormalSprite) {
                const float tw = static_cast<float>(std::max<uint32_t>(8u, ((cmd.size_word >> 8u) & 0x3Fu) << 3u));
                const float th = static_cast<float>(std::max<uint32_t>(1u, cmd.size_word & 0xFFu));
                const float x0 = map_x(static_cast<float>(cmd.xa + cmd.local_x));
                const float y0 = map_y(static_cast<float>(cmd.ya + cmd.local_y));
                const float x2 = map_x(static_cast<float>(cmd.xa + cmd.local_x) + tw);
                const float y2 = map_y(static_cast<float>(cmd.ya + cmd.local_y) + th);
                raster_tri(x0, y0, 0.0f, 0.0f, gv[0], x2, y0, 1.0f, 0.0f, gv[1], x2, y2, 1.0f, 1.0f, gv[2],
                           cx0, cy0, cx1, cy1, cmd, true, gouraud, flat_col);
                raster_tri(x0, y0, 0.0f, 0.0f, gv[0], x2, y2, 1.0f, 1.0f, gv[2], x0, y2, 0.0f, 1.0f, gv[3],
                           cx0, cy0, cx1, cy1, cmd, true, gouraud, flat_col);
            } else if (cmd.type == CmdType::DrawScaledSprite) {
                float sx0 = static_cast<float>(cmd.xa + cmd.local_x);
                float sy0 = static_cast<float>(cmd.ya + cmd.local_y);
                float sx2 = static_cast<float>(cmd.xc + cmd.local_x);
                float sy2 = static_cast<float>(cmd.yc + cmd.local_y);
                if (cmd.zoom_point != 0) {
                    const float dw = static_cast<float>(cmd.xb);
                    const float dh = static_cast<float>(cmd.yb);
                    const uint8_t h_anchor = cmd.zoom_point & 0x3u;
                    const uint8_t v_anchor = (cmd.zoom_point >> 2u) & 0x3u;
                    if (h_anchor == 2u) sx0 -= dw * 0.5f;
                    else if (h_anchor == 3u) sx0 -= dw;
                    if (v_anchor == 2u) sy0 -= dh * 0.5f;
                    else if (v_anchor == 3u) sy0 -= dh;
                    sx2 = sx0 + dw;
                    sy2 = sy0 + dh;
                }
                const float x0 = map_x(sx0);
                const float y0 = map_y(sy0);
                const float x2 = map_x(sx2);
                const float y2 = map_y(sy2);
                raster_tri(x0, y0, 0.0f, 0.0f, gv[0], x2, y0, 1.0f, 0.0f, gv[1], x2, y2, 1.0f, 1.0f, gv[2],
                           cx0, cy0, cx1, cy1, cmd, true, gouraud, flat_col);
                raster_tri(x0, y0, 0.0f, 0.0f, gv[0], x2, y2, 1.0f, 1.0f, gv[2], x0, y2, 0.0f, 1.0f, gv[3],
                           cx0, cy0, cx1, cy1, cmd, true, gouraud, flat_col);
            } else if (cmd.type == CmdType::DrawLine) {
                const float x0 = map_x(static_cast<float>(cmd.xa + cmd.local_x));
                const float y0 = map_y(static_cast<float>(cmd.ya + cmd.local_y));
                const float x1 = map_x(static_cast<float>(cmd.xb + cmd.local_x));
                const float y1 = map_y(static_cast<float>(cmd.yb + cmd.local_y));
                raster_line(x0, y0, x1, y1, cx0, cy0, cx1, cy1, flat_col, cmd.draw_mode);
            } else if (cmd.type == CmdType::DrawPolylines || cmd.type == CmdType::DrawPolylinesAlt) {
                const float x0 = map_x(static_cast<float>(cmd.xa + cmd.local_x));
                const float y0 = map_y(static_cast<float>(cmd.ya + cmd.local_y));
                const float x1 = map_x(static_cast<float>(cmd.xb + cmd.local_x));
                const float y1 = map_y(static_cast<float>(cmd.yb + cmd.local_y));
                const float x2 = map_x(static_cast<float>(cmd.xc + cmd.local_x));
                const float y2 = map_y(static_cast<float>(cmd.yc + cmd.local_y));
                const float x3 = map_x(static_cast<float>(cmd.xd + cmd.local_x));
                const float y3 = map_y(static_cast<float>(cmd.yd + cmd.local_y));
                raster_line(x0, y0, x1, y1, cx0, cy0, cx1, cy1, flat_col, cmd.draw_mode);
                raster_line(x1, y1, x2, y2, cx0, cy0, cx1, cy1, flat_col, cmd.draw_mode);
                raster_line(x2, y2, x3, y3, cx0, cy0, cx1, cy1, flat_col, cmd.draw_mode);
                raster_line(x3, y3, x0, y0, cx0, cy0, cx1, cy1, flat_col, cmd.draw_mode);
            }
        }
    }

    out_cb_(hw_rgba_.data(), out_w, out_h, out_aspect);
}

void StormHybridVDPRenderer::on_sw_frame_complete(uint32* fb, uint32 width, uint32 height) {
    if (!fb || width == 0 || height == 0 || !out_cb_) return;

    HwRendererConfig cfg_snap{};
    {
        std::lock_guard<std::mutex> lock(cmds_mu_);
        cfg_snap = cfg_;
    }

    if (cfg_snap.resolution_scale <= 1 && !cfg_snap.widescreen_16_9) {
        const size_t n = static_cast<size_t>(width) * static_cast<size_t>(height);
        hw_rgba_.resize(n);
        const uint32_t* __restrict src = fb;
        uint32_t* __restrict dst = hw_rgba_.data();
        for (size_t i = 0; i < n; ++i) {
            dst[i] = (src[i] & 0x00FFFFFFu) | 0xFF000000u;
        }
        out_cb_(dst, static_cast<int>(width), static_cast<int>(height), 4.0f / 3.0f);
        return;
    }

    composite_hw_frame(fb, static_cast<int>(width), static_cast<int>(height), cfg_snap);
}

} // namespace storm::vdp
