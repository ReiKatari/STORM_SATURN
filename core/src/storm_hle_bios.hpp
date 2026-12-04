#pragma once

#include <cstdint>

namespace ymir {
struct Saturn;
namespace sh2 {
class SH2;
}
} // namespace ymir

namespace storm::hle {

// Synthetic IPL ROM address layout (mapped at 0x00000000..0x0007FFFF)
inline constexpr uint32_t kHleResetPc         = 0x00000300u;
inline constexpr uint32_t kHleIrqDefaultPc    = 0x00000280u;
inline constexpr uint32_t kHleScuIrqEntryPc   = 0x00000290u;
inline constexpr uint32_t kHleStubBaseAddr    = 0x00000400u;
inline constexpr uint32_t kHleStubStride      = 4u;
inline constexpr uint32_t kHleStubMaxCount    = 48u;
inline constexpr uint32_t kHleBupTableAddr    = 0x00000600u;

// Installs the 512 KiB synthetic HLE IPL ROM into ymir::Saturn::mem.
void install_hle_ipl(ymir::Saturn& saturn);

// Populates Saturn High Work RAM system vectors/variables (0x06000000..0x060003FF)
// and boots IP.BIN + 1st read executable directly from the mounted CD image.
// Returns true if disc boot code was loaded cleanly into SH-2 RAM.
bool boot_disc_hle(ymir::Saturn& saturn);

// Intercepts synthetic HLE BIOS stub PCs before executing SH-2 instructions.
// Returns true if PC belonged to an HLE handler (and updated CPU state / PC accordingly).
bool intercept_hle_pc(ymir::Saturn& saturn, ymir::sh2::SH2& cpu, uint32_t pc);

} // namespace storm::hle
