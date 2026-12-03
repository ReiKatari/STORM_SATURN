<p align="center">
  <img src="logo.png" width="220" alt="STORM SATURN Logo" />
</p>

<h1 align="center">STORM SATURN</h1>

<p align="center">
  <strong>Android + Windows x64 | STORM Unified Core + STORM Standalone (D3D12) + Beetle Saturn + Kronos + YabaSanshiro + Yabause | Vulkan + OpenGL ES 3.2 + интерфейс STORM</strong><br />
  Версия <code>1.15.0</code> | <code>Android 10+ & Windows x64</code> | <code>GPL-3.0-or-later</code>
</p>

<p align="center">
  <a href="https://github.com/ReiKatari/STORM_SATURN">GitHub Repository</a> -
  <a href="https://github.com/ReiKatari/STORM_SATURN/releases/tag/1.15.0">Релиз STORM SATURN 1.15.0</a> -
  <a href="https://stormgamesworld.ru/programs?repo=STORM_SATURN">Страница на STORM GAMES WORLD</a>
</p>

---

## О проекте

**STORM SATURN** - это высокопроизводительный мультиядерный эмулятор **Sega Saturn** и аркадной платы **ST-V (Sega Titan Video)** для **Android 10+** (API 29+) и **Windows x64** (`Windows 10/11`), объединяющий лучшие движки эмуляции Sega Saturn (**STORM Saturn Core**, **STORM Standalone Engine**, **Beetle Saturn 1.32.1**, **Kronos 2.7.0**, **YabaSanshiro 3.4.2** и **Yabause 0.9.15**) внутри единого флагманского интерфейса семейства **STORM** (эстетика и эргономика **STORM DS / STORM 3DS**, полностью очищенная от наследия NDS/3DS и на 100% посвященная Sega Saturn).

Проект сочетает цикл-точную эмуляцию двух процессоров `SH-2`, контроллеров `VDP1`/`VDP2`, звукового процессора `SCSP` и `SCU DSP` с современным графическим конвейером **Vulkan**, **OpenGL ES 3.2** и **Direct3D 12** (на Windows x64), постобработкой **librashader** (`.slangp`), 7-режимным движком 3D-глубины, нативной интеграцией **RetroAchievements** (`rcheevos 12.5.0`), каталогом **STORM GAMES WORLD** и 30 объемными 3D-скинами корпусов Sega Saturn.

---

## Ключевые особенности и улучшения

### 1. Мультиядерный движок Sega Saturn и поддержка всех форматов образов
- **6 встроенных ядер с автоподбором и ручным переключением под каждую игру**:
  - **STORM Saturn Core (Unified)**: быстрый C++20 движок с низкими задержками, профилями `Auto-Hybrid`, `Performance HW`, `Accuracy SW JIT`, `STORM Threaded` и высокой точностью таймингов `SH-2` и `VDP1`/`VDP2`;
  - **STORM Standalone Engine**: автономный высокоточный движок (включая нативный рендерер **Direct3D 12** на Windows x64);
  - **Beetle Saturn 1.32.1**: высокая совместимость на базе Mednafen и точная эмуляция редких эффектов VDP2;
  - **Kronos 2.7.0**: аппаратное ускорение и поддержка аркадных автоматов **Sega ST-V (Titan Video)**;
  - **YabaSanshiro 3.4.2** и **Yabause 0.9.15**: альтернативные аппаратные и программные профили для максимального FPS на слабых и старых устройствах.
- **Все дисковые и архивные форматы**: `.chd`, `.cue`/`.bin`, `.ccd`, `.iso`, `.mds`, многодисковые плейлисты `.m3u`, а также прямое открытие и фоновая распаковка архивов `.zip`, `.7z`, `.rar` с интеллектуальным LRU-кэшем.
- **Менеджер BIOS с проверкой MD5 и HLE-резервом**: автоматическая валидация дампов `sega_101.bin` (JP), `mpr-17933.bin` (US/EU) и `saturn_bios.bin`, плюс встроенный **HLE BIOS** для мгновенного запуска игр без внешних дампов.
- **Полная эмуляция картриджей расширения и Multi-Disc Tray Swapper**: поддержка `1MB RAM`, `4MB RAM`, `Backup RAM`, специализированных ROM-картриджей *The King of Fighters '95* (`KoF95`) и *Ultraman*, а также встроенный **Multi-Disc Tray Swapper** для смены дисков на лету без перезагрузки эмулятора.

