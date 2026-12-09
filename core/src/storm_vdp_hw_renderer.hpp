#pragma once

#include <ymir/hw/vdp/renderer/vdp_renderer_base.hpp>
#include <ymir/hw/vdp/renderer/vdp_renderer_sw.hpp>
#include <ymir/hw/vdp/vdp.hpp>

#include <cstdint>
#include <functional>
#include <memory>
#include <mutex>
#include <vector>

namespace storm::vdp {

using FrameOutputFn = std::function<void(const uint32_t* rgba, int w, int h, float aspect)>;

struct HwRendererConfig {
    int resolution_scale = 1;       // 1, 2, 3, 4, 6, 8
    bool widescreen_16_9 = false;
    bool transparent_mesh = true;
    bool deinterlace = true;
    bool threaded_vdp = true;
};

struct RecordedVdp1Cmd {
    ymir::vdp::VDP1Command::CommandType type{};
    bool flip_h = false;
    bool flip_v = false;
    uint8_t zoom_point = 0;
    uint16_t draw_mode = 0;
    uint16_t color_word = 0;
    uint16_t src_addr_raw = 0;
    uint16_t size_word = 0;
    uint16_t gouraud_addr_raw = 0;
    int16_t xa = 0, ya = 0;
    int16_t xb = 0, yb = 0;
    int16_t xc = 0, yc = 0;
    int16_t xd = 0, yd = 0;
    int16_t local_x = 0, local_y = 0;
    int16_t sys_x0 = 0, sys_y0 = 0, sys_x1 = 511, sys_y1 = 255;
    int16_t usr_x0 = 0, usr_y0 = 0, usr_x1 = 511, usr_y1 = 255;
};

class StormHybridVDPRenderer final : public ymir::vdp::IVDPRenderer {
public:
    StormHybridVDPRenderer(ymir::vdp::VDPState& state,
                           const ymir::vdp::config::VDP2DebugRender& debug_opts,
                           const ymir::vdp::config::VDP2AccessPatternsConfig& access_cfg,
                           FrameOutputFn out_cb);
    ~StormHybridVDPRenderer() override = default;

    void set_hw_config(const HwRendererConfig& cfg);
    const HwRendererConfig& hw_config() const { return cfg_; }

    void set_output_callback(FrameOutputFn cb);

    // IVDPRenderer implementation
    bool IsValid() const override { return sw_ && sw_->IsValid(); }
    bool IsHardwareRenderer() const override { return cfg_.resolution_scale > 1 || cfg_.widescreen_16_9; }
    void Reset(bool hard) override;

    void PreSaveStateSync() override { sw_->PreSaveStateSync(); }
    void PostLoadStateSync() override { sw_->PostLoadStateSync(); }
    void SaveState(ymir::savestate::VDPSaveState::VDPRendererSaveState& state) override { sw_->SaveState(state); }
    bool ValidateState(const ymir::savestate::VDPSaveState::VDPRendererSaveState& state) const override {
        return sw_->ValidateState(state);
    }
    void LoadState(const ymir::savestate::VDPSaveState::VDPRendererSaveState& state) override { sw_->LoadState(state); }

    void VDP1WriteVRAM(uint32 address, uint8 value) override { sw_->VDP1WriteVRAM(address, value); }
    void VDP1WriteVRAM(uint32 address, uint16 value) override { sw_->VDP1WriteVRAM(address, value); }
    void VDP1SyncFB() override { sw_->VDP1SyncFB(); }
    void VDP1DebugSyncFB() override { sw_->VDP1DebugSyncFB(); }
    void VDP1WriteFB(uint32 address, uint8 value) override { sw_->VDP1WriteFB(address, value); }
    void VDP1WriteFB(uint32 address, uint16 value) override { sw_->VDP1WriteFB(address, value); }
    void VDP1WriteReg(uint32 address, uint16 value) override { sw_->VDP1WriteReg(address, value); }

    void VDP2WriteVRAM(uint32 address, uint8 value) override { sw_->VDP2WriteVRAM(address, value); }
    void VDP2WriteVRAM(uint32 address, uint16 value) override { sw_->VDP2WriteVRAM(address, value); }
    void VDP2WriteCRAM(uint32 address, uint8 value) override { sw_->VDP2WriteCRAM(address, value); }
    void VDP2WriteCRAM(uint32 address, uint16 value) override { sw_->VDP2WriteCRAM(address, value); }
    void VDP2WriteReg(uint32 address, uint16 value) override { sw_->VDP2WriteReg(address, value); }

    void VDP1EraseFramebuffer(uint64 cycles = 0) override { sw_->VDP1EraseFramebuffer(cycles); }
    void VDP1SwapFramebuffer() override;
    void VDP1BeginFrame() override;
    void VDP1ExecuteCommand(uint32 cmdAddress, ymir::vdp::VDP1Command::Control control) override;
    void VDP1EndFrame() override;

    void VDP2SetResolution(uint32 h, uint32 v, bool exclusive) override;
    void VDP2SetField(bool odd) override { sw_->VDP2SetField(odd); }
    void VDP2LatchTVMD() override { sw_->VDP2LatchTVMD(); }
    void VDP2BeginFrame() override { sw_->VDP2BeginFrame(); }
    void VDP2RenderLine(uint32 y) override { sw_->VDP2RenderLine(y); }
    void VDP2EndFrame() override;

    void UpdateEnabledLayers() override { sw_->UpdateEnabledLayers(); }
    void EnableThreadedVDP1(bool enable) override {
        const bool hw_upscale = (cfg_.resolution_scale > 1 || cfg_.widescreen_16_9);
        sw_->EnableThreadedVDP1(enable && !hw_upscale);
    }
    void EnableThreadedVDP2(bool enable) override { (void)enable; sw_->EnableThreadedVDP2(false); }
    void EnableThreadedDeinterlacer(bool enable) override { (void)enable; sw_->EnableThreadedDeinterlacer(false); }
    void DumpExtraVDP1Framebuffers(std::ostream& out) const override { sw_->DumpExtraVDP1Framebuffers(out); }

protected:
    void UpdateEnhancements() override;

private:
    void on_sw_frame_complete(uint32* fb, uint32 width, uint32 height);
    void composite_hw_frame(const uint32_t* base_xrgb, int base_w, int base_h, const HwRendererConfig& cfg);
    uint32_t sample_vdp1_texel(const RecordedVdp1Cmd& cmd, int tex_x, int tex_y, bool& transparent) const;

    ymir::vdp::VDPState& state_;
    std::unique_ptr<ymir::vdp::SoftwareVDPRenderer> sw_;
    HwRendererConfig cfg_{};
    FrameOutputFn out_cb_;

    int16_t local_x_ = 0;
    int16_t local_y_ = 0;
    int16_t sys_x0_ = 0, sys_y0_ = 0, sys_x1_ = 511, sys_y1_ = 255;
    int16_t usr_x0_ = 0, usr_y0_ = 0, usr_x1_ = 511, usr_y1_ = 255;

    mutable std::mutex cmds_mu_;
    std::vector<RecordedVdp1Cmd> draw_cmds_;
    std::vector<RecordedVdp1Cmd> display_cmds_;

    std::vector<uint32_t> hw_rgba_;
    std::vector<uint8_t> vdp1_visible_mask_;
};

} // namespace storm::vdp
