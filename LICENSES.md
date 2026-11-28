# Open Source Licenses & Notices - STORM SATURN

STORM SATURN is distributed free of charge under the **GNU General Public License 3.0 or later (`GPL-3.0-or-later`)** ([LICENSE](LICENSE)). No proprietary monetization, paywalls, or closed-source DRM components are shipped in the emulator.

Full source code is published at:
- https://github.com/ReiKatari/STORM_SATURN
- https://stormgamesworld.ru/programs?repo=STORM_SATURN

---

## Bundled Sega Saturn Emulation Cores

| Core / Component | Version | License | Upstream Project |
|---|---|---|---|
| Emir (Mobile Ymir Port) | `0.4.0` | GPL-3.0 | https://github.com/warmenhoven/Emir |
| Ymir Standalone | `0.4.1` | GPL-3.0 | https://github.com/ymir-emu/Ymir |
| Beetle Saturn (Mednafen Libretro) | `1.32.1` | GPL-2.0-or-later | https://github.com/libretro/beetle-saturn-libretro |
| Kronos | `2.7.0` | GPL-2.0-or-later | https://github.com/FCare/Kronos |
| YabaSanshiro | `3.4.2` | GPL-2.0-or-later | https://github.com/devmiyax/yabause |
| Yabause | `0.9.15` | GPL-2.0 | https://github.com/libretro/yabause |

## Graphics, Achievements, Audio & Compression Libraries

| Component | Version | License | Upstream Project |
|---|---|---|---|
| rcheevos (RetroAchievements Client & Hasher) | `12.5.0` | MIT | https://github.com/RetroAchievements/rcheevos |
| libchdr (CHD Disc Container Decoder) | - | BSD-3-Clause | https://github.com/rtissera/libchdr |
| librashader (RetroArch Slang Shader Runtime) | - | MPL-2.0 / GPL-3.0 | https://github.com/SnowflakePowered/librashader |
| libadrenotools (Android Custom GPU Driver Loader) | - | BSD-2-Clause | https://github.com/bylaws/libadrenotools |
| Google Oboe (Android Low-Latency Audio) | - | Apache-2.0 | https://github.com/google/oboe |
| Zstandard (zstd) | - | BSD-3-Clause | https://github.com/facebook/zstd |

## Desktop & Android Frontend Frameworks & Utilities

| Component | License | Upstream Project |
|---|---|---|
| Avalonia UI (Windows x64 Desktop UI) | MIT | https://github.com/AvaloniaUI/Avalonia |
| SkiaSharp (2D Graphics & Rendering) | MIT | https://github.com/mono/SkiaSharp |
| WatermelonDS / melonDS Android UI Architecture | GPL-3.0 | https://github.com/SapphireRhodonite/WatermelonDS |
| AndroidX / Jetpack Compose / Room / Dagger Hilt | Apache-2.0 | https://developer.android.com/jetpack |
| Coil / OkHttp / Retrofit | Apache-2.0 | Open-source Android ecosystem libraries |
| Google ML Kit (On-Device OCR) | Google APIs Terms | https://developers.google.com/ml-kit |
| Apache Commons Compress / XZ for Java | Apache-2.0 / Public Domain | https://commons.apache.org/proper/commons-compress/ |
| junrar | UnRAR License (Freeware) | https://github.com/junrar/junrar |
| STORM_DRIVER (Adreno / Turnip / PanVK Driver Catalog) | Open-Source / Upstream Driver Licenses | https://github.com/ReiKatari/STORM_DRIVER |

---

## RetroAchievements Client Identity Disclosure

In accordance with RetroAchievements Hardcore Compliance Requirements:
- STORM SATURN integrates native `rcheevos 12.5.0` (`RC_CONSOLE_SATURN`) with `.chd`, `.cue`, and `.m3u` verification via `libchdr`.
- Every HTTP request to RetroAchievements identifies strictly with the unique client header `STORM_SATURN/1.0.0 (<OS>) <Core>/<Ver>`.
- Hardcore Mode restrictions (blocking save states, cheats, rewind, and frame-altering speedhacks) are enforced symmetrically in both the native C++ core wrapper (`Hardcore Gatekeeper`) and the Android/Windows user interface.