### 2. Графика Vulkan / OpenGL ES 3.2, разрешения 1x-8x, librashader .slangp и база GPU-драйверов
- **Графические API**: современный аппаратный конвейер **Vulkan** и **OpenGL ES 3.2** (а также Software-рендерер для максимальной точности и Direct3D 12 на Windows x64).
- **Трехуровневый загрузчик драйверов (`libadrenotools`) и база GPU-драйверов**: безопасная установка и переключение кастомных драйверов через `libadrenotools` с разделением по профилям и прямой интеграцией базы **STORM_DRIVER** (драйверы **Mesa Turnip**, **Qualcomm Adreno**, **ARM Mali PanVK / `malisx2`**).
- **Шейдерный конвейер `librashader` (`.slangp`)**: встроенные пресеты специально для Sega Saturn, включая `saturn-dither-blend` (сглаживание фирменного дитеринга и псевдопрозрачности Saturn), `saturn-ntsc-composite`, `crt-scanlines`, `sharp-bilinear`, `vibrant-hd` и `grayscale-pocket`, плюс импорт пользовательских пакетов шейдеров **RetroArch Slang**.
- **Масштабирование `1x-8x`, апскейлинг и кадрирование**: внутреннее 3D-разрешение от нативного `1x` до `8x`, фильтры **FSR 1 / FSR 3** и генерация кадров **FrameGen**, а также точная обрезка оверскана и сканлайнов (`overscan / scanline crop`) для широкоэкранных и 4:3 дисплеев.

### 3. Продвинутый движок 3D-глубины
- **7 режимов вывода стереоскопического 3D и параллакса**:
  1. `Off` (классический 2D вывод);
  2. `Gyro/Mouse Parallax 3D` (живой одноэкранный 3D-параллакс от гироскопа на Android или курсора мыши на Windows);
  3. `Anaglyph 3D` (цветовое разделение Red/Cyan);
  4. `SBS XR` (стереопара для XR-очков);
  5. `SBS Full` (полноформатная стереопара Side-by-Side);
  6. `Interlaced 3D` (чересстрочный 3D-вывод);
  7. `Cardboard VR` (режим гарнитур виртуальной реальности).
- **Регулировка глубины в реальном времени**: плавный аппаратный слайдер глубины `0-100` с мгновенным откликом в шейдере без перезапуска игры.

### 4. Интерфейс STORM, 30 3D-скинов Sega Saturn, 6-кнопочный оверлей и 3D Control Pad
- **Единый интерфейс STORM**: библиотека игр в стиле STORM DS / STORM 3DS с **9 темами оформления**, отображением обложек в виде **3D jewel-case коробок Sega Saturn**, карточек глассморфизма (`Glassmorphism`) или плоских карточек (`Flat`), а также информативными бейджами `SATURN`, `Region` (`JP`/`US`/`EU`), `Multi-Disc`, `RA`, `RUS` и `SGW`.
- **30 консольных 3D-скинов Sega Saturn и 3D-анимация запуска**: коллекция из 30 детализированных скинов от классической **Model 1 Gray** и **Model 2 White** до **Skeleton Smoke (This is Cool)**, **Hi-Saturn**, **V-Saturn**, **Derby Stallion** и аркадных **Astro City**, плюс фирменная **3D-анимация колец запуска Sega Saturn** при старте игры.
- **6-кнопочный оверлей и 3D Control Pad**: эргономичная раскладка `A/B/C/X/Y/Z` + `L/R` с переключением на аналоговый **Sega Saturn 3D Control Pad**, **34 темы оформления кнопок**, программируемые макро-кнопки **`Combo 1` / `Combo 2`**, нативный маппинг **8BitDo M30** и контроллеров **XInput**.

### 5. RetroAchievements (rcheevos 12.5.0), STORM GAMES WORLD и инструменты игрока
- **Нативная интеграция RetroAchievements (`rcheevos 12.5.0`, `RC_CONSOLE_SATURN`)**:
  - Точное хеширование `.chd`, `.cue` и `.m3u` образов через `libchdr`;
  - Строгий **Hardcore Gatekeeper** на уровне C++ ядра и UI (блокировка сохранений, читов, замедления и перемотки в Hardcore-режиме);
  - Уникальный клиентский `User-Agent` (`STORM_SATURN/1.15.0 (<OS>) <Core>/<Ver>`);
  - Безопасное хранение токена сессии через **Android Keystore (`AES/GCM`)** и **Windows DPAPI**;
  - **Offline Ledger + SmartSync** (накопление и доотправка достижений), **Rich Presence** и **Leaderboards**.
