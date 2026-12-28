# Third-Party Notices - STORM SATURN

**STORM SATURN** incorporates or interacts with open-source software, emulation cores, libraries, standards, and utilities developed by their respective authors. All trademarks and copyrights belong to their respective owners.

## Attributed Components and Upstream Projects

### Ядра эмуляции и референсы

- **[Beetle Saturn / Mednafen](https://github.com/libretro/beetle-saturn-libretro)** (**Mednafen Team** и **Libretro**) - проверенное временем точное ядро Sega Saturn.
- **[Kronos](https://github.com/FCare/Kronos)** (**FCare**) - расширенное ядро с аппаратным рендерингом и поддержкой аркадной системы Sega ST-V.
- **[YabaSanshiro](https://github.com/devmiyax/yabause)** (**devmiyax**) - быстрое аппаратно-ускоренное ядро Sega Saturn для мобильных и настольных систем.
- **[Yabause](https://github.com/libretro/yabause)** - классическое открытое ядро эмуляции Sega Saturn.
- **[Libretro & RetroArch](https://github.com/libretro)** - коллекция шейдеров Slang, база метаданных `core-info` и архив обложек `Sega - Saturn`.

### Форматы, архивы, аудио и образы

- **Аудио, сжатие, UI и утилиты**: **Google Oboe**, **Facebook Zstandard (`zstd`)**, **Jetpack Compose**, **Dagger Hilt**, **Room**, **Coil**, **OkHttp**, **Retrofit**, **Google ML Kit**, **Apache Commons Compress**, **junrar** и **XZ for Java**.

### Шейдеры, графика и масштабирование

- **[Ymir](https://github.com/ymir-emu/Ymir)** (**StrikerX3**) и **[Emir](https://github.com/warmenhoven/Emir)** - точная C++20 эмуляция `SH-2` / `VDP1` / `VDP2` / `SCSP` с поддержкой Direct3D 12, Vulkan и многопоточности.
- **[librashader](https://github.com/SnowflakePowered/librashader)** (**SnowflakePowered**) - кроссплатформенный движок постобработки RetroArch `.slangp` шейдеров для Vulkan и OpenGL ES.

### Библиотеки, интерфейсные фреймворки и рантаймы

- **Rust, Tao, Wry, Axum, Tokio, WebView2, WASAPI, XInput, WebGL2:** авторы и сообщества соответствующих открытых проектов - основа нового настольного клиента Windows.

### Драйверы GPU

- **[libadrenotools](https://github.com/bylaws/libadrenotools)** (**bylaws**), **Mesa Turnip** (**Kimchi**, **Mr. Purple**, **Weab-Chan**, **Whitebelyash**, **Vauzi**) и **PanVK / `malisx2`** (**bmdhacks**) - загрузка и поддержка пользовательских графических драйверов Vulkan на Android.

### Инструменты, сервисы и тестирование

- **[RetroAchievements & rcheevos ](https://github.com/RetroAchievements/rcheevos)** - официальная библиотека достижений, таблиц рекордов и Rich Presence (`RC_CONSOLE_SATURN`).
- **[libchdr](https://github.com/rtissera/libchdr)** (**rtissera**) - декодирование сжатых дисковых образов `.chd` и точный подсчет контрольных сумм для RetroAchievements.

## Prebuilt Native Libraries (Android `jniLibs`)

The repository includes prebuilt native shared libraries required for reproducible Android APK packaging:

- `app/src/main/jniLibs/arm64-v8a/liblibrashader.so`
- `app/src/main/jniLibs/x86_64/liblibrashader.so`

## License Compliance

Upstream third-party components retain their original licenses (MIT, Apache-2.0, BSD, MPL-2.0, LGPL, or GPL as specified in their respective source trees and upstream repositories).
