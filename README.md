<p align="center"><img src="logo.png" width="220" alt="STORM SATURN Logo" /></p>
<h1 align="center">STORM SATURN</h1>
<img src="https://img.shields.io/badge/Platform-Sega%20Saturn%20%2F%20ST--V-00E5FF?style=flat-square" alt="Platform Sega Saturn / ST-V" />
<img src="https://img.shields.io/badge/Core-STORM%20CORE%20%2F%20Ymir%20%2F%20Beetle%20%2F%20Kronos-7B2CBF?style=flat-square" alt="Core STORM CORE / Ymir / Beetle / Kronos" />
<img src="https://img.shields.io/badge/Android-10%2B%20(arm64--v8a%2C%20x86__64)-3DDC84?style=flat-square" alt="Android 10+" />
<img src="https://img.shields.io/badge/Desktop-Windows%2010%2F11%20x64-0078D6?style=flat-square" alt="Windows 10/11 x64" />
<img src="https://img.shields.io/badge/Graphics-Vulkan%20%2F%20OpenGL%20ES%203.2%20%2F%20D3D12-FF2E55?style=flat-square" alt="Graphics Vulkan / OpenGL ES 3.2 / D3D12" />
<img src="https://img.shields.io/badge/License-GPL--3.0--or--later-22C55E?style=flat-square" alt="License GPL-3.0-or-later" />

> Мультиядерный кроссплатформенный эмулятор Sega Saturn и аркадной платы ST-V (Sega Titan Video) для Android 10+ и Windows x64 с Vulkan, OpenGL ES 3.2, Direct3D 12, шейдерами librashader, 30 3D-скинами, RetroAchievements и экранным AI-переводчиком.