- **Интеграция со STORM GAMES WORLD**: прямой доступ к базе игр Sega Saturn (`platformId = 246`, `https://stormgamesworld.ru/`) и базе русских переводов (`https://stormgamesworld.ru/translations`) с проверкой подлинности переводов и бейджами обновлений.
- **Инструменты игрока и AI-функции**:
  - **11 слотов быстрого сохранения/загрузки** + стек отмены (**Undo**) + **Timeline** + **QuickResume**;
  - **Zstd Rewind**: кольцевая перемотка времени назад на базе сжатия Zstandard;
  - **SH-2 RAM Cheat Finder** и поддержка кодов **Action Replay**;
  - **Экранный AI-переводчик (`OCR + TTS`)** для японских и английских игр;
  - Интерфейс на **10 языках** и **двухзеркальное автообновление** (`GitHub Releases` + `STORM GAMES WORLD`).

---

## Что нового в версии 1.15.0

- **Обновлённая эталонная иконка без границ**: увеличенная и ещё более насыщенная неоновая иконка STORM SATURN без внешней рамки (Android Adaptive Icon + Splash + Windows x64), ставшая эталоном стиля для всех 7 эмуляторов STORM.
- **Полная унификация UI и управления**: единый интерфейс по стандарту STORM DS, 3D-скины Saturn, безелы, объёмные кнопки с анимацией нажатия, отключение/автоскрытие сенсорного управления, Fast-Forward `Hold`/`Toggle` и горячая кнопка вызова меню.
- **STORM CORE, STORM COMPILER и драйверы**: прокачка JIT и рендера, FSR1/FSR3, единый набор шейдеров, центр драйверов с полной поддержкой ARM Mali PanVK (`malisx2`), 12 языков и встроенные актуальные BIOS.

## Релиз 1.11.0

| Файл релиза | Платформа и формат | Ключевые возможности |
| --- | --- | --- |
| `STORM_SATURN_1.11.0.apk` | Android `10+` (`arm64-v8a` + `x86_64`) | Полный мультиядерный эмулятор Sega Saturn (STORM Unified Core, Beetle Saturn, Kronos, YabaSanshiro, Yabause), Vulkan + Adrenotools (`STORM_DRIVER`), `librashader`, 3D-глубина, 30 3D-скинов, `rcheevos 12.5.0`, AI OCR+TTS |
| `STORM_SATURN_1.11.0_Setup.exe` | Установщик для Windows 10/11 (x64) | Нативный клиент на Avalonia UI + SkiaSharp с STORM Unified Core, STORM Standalone (D3D12), Beetle Saturn, Kronos, YabaSanshiro, Yabause, `librashader`, поддержкой XInput / 8BitDo M30 и автообновлением |
| `STORM_SATURN_1.11.0_Windows_x64.zip` | Портативная сборка для Windows 10/11 (x64) | Полный автономный пакет без установки в систему с хранением настроек, BIOS, сохранений и кэша шейдеров рядом с исполняемым файлом |

---

## Сборка из исходного кода

### Требования (Android)
- **JDK**: `21`
- **Android SDK**: Platform `36` (`compileSdk = 36`, `minSdk = 29`)
- **Android NDK**: `28.0.13004108`
- **CMake**: `3.22.1+` + **Ninja**
- **Rust (`rustup` + `cargo`)**: канал `stable` с целями `aarch64-linux-android` и `x86_64-linux-android` (для сборки `librashader`)

### Требования (Windows x64)
- **.NET SDK**: `8.0+` (для **Avalonia UI** и **SkiaSharp**)
- **Visual Studio / MSVC 14.38+**, **CMake**, **Ninja**, **Windows SDK 10.0**
- **Inno Setup 6** (опционально, для сборки инсталлятора `STORM_SATURN_1.11.0_Setup.exe`)

### Команды сборки (Android и Windows x64)
```bash
git clone --recursive https://github.com/ReiKatari/STORM_SATURN.git
cd STORM_SATURN

# Низконагруженная релизная сборка Android
./gradlew assembleRelease --max-workers=3 -Dorg.gradle.priority=low
```

```powershell
# Низконагруженная сборка нативных ядер и Windows x64 пакета + инсталлятора
$env:CMAKE_BUILD_PARALLEL_LEVEL = "4"
powershell -ExecutionPolicy Bypass -File .\windows\Build_Installer.ps1
```

Готовые артефакты релиза сохраняются в папку `releases/`:
- `releases/STORM_SATURN_1.11.0.apk`
- `releases/STORM_SATURN_1.11.0_Setup.exe`
- `releases/STORM_SATURN_1.11.0_Windows_x64.zip`

---

## Благодарности и открытые проекты (Credits)

