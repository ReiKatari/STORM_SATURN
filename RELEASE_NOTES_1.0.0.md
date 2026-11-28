# STORM SATURN 1.0.0

## Русский

Первый официальный релиз **STORM SATURN 1.0.0** для **Android 10+** (`arm64-v8a` + `x86_64`) и **Windows x64** (`Windows 10/11`) - мультиядерного эмулятора **Sega Saturn** и **Sega ST-V** в единой флагманской оболочке **STORM**.

### Что нового в 1.0.0
- **6 ядер Sega Saturn в одном приложении**: `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (с поддержкой D3D12 на Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (включая ST-V), `YabaSanshiro 3.4.2` и `Yabause 0.9.15`.
- **Полная поддержка образов и картриджей**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, архивы `.zip`/`.7z`/`.rar`, менеджер BIOS с MD5-проверкой + HLE-резерв, картриджи `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` и **Multi-Disc Tray Swapper**.
- **Графика и шейдеры**: Vulkan и OpenGL ES 3.2, масштабирование `1x-8x`, `librashader` (`.slangp` пресеты `saturn-dither-blend`, `saturn-ntsc-composite` и др.), `FSR 1 / FSR 3`, `FrameGen`, обрезка оверскана, а также трехуровневый загрузчик драйверов `libadrenotools` с базой **STORM_DRIVER** (`Turnip`, `Adreno`, `PanVK`).
- **Движок 3D-глубины**: 7 режимов (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) со слайдером глубины `0-100`.
- **Интерфейс STORM и управление**: 9 тем, 3D jewel-case коробки, бейджи `SATURN`/`Region`/`Multi-Disc`/`RA`/`RUS`/`SGW`, 30 3D-скинов Sega Saturn, 3D-анимация колец запуска, 6-кнопочный оверлей `A/B/C/X/Y/Z` + `3D Control Pad`, 34 темы кнопок, `Combo 1/2`, поддержка `8BitDo M30` и `XInput`.
- **RetroAchievements, STORM GAMES WORLD и утилиты**: нативный `rcheevos 12.5.0` (`RC_CONSOLE_SATURN`) с Hardcore Gatekeeper, шифрованием токенов (Android Keystore `AES/GCM` / Windows DPAPI), Offline Ledger + SmartSync, Rich Presence и Leaderboards; каталог `STORM GAMES WORLD` (`platformId = 246`) и база переводов; 11 слотов сохранений + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder, Action Replay и AI OCR+TTS переводчик.
- **Сборки релиза**: `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## English

First official release of **STORM SATURN 1.0.0** for **Android 10+** (`arm64-v8a` + `x86_64`) and **Windows x64** (`Windows 10/11`) - a multi-core **Sega Saturn** and **Sega ST-V** emulator built on the unified **STORM** interface.