**Версия:** `2.4.12` | **GitHub:** [ReiKatari/STORM_SATURN](https://github.com/ReiKatari/STORM_SATURN) | **Релизы:** [2.4.12](https://github.com/ReiKatari/STORM_SATURN/releases/tag/2.4.12) | **STORM GAMES WORLD:** [STORM_SATURN](https://stormgamesworld.ru/programs?repo=STORM_SATURN) | **Конфиденциальность:** [PRIVACY_POLICY.md](PRIVACY_POLICY.md) | **Лицензии:** [LICENSES.md](LICENSES.md)

## О проекте

**STORM SATURN** - это бесплатный мультиядерный эмулятор с открытым исходным кодом для **Sega Saturn** и аркадной платы **ST-V (Sega Titan Video)** на **Android 10+ (API 29+)** и **Windows 10/11 (x64)**. Проект объединяет движки **Ymir / Emir (STORM Saturn Core)**, **Beetle Saturn 1.32.1**, **Kronos 2.7.0**, **YabaSanshiro 3.4.2** и **Yabause 0.9.15** внутри единого интерфейса экосистемы **STORM** (Watermelon на Android и AuroraFluid на Windows) с жесткой W^X JIT-архитектурой, точным IEEE-754 VDP-рендерером, 30 процедурными 3D-скинами корпусов, 6-кнопочным оверлеем и поддержкой аналогового **3D Control Pad**.

## Технологический стек

- **Языки**: Kotlin, C++20, C11, C# (.NET 10), Rust (C-ABI)
- **Эмуляционные ядра**: Ymir / Emir (STORM Saturn Core), Beetle Saturn 1.32.1, Kronos 2.7.0, YabaSanshiro 3.4.2, Yabause 0.9.15
- **Графика и шейдеры**: Vulkan 1.1, OpenGL ES 3.2, Direct3D 12 (Windows), librashader (RetroArch Slang `.slangp`), FSR 1 / FSR 3, FrameGen, 7-режимный 3D Depth Engine
- **Драйверы GPU**: libadrenotools, Mesa Turnip, Qualcomm Adreno, ARM Mali PanVK (`malisx2`)
- **Аудио и сжатие**: Google Oboe (AAudio / OpenSL ES), Dual-Stage Stereo Panorama DSP, Zstandard (zstd), libchdr
- **UI и платформа**: Jetpack Compose, Material, Dagger Hilt, Room, Coil, Avalonia UI, SkiaSharp
- **Онлайн, читы и AI**: RetroAchievements (rcheevos 12.5.0), Google ML Kit (OCR + перевод), Apache Commons Compress, junrar, XZ for Java

## Поддерживаемые платформы и форматы

| Платформа | Расширения и архивы | BIOS / Примечания |
| --- | --- | --- |
| **Sega Saturn** | `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, `.zip`, `.7z`, `.rar` | `sega_101.bin` (JP), `mpr-17933.bin` (US/EU), `saturn_bios.bin` с проверкой MD5 + встроенный HLE BIOS; картриджи `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` |
| **Sega ST-V (Titan Video)** | `.zip`, `.7z`, `.chd` | Поддержка через ядро Kronos 2.7.0; многодисковая смена лотка `Multi-Disc Tray Swapper` без перезагрузки |

| Пакет релиза | Платформа | Описание |
| --- | --- | --- |
| `STORM_SATURN_2.4.11.apk` | Android 10+ (`arm64-v8a`, `x86_64`) | Подписанный универсальный APK с 6 ядрами, Vulkan/GLES, `librashader`, драйверами Turnip/PanVK, 30 3D-скинами, `rcheevos 12.5.0` и AI OCR+TTS |
| `STORM_SATURN_2.4.11_Setup.exe` | Windows 10/11 (x64) | Подписанный установщик с Avalonia UI + SkiaSharp, D3D12/Vulkan/GL, поддержкой XInput и 8BitDo M30 |
| `STORM_SATURN_2.4.11_Windows_x64.zip` | Windows 10/11 (x64) | Портативная сборка без установки в систему с локальным хранением сохранений, BIOS и кэша |

## Ключевые возможности

- **STORM COMPILER и точность 3D-графики**: строгий W^X JIT-аллокатор (`memfd_create` dual-map / RW->RX toggle), SIMD-ускорение (`AVX2`/`SSE2`/`ARM64 NEON`), убран `-ffast-math` с 3D VDP-рендерера для точной геометрии и прозрачности Saturn.
- **Vulkan / OpenGL ES 3.2 / D3D12 и драйверы**: внутреннее разрешение `1x-8x`, встроенные шейдеры `saturn-dither-blend`, `saturn-ntsc-composite`, `crt-scanlines`, `sharp-bilinear`, `vibrant-hd`, менеджер пользовательских драйверов Turnip / PanVK (`malisx2`) через `libadrenotools` и 7 режимов стереоскопического 3D-параллакса.
- **30 3D-скинов, безелы и 6-кнопочный оверлей**: от Model 1 Gray и Model 2 White до Skeleton Smoke, Hi-Saturn, V-Saturn и Astro City; 34 стиля кнопок, **3D Control Pad**, макросы `Combo 1`/`Combo 2`, автопереключение портретных 3D-скинов и альбомных безелов, защита `bezelInvariantRail`.
- **Быстрые сохранения, Rewind и читы**: 11 слотов `Quick Save`/`Quick Load`, стек отмены `Undo`, `Timeline`, `QuickResume`, SIMD `diff_segment_64` + Zstd `Rewind`, **SH-2 RAM Cheat Finder** и поддержка Action Replay.
- **RetroAchievements, мультиплеер и AI-перевод**: `rcheevos 12.5.0` (`RC_CONSOLE_SATURN`, строгий Hardcore Gatekeeper, токены в Android Keystore `AES/GCM` / Windows DPAPI, Offline Ledger), экранный AI-переводчик OCR + TTS с журналом реплик и словарем терминов.
- **Единое хранилище и 12 языков**: асинхронный корень `/storage/emulated/0/STORM SATURN/` со всеми 13 стандартными подпапками (`bios`, `saves`, `states`, `cheats`, `covers`, `screenshots`, `shaders`, `bezels`, `roms`, `logs`, `settings`, `drivers`, `cache`) и безопасным откатом Scoped Storage; единые диалоги `StormModalDialog`/`WatermelonAlertDialog`, каталог **STORM GAMES WORLD** и 12 языков интерфейса.

## Инструкция по использованию и горячие клавиши

### Быстрый старт (Android и Windows)
1. Запустите **STORM SATURN** и выберите папку с образами `.chd`, `.cue`/`.bin`, `.iso`, `.mds` или `.m3u` (или используйте `/storage/emulated/0/STORM SATURN/roms/`).
2. При необходимости импортируйте BIOS (`sega_101.bin`, `mpr-17933.bin`) в папку `bios/` или используйте встроенный HLE BIOS для немедленного старта.
3. Настройте графический бэкенд, шейдер `.slangp`, драйвер Vulkan, 3D-скин/безел и 6-кнопочную раскладку в **Настройках** или в меню паузы.
4. Для игр с несколькими дисками переключайте образы через **Multi-Disc Tray Swapper** прямо из меню паузы.

### Горячие клавиши (Windows)
- **Управление**: Стрелки / `WASD` (D-Pad), кнопки `A/B/C/X/Y/Z` + `L/R`, полная поддержка геймпадов **XInput** и **8BitDo M30**
- **`F5` / `F8`** - Быстрое сохранение / Быстрая загрузка (Quick Save / Quick Load)
- **`Esc`** - Открыть / закрыть меню паузы
- **`F11`** - Полноэкранный режим
- **`Space`** - Ускорение эмуляции (Fast-Forward)
- **`R`** - Перемотка времени назад (Rewind)
- **`F12`** - Сохранить скриншот

## Сборка из исходного кода

### Требования
- **Android**: JDK 21, Android SDK 36 (`minSdk = 29`), NDK `28.0.13004108`, CMake `3.22.1+`, Ninja, Rust (`aarch64-linux-android`, `x86_64-linux-android`)
- **Windows x64**: Visual Studio 2022 / Insiders (MSVC), CMake, Ninja, Windows SDK 10.0, .NET 10 SDK

### Команды сборки
```bash
git clone https://github.com/ReiKatari/STORM_SATURN.git
cd STORM_SATURN

# 1. Нативное ядро и тесты (Windows x64, низконагруженная сборка)
cmake -S core -B core/build_win -G Ninja -DCMAKE_BUILD_TYPE=Release
cmake --build core/build_win --parallel 4
./core/build_win/core_smoke_test.exe

# 2. Клиент Windows x64 (.NET 10 + Avalonia)
dotnet publish windows/src/StormSaturn.Desktop/StormSaturn.Desktop.csproj -c Release -r win-x64 --self-contained true -m:2

# 3. Релизная сборка Android APK (низконагруженная сборка)
./gradlew :app:assembleRelease --max-workers=2 -Dorg.gradle.priority=low
```

## Благодарности и открытые проекты (Credits)

Проект **STORM SATURN** создан благодаря труду разработчиков и сообществ следующих открытых проектов:

- **[Ymir](https://github.com/ymir-emu/Ymir)** (**StrikerX3**) и **[Emir](https://github.com/warmenhoven/Emir)** - точная C++20 эмуляция `SH-2` / `VDP1` / `VDP2` / `SCSP` с поддержкой Direct3D 12, Vulkan и многопоточности.
- **[Beetle Saturn / Mednafen](https://github.com/libretro/beetle-saturn-libretro)** (**Mednafen Team** и **Libretro**) - проверенное временем точное ядро Sega Saturn (`1.32.1`).
- **[Kronos](https://github.com/FCare/Kronos)** (**FCare**) - расширенное ядро (`2.7.0`) с аппаратным рендерингом и поддержкой аркадной системы Sega ST-V.
- **[YabaSanshiro](https://github.com/devmiyax/yabause)** (**devmiyax**) - быстрое аппаратно-ускоренное ядро Sega Saturn (`3.4.2`) для мобильных и настольных систем.
- **[Yabause](https://github.com/libretro/yabause)** - классическое открытое ядро эмуляции Sega Saturn (`0.9.15`).
- **[Libretro & RetroArch](https://github.com/libretro)** - коллекция шейдеров Slang, база метаданных `core-info` и архив обложек `Sega - Saturn`.
- **[RetroAchievements & rcheevos 12.5.0](https://github.com/RetroAchievements/rcheevos)** - официальная библиотека достижений, таблиц рекордов и Rich Presence (`RC_CONSOLE_SATURN`).
- **[librashader](https://github.com/SnowflakePowered/librashader)** (**SnowflakePowered**) - кроссплатформенный движок постобработки RetroArch `.slangp` шейдеров для Vulkan и OpenGL ES.
- **[libchdr](https://github.com/rtissera/libchdr)** (**rtissera**) - декодирование сжатых дисковых образов `.chd` и точный подсчет контрольных сумм для RetroAchievements.
- **[libadrenotools](https://github.com/bylaws/libadrenotools)** (**bylaws**), **Mesa Turnip** (**Kimchi**, **Mr. Purple**, **Weab-Chan**, **Whitebelyash**, **Vauzi**) и **PanVK / `malisx2`** (**bmdhacks**) - загрузка и поддержка пользовательских графических драйверов Vulkan на Android.
- **Аудио, сжатие, UI и утилиты**: **Google Oboe**, **Facebook Zstandard (`zstd`)**, **Avalonia UI**, **SkiaSharp**, **Jetpack Compose**, **Dagger Hilt**, **Room**, **Coil**, **OkHttp**, **Retrofit**, **Google ML Kit**, **Apache Commons Compress**, **junrar** и **XZ for Java**.

## Лицензия, конфиденциальность и информация о бесплатности

**STORM SATURN** - 100% бесплатный некоммерческий проект с открытым исходным кодом: реклама, платные подписки, скрытая монетизация и телеметрия полностью отсутствуют. Исходный код распространяется под лицензией **GPL-3.0-or-later** ([LICENSE](LICENSE)).

- Политика конфиденциальности: [PRIVACY_POLICY.md](PRIVACY_POLICY.md)
- Сторонние лицензии и компоненты: [LICENSES.md](LICENSES.md)
- Официальная страница проекта: [stormgamesworld.ru/programs?repo=STORM_SATURN](https://stormgamesworld.ru/programs?repo=STORM_SATURN)