Проект **STORM SATURN** создан благодаря труду разработчиков и сообществ следующих открытых проектов:

- **STORM Saturn Core & Standalone C++20 Engine** - высокоточный конвейер эмуляции `SH-2` / `VDP1` / `VDP2` / `SCSP` с поддержкой Direct3D 12, Vulkan и профилей STORM Threaded.
- **[Beetle Saturn / Mednafen](https://github.com/libretro/beetle-saturn-libretro)** (**Mednafen Team** и **Libretro**) - проверенное временем точное ядро Sega Saturn (`1.32.1`).
- **[Kronos](https://github.com/FCare/Kronos)** (**FCare**) - расширенное ядро (`2.7.0`) с аппаратным рендерингом и поддержкой аркадной системы Sega ST-V.
- **[YabaSanshiro](https://github.com/devmiyax/yabause)** (**devmiyax**) - быстрое аппаратно-ускоренное ядро Sega Saturn (`3.4.2`) для мобильных и настольных систем.
- **[Yabause](https://github.com/libretro/yabause)** - классическое открытое ядро эмуляции Sega Saturn (`0.9.15`).
- **[Libretro & RetroArch](https://github.com/libretro)** - коллекция шейдеров Slang, база метаданных `core-info` и архив обложек `Sega - Saturn`.
- **[WatermelonDS](https://github.com/SapphireRhodonite/WatermelonDS)** и **[melonDS Android](https://github.com/rafaelvcaetano/melonDS-android)** (**SapphireRhodonite**, **RafaelVCA**) - архитектурная основа визуального интерфейса STORM, системы скинов и редактора оверлеев.
- **[RetroAchievements & rcheevos 12.5.0](https://github.com/RetroAchievements/rcheevos)** - официальная библиотека достижений, таблиц рекордов и Rich Presence (`RC_CONSOLE_SATURN`).
- **[librashader](https://github.com/SnowflakePowered/librashader)** (**SnowflakePowered**) - кроссплатформенный движок постобработки RetroArch `.slangp` шейдеров для Vulkan и OpenGL ES.
- **[libchdr](https://github.com/rtissera/libchdr)** (**rtissera**) - декодирование сжатых дисковых образов `.chd` и точный подсчет контрольных сумм для RetroAchievements.
- **[libadrenotools](https://github.com/bylaws/libadrenotools)** (**bylaws**), **Mesa Turnip** (**Kimchi**, **Mr. Purple**, **Weab-Chan**, **Whitebelyash**, **Vauzi**), **PanVK / `malisx2`** (**bmdhacks**) и **[STORM_DRIVER](https://github.com/ReiKatari/STORM_DRIVER)** - загрузка и база пользовательских графических драйверов Vulkan на Android.
- **Аудио, сжатие, UI и утилиты**: **Google Oboe** (низколатентный звук на Android), **Facebook Zstandard (`zstd`)**, **Avalonia UI** и **SkiaSharp** (настольный интерфейс Windows x64), **Jetpack Compose**, **Dagger Hilt**, **Room**, **Coil**, **OkHttp**, **Retrofit**, **Google ML Kit** (экранный OCR-перевод), **Apache Commons Compress**, **junrar**, **XZ for Java**, а также портал **[STORM GAMES WORLD](https://stormgamesworld.ru/)** за единую базу игр (`platformId = 246`) и русских локализаций.

---

## Конфиденциальность, лицензии и RetroAchievements

- **Политика конфиденциальности:** [PRIVACY_POLICY.md](PRIVACY_POLICY.md) (строго локальное хранение данных, шифрование токенов через Android Keystore `AES/GCM` и Windows DPAPI, ноль рекламы и телеметрии, полный перечень сетевых узлов).
- **Лицензии компонентов открытого ПО:** [LICENSES.md](LICENSES.md) (точные версии и лицензии всех 6 ядер Sega Saturn и сторонних библиотек).
- **Идентификация и соответствие правилам RetroAchievements:** STORM SATURN использует нативную библиотеку `rcheevos 12.5.0` (`RC_CONSOLE_SATURN`), передает собственный уникальный `User-Agent` формата `STORM_SATURN/1.15.0 (<OS>) <Core>/<Ver>` и обеспечивает строгий **Hardcore Gatekeeper** как в нативном C++ коде, так и на уровне пользовательского интерфейса.

---

## Лицензия

Исходный код STORM SATURN распространяется под лицензией **GNU General Public License 3.0 или новее** ([LICENSE](LICENSE)).
Проект является полностью некоммерческим: реклама, платный контент и скрытая монетизация отсутствуют.
