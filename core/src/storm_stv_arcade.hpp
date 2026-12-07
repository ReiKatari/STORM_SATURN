#pragma once

#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

namespace ymir {
struct Saturn;
}

namespace storm::stv {

struct StvPadInput {
    bool up = false;
    bool down = false;
    bool left = false;
    bool right = false;
    bool a = false;      // ST-V B1 (Attack / Punch / Shot)
    bool b = false;      // ST-V B2 (Jump / Kick / Bomb)
    bool c = false;      // ST-V B3
    bool x = false;      // ST-V B4
    bool y = false;      // Extra button
    bool z = false;      // Mapped to Coin 1 alongside L
    bool l = false;      // Coin 1
    bool r = false;      // Service
    bool start = false;  // Start 1
    bool coin1 = false;  // Explicit Coin 1
    bool coin2 = false;  // Coin 2
    bool test = false;   // Test button
    bool service = false;// Service button
};

class StvArcadeMachine {
public:
    StvArcadeMachine();
    ~StvArcadeMachine();

    bool LoadAndAttach(ymir::Saturn &saturn,
                       const std::string &rom_zip_path,
                       const std::string &bios_dir,
                       const std::string &save_dir,
                       std::string *out_error = nullptr);

    void Detach(ymir::Saturn &saturn);
    void SetInputs(int port, const StvPadInput &pad);
    bool SaveNvram() const;
    bool ReloadNvram();

    const std::string &RomStem() const { return rom_stem_; }
    const std::string &NvramPath() const { return nv_path_; }
    const std::string &SelectedBiosName() const { return bios_name_; }
    const std::string &RomRegionTag() const { return region_tag_; }
    uint32_t RomCrc32() const { return rom_crc32_; }

    using BankChangeCb = void (*)(void *user, uint8_t new_bank);
    const uint8_t *RomData() const;
    size_t RomSize() const;
    uint8_t GameBank() const;
    void SetBankChangeCallback(void *user, BankChangeCb cb);

private:
    struct Impl;
    std::unique_ptr<Impl> impl_;
    std::string rom_stem_;
    std::string nv_path_;
    std::string bios_name_;
    std::string region_tag_;
    uint32_t rom_crc32_ = 0;
};

bool IsStvZipArchive(const std::string &path);

} // namespace storm::stv