### What's New in 1.0.0
- **6 Sega Saturn Cores in One App**: `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (with D3D12 on Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (including ST-V arcade), `YabaSanshiro 3.4.2`, and `Yabause 0.9.15`.
- **Full Image & Cartridge Support**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u` multi-disc playlists, `.zip`/`.7z`/`.rar` archives, MD5-verified BIOS manager + HLE fallback, `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` carts, and live **Multi-Disc Tray Swapper**.
- **Graphics & Shaders**: Vulkan and OpenGL ES 3.2, `1x-8x` internal resolution scaling, `librashader` `.slangp` presets (`saturn-dither-blend`, `saturn-ntsc-composite`, and more), `FSR 1 / FSR 3`, `FrameGen`, overscan/scanline crop, and 3-tier `libadrenotools` driver loader with the **STORM_DRIVER** database (`Turnip`, `Adreno`, `PanVK`).
- **3D Depth Engine**: 7 modes (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) with a real-time `0-100` depth slider.
- **STORM UI & Controls**: 9 themes, 3D jewel-case boxart, `SATURN`/`Region`/`Multi-Disc`/`RA`/`RUS`/`SGW` badges, 30 Sega Saturn 3D console skins, 3D Saturn ring boot animation, 6-button `A/B/C/X/Y/Z` + `3D Control Pad` analog overlay, 34 button themes, `Combo 1/2`, and `8BitDo M30` / `XInput` support.
- **RetroAchievements, STORM GAMES WORLD & Tools**: native `rcheevos 12.5.0` (`RC_CONSOLE_SATURN`) with Hardcore Gatekeeper, Keystore `AES/GCM` & Windows DPAPI token encryption, Offline Ledger + SmartSync, Rich Presence, and Leaderboards; `STORM GAMES WORLD` (`platformId = 246`) & Translations DB integration; 11 quick save slots + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder, Action Replay cheats, and AI OCR+TTS translator.
- **Release Packages**: `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## Deutsch

Erste offizielle Veroeffentlichung von **STORM SATURN 1.0.0** fuer **Android 10+** (`arm64-v8a` + `x86_64`) und **Windows x64** (`Windows 10/11`) - ein Multi-Core-Emulator fuer **Sega Saturn** und **Sega ST-V** mit einheitlicher **STORM**-Oberflaeche.

### Neuheiten in 1.0.0
- **6 Sega-Saturn-Kerne**: `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (inkl. D3D12 unter Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (inkl. ST-V), `YabaSanshiro 3.4.2` und `Yabause 0.9.15`.
- **Formate und Erweiterungen**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, `.zip`/`.7z`/`.rar`, BIOS-MD5-Manager + HLE-Fallback, `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` und **Multi-Disc Tray Swapper**.
- **Grafik, Shader und Treiber**: Vulkan & OpenGL ES 3.2, `1x-8x`-Skalierung, `librashader` (`.slangp` wie `saturn-dither-blend` und `saturn-ntsc-composite`), `FSR 1/3`, `FrameGen`, Overscan-Zuschnitt sowie 3-stufiges `libadrenotools` mit **STORM_DRIVER**-Datenbank.
- **3D-Tiefen-Engine**: 7 Modi (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) mit `0-100`-Tiefenregler.
- **STORM-UI, RetroAchievements & Werkzeuge**: 9 Themes, 30 Saturn-3D-Skins, 3D-Ring-Bootanimation, 6-Button-Overlay + `3D Control Pad`, 34 Button-Themes, `Combo 1/2`, `8BitDo M30` / `XInput`, natives `rcheevos 12.5.0` mit Hardcore Gatekeeper, `STORM GAMES WORLD` (`platformId = 246`), 11 Save-Slots + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder und AI OCR+TTS.
- **Release-Pakete**: `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## Español

Primer lanzamiento oficial de **STORM SATURN 1.0.0** para **Android 10+** (`arm64-v8a` + `x86_64`) y **Windows x64** (`Windows 10/11`), un emulador multinucleo de **Sega Saturn** y **Sega ST-V** con la interfaz unificada **STORM**.

### Novedades de 1.0.0
- **6 nucleos Sega Saturn**: `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (con D3D12 en Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (incluye ST-V), `YabaSanshiro 3.4.2` y `Yabause 0.9.15`.
- **Compatibilidad total de imagenes y cartuchos**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, archivos `.zip`/`.7z`/`.rar`, gestor de BIOS con MD5 + respaldo HLE, cartuchos `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` y **Multi-Disc Tray Swapper**.
- **Graficos y shaders**: Vulkan y OpenGL ES 3.2, escalado `1x-8x`, `librashader` (`.slangp` `saturn-dither-blend`, `saturn-ntsc-composite`), `FSR 1/3`, `FrameGen`, recorte de overscan y cargador `libadrenotools` con base **STORM_DRIVER**.
- **Motor de profundidad 3D**: 7 modos (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) y control de profundidad `0-100`.
- **Interfaz STORM, RetroAchievements y herramientas**: 9 temas, 30 skins 3D de Sega Saturn, animacion de arranque 3D, overlay de 6 botones + `3D Control Pad`, 34 temas de botones, `Combo 1/2`, soporte `8BitDo M30` / `XInput`, `rcheevos 12.5.0` nativo con Hardcore Gatekeeper, `STORM GAMES WORLD` (`platformId = 246`), 11 ranuras + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder y traductor AI OCR+TTS.
- **Archivos de lanzamiento**: `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## Français

Premiere version officielle de **STORM SATURN 1.0.0** pour **Android 10+** (`arm64-v8a` + `x86_64`) et **Windows x64** (`Windows 10/11`), un emulateur multi-coeurs **Sega Saturn** et **Sega ST-V** dote de l'interface unifiee **STORM**.

### Nouveautes de 1.0.0
- **6 coeurs Sega Saturn** : `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (avec D3D12 sous Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (avec ST-V), `YabaSanshiro 3.4.2` et `Yabause 0.9.15`.
- **Support complet des images et cartouches** : `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, archives `.zip`/`.7z`/`.rar`, gestionnaire BIOS MD5 + secours HLE, cartouches `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` et **Multi-Disc Tray Swapper**.
- **Graphismes et shaders** : Vulkan et OpenGL ES 3.2, mise a l'echelle `1x-8x`, `librashader` (`.slangp` `saturn-dither-blend`, `saturn-ntsc-composite`), `FSR 1/3`, `FrameGen`, rognage overscan et chargeur `libadrenotools` avec base **STORM_DRIVER**.
- **Moteur de profondeur 3D** : 7 modes (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) avec curseur `0-100`.
- **Interface STORM, RetroAchievements et outils** : 9 themes, 30 skins 3D Sega Saturn, animation de demarrage 3D, overlay 6 boutons + `3D Control Pad`, 34 themes de boutons, `Combo 1/2`, `8BitDo M30` / `XInput`, `rcheevos 12.5.0` natif avec Hardcore Gatekeeper, `STORM GAMES WORLD` (`platformId = 246`), 11 emplacements + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder et traducteur AI OCR+TTS.
- **Paquets de version** : `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## Bahasa Indonesia

Rilis resmi pertama **STORM SATURN 1.0.0** untuk **Android 10+** (`arm64-v8a` + `x86_64`) dan **Windows x64** (`Windows 10/11`) - emulator multi-core **Sega Saturn** dan **Sega ST-V** dalam antarmuka terpadu **STORM**.

### Pembaruan di 1.0.0
- **6 Core Sega Saturn**: `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (termasuk D3D12 di Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (termasuk ST-V), `YabaSanshiro 3.4.2`, dan `Yabause 0.9.15`.
- **Dukungan Format & Kartrid Lengkap**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, arsip `.zip`/`.7z`/`.rar`, pengelola BIOS MD5 + cadangan HLE, kartrid `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman`, serta **Multi-Disc Tray Swapper**.
- **Grafis & Shader**: Vulkan dan OpenGL ES 3.2, skala resolusi `1x-8x`, `librashader` (`.slangp` `saturn-dither-blend`, `saturn-ntsc-composite`), `FSR 1/3`, `FrameGen`, pemotongan overscan, dan loader driver `libadrenotools` dengan basis **STORM_DRIVER**.
- **Mesin Kedalaman 3D**: 7 mode (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) dengan penggeser kedalaman `0-100`.
- **Antarmuka STORM, RetroAchievements & Alat**: 9 tema, 30 skin 3D Sega Saturn, animasi boot cincin 3D, overlay 6 tombol + `3D Control Pad`, 34 tema tombol, `Combo 1/2`, dukungan `8BitDo M30` / `XInput`, `rcheevos 12.5.0` native dengan Hardcore Gatekeeper, `STORM GAMES WORLD` (`platformId = 246`), 11 slot simpan + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder, dan penerjemah AI OCR+TTS.
- **Paket Rilis**: `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## Italiano

Prima versione ufficiale di **STORM SATURN 1.0.0** per **Android 10+** (`arm64-v8a` + `x86_64`) e **Windows x64** (`Windows 10/11`) - un emulatore multi-core per **Sega Saturn** e **Sega ST-V** con interfaccia unificata **STORM**.

### Novita nella 1.0.0
- **6 core Sega Saturn**: `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (con D3D12 su Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (incluso ST-V), `YabaSanshiro 3.4.2` e `Yabause 0.9.15`.
- **Supporto completo per immagini e cartucce**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, archivi `.zip`/`.7z`/`.rar`, gestore BIOS MD5 + fallback HLE, cartucce `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` e **Multi-Disc Tray Swapper**.
- **Grafica e shader**: Vulkan e OpenGL ES 3.2, scaling `1x-8x`, `librashader` (`.slangp` `saturn-dither-blend`, `saturn-ntsc-composite`), `FSR 1/3`, `FrameGen`, ritaglio overscan e loader driver `libadrenotools` con database **STORM_DRIVER**.
- **Motore di profondita 3D**: 7 modalita (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) con cursore `0-100`.
- **Interfaccia STORM, RetroAchievements e strumenti**: 9 temi, 30 skin 3D Sega Saturn, animazione di avvio 3D, overlay 6 pulsanti + `3D Control Pad`, 34 temi pulsanti, `Combo 1/2`, supporto `8BitDo M30` / `XInput`, `rcheevos 12.5.0` nativo con Hardcore Gatekeeper, `STORM GAMES WORLD` (`platformId = 246`), 11 slot salvataggio + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder e traduttore AI OCR+TTS.
- **Pacchetti di rilascio**: `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## 日本語

**Android 10+** (`arm64-v8a` + `x86_64`) および **Windows x64** (`Windows 10/11`) 向けのマルチコア **セガサターン** / **ST-V** エミュレータ **STORM SATURN 1.0.0** の初回公式リリースです。統一された **STORM** インターフェースを搭載しています。

### 1.0.0 の主な新機能
- **6つのセガサターンコアを統合**: `Emir (Ymir 0.4.0)`、`Ymir Standalone 0.4.1` (Windows x64 版 D3D12 対応)、`Beetle Saturn 1.32.1`、`Kronos 2.7.0` (ST-V 対応)、`YabaSanshiro 3.4.2`、`Yabause 0.9.15`。
- **全ディスク形式・拡張カートリッジ対応**: `.chd`、`.cue`/`.bin`、`.ccd`、`.iso`、`.mds`、`.m3u`、`.zip`/`.7z`/`.rar` 書庫、MD5 検証付き BIOS マネージャ + HLE フォールバック、`1MB/4MB RAM`、`Backup RAM`、`KoF95`、`Ultraman` カートリッジ、および **Multi-Disc Tray Swapper**。
- **グラフィックスとシェーダー**: Vulkan / OpenGL ES 3.2、`1x-8x` 解像度スケーリング、`librashader` (`.slangp` `saturn-dither-blend`、`saturn-ntsc-composite` 等)、`FSR 1/3`、`FrameGen`、オーバースキャン補正、**STORM_DRIVER** 対応 `libadrenotools` 3層ドライバローダー。
- **3D 深度エンジン**: 7 モード (`Off`、`Gyro/Mouse Parallax 3D`、`Anaglyph 3D`、`SBS XR`、`SBS Full`、`Interlaced 3D`、`Cardboard VR`) とリアルタイム `0-100` 深度スライダー。
- **STORM UI・RetroAchievements・便利機能**: 9 テーマ、30 種類のセガサターン 3D スキン、3D リング起動画面、6 ボタン + `3D Control Pad`、34 ボタンテーマ、`Combo 1/2`、`8BitDo M30` / `XInput` 対応、ネイティブ `rcheevos 12.5.0` (Hardcore Gatekeeper 搭載)、`STORM GAMES WORLD` (`platformId = 246`) 連携、11 クイックセーブスロット + Undo + Timeline + QuickResume、Zstd 巻き戻し、SH-2 RAM チート検索、AI OCR+TTS 翻訳。
- **リリースパッケージ**: `STORM_SATURN_1.0.0.apk`、`STORM_SATURN_1.0.0_Setup.exe`、`STORM_SATURN_1.0.0_Windows_x64.zip`。

---

## Português

Primeiro lancamento oficial do **STORM SATURN 1.0.0** para **Android 10+** (`arm64-v8a` + `x86_64`) e **Windows x64** (`Windows 10/11`) - um emulador multi-core de **Sega Saturn** e **Sega ST-V** com a interface unificada **STORM**.

### Novidades da versao 1.0.0
- **6 nucleos de Sega Saturn**: `Emir (Ymir 0.4.0)`, `Ymir Standalone 0.4.1` (com D3D12 no Windows x64), `Beetle Saturn 1.32.1`, `Kronos 2.7.0` (inclui ST-V), `YabaSanshiro 3.4.2` e `Yabause 0.9.15`.
- **Suporte completo a imagens e cartuchos**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, `.m3u`, arquivos `.zip`/`.7z`/`.rar`, gerenciador de BIOS com MD5 + HLE, cartuchos `1MB/4MB RAM`, `Backup RAM`, `KoF95`, `Ultraman` e **Multi-Disc Tray Swapper**.
- **Graficos e shaders**: Vulkan e OpenGL ES 3.2, escala `1x-8x`, `librashader` (`.slangp` `saturn-dither-blend`, `saturn-ntsc-composite`), `FSR 1/3`, `FrameGen`, corte de overscan e carregador `libadrenotools` com base **STORM_DRIVER**.
- **Motor de profundidade 3D**: 7 modos (`Off`, `Gyro/Mouse Parallax 3D`, `Anaglyph 3D`, `SBS XR`, `SBS Full`, `Interlaced 3D`, `Cardboard VR`) com controle de `0-100`.
- **Interface STORM, RetroAchievements e ferramentas**: 9 temas, 30 skins 3D do Sega Saturn, animacao de boot 3D, overlay de 6 botoes + `3D Control Pad`, 34 temas de botoes, `Combo 1/2`, `8BitDo M30` / `XInput`, `rcheevos 12.5.0` nativo com Hardcore Gatekeeper, `STORM GAMES WORLD` (`platformId = 246`), 11 slots de salvamento + Undo + Timeline + QuickResume, Zstd Rewind, SH-2 RAM Cheat Finder e tradutor AI OCR+TTS.
- **Pacotes de lancamento**: `STORM_SATURN_1.0.0.apk`, `STORM_SATURN_1.0.0_Setup.exe`, `STORM_SATURN_1.0.0_Windows_x64.zip`.

---

## 简体中文

**STORM SATURN 1.0.0** 首个正式版现已发布，支持 **Android 10+** (`arm64-v8a` + `x86_64`) 与 **Windows x64** (`Windows 10/11`)，在统一的 **STORM** 界面中集成多核心 **世嘉土星 (Sega Saturn)** 与 **ST-V** 街机模拟功能。

### 1.0.0 版本更新内容
- **内置 6 大世嘉土星核心**: `Emir (Ymir 0.4.0)`、`Ymir Standalone 0.4.1` (Windows x64 支持 D3D12)、`Beetle Saturn 1.32.1`、`Kronos 2.7.0` (含 ST-V 街机)、`YabaSanshiro 3.4.2` 与 `Yabause 0.9.15`。
- **完整镜像与扩展卡支持**: 支持 `.chd`、`.cue`/`.bin`、`.ccd`、`.iso`、`.mds`、`.m3u` 及 `.zip`/`.7z`/`.rar` 压缩包，带 MD5 校验的 BIOS 管理器与 HLE 后备，支持 `1MB/4MB RAM`、`Backup RAM`、`KoF95`、`Ultraman` 卡带及 **Multi-Disc Tray Swapper** 实时换盘。
- **图形与着色器管线**: Vulkan 与 OpenGL ES 3.2、`1x-8x` 内部分辨率缩放、`librashader` (`.slangp` 预设含 `saturn-dither-blend`、`saturn-ntsc-composite` 等)、`FSR 1/3`、`FrameGen`、过扫描裁剪，以及集成 **STORM_DRIVER** 数据库的三层 `libadrenotools` 驱动加载器。
- **3D 景深引擎**: 7 种模式 (`Off`、`Gyro/Mouse Parallax 3D`、`Anaglyph 3D`、`SBS XR`、`SBS Full`、`Interlaced 3D`、`Cardboard VR`) 与实时 `0-100` 深度滑块。
- **STORM 界面、成就与实用工具**: 9 套主题、30 款世嘉土星 3D 机身皮肤、3D 圆环开机动画、6 键布局 + `3D Control Pad` 模拟摇杆、34 套按键样式、`Combo 1/2`、`8BitDo M30` / `XInput` 支持、原生 `rcheevos 12.5.0` (含 Hardcore Gatekeeper)、`STORM GAMES WORLD` (`platformId = 246`) 集成、11 个即时存档槽 + 撤销 + 时间轴 + QuickResume、Zstd 回溯、SH-2 内存金手指搜索及 AI OCR+TTS 实时翻译。
- **发布安装包**: `STORM_SATURN_1.0.0.apk`、`STORM_SATURN_1.0.0_Setup.exe`、`STORM_SATURN_1.0.0_Windows_x64.zip`。
