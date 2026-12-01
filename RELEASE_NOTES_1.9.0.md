# STORM SATURN 1.9.0

## Русский
- **Единое ядро `STORM Unified Core` и прокачанный `STORM`-компилятор**:
  - объединённый оркестратор подбирает оптимальный пайплайн (`Beetle Saturn JIT`, `Ymir Threaded`, `YabaSanshiro Dynarec`, `Kronos OpenGL`) и автоматически переключается на рабочий движок без блокировки запуска;
  - добавлен реальный W^X-аллокатор исполняемой памяти (`RETRO_ENVIRONMENT_GET_JIT_CAPABLE`, `EXEC_MEM_ALLOC/FREE`), профили исполнения и режимы компилятора (Безопасный / Сбалансированный JIT / Турбо / Экстрим с кэшем 32-256 МБ), включены реальные JIT-ключи (`beetle_saturn_sh2_jit`, `beetle_saturn_jit_scsp`, `beetle_saturn_jit_scu`, `ymir_sh2_clock`, `ymir_threaded_scsp`, `yabasanshiro_rbg_use_compute_shader`);
  - устранена подмена BIOS между регионами (`JP`/`US`/`EU`), исправлены lock-free ввод, освобождение Oboe-аудио и OpenGL контекстов, LUT/NEON-ускорение 3D-глубины и `MAILBOX` в Vulkan.
- **Поддержка `JVC Victor V-Saturn` и `Sega ST-V`**:
  - добавлен отдельный слот `vsaturn_bios.bin` с изолированным staging-каталогом без перезаписи системных BIOS, выбор модели консоли (глобально и на игру), бейджи `Saturn` / `V-Saturn` / `ST-V`;
  - добавлены 3D-скины и палитры кнопок `V-Saturn RG-JX1`, `V-Saturn RG-JX2`, `V-Saturn Crystal` и `ST-V Arcade`, а также вкладки `[Saturn] [V-Saturn] [ST-V]` в студии скинов (Android и Windows).
- **Драйверы Mali (`malisx2` / PanVK) и исправления видео**:
  - исправлен порядок аргументов `VulkanDriverInfo` с авто-починкой старых записей (устранён сырой путь `/data/user/0/...` вместо названия драйвера) и убрано наложение второго системного диалога в «Режиме драйвера»;
  - исправлена передача полного `.so`-пути кастомного драйвера в Vulkan, аппаратный опрос `nativeVkProbeInfo` (`0x13B5` Arm Mali), рекомендации `malisx2` и возвращены настройки `Freedreno`.
- **Полный паритет с `STORM DS`, `STORM 3DS` и `STORM GBCA`**:
  - обложки и бейджи теперь включены по умолчанию, бейдж региона (`JPN`/`USA`/`EUR`) больше не переносится на две строки;
  - улучшены 3D-анимации D-Pad, кнопок `ABC`/`XYZ` и стика 3D Control Pad, добавлено кэширование 3D-скинов в `ImageBitmap`, разблокирован широкий формат `16:9` / `Stretch` и убраны системные панели;
  - добавлена 4-поточная загрузка `ParallelRangeDownloader`, быстрый перебор зеркал `ExecutorCompletionService`, расширенные фильтры каталога `STORM GAMES WORLD` (включая `V-Saturn` и `ST-V`) и переключатель зеркал в окне обновлений Windows.

## English
- **`STORM Unified Core` & Upgraded `STORM` Compiler**:
  - Unified engine orchestration selects the best pipeline (`Beetle Saturn JIT`, `Ymir Threaded`, `YabaSanshiro Dynarec`, `Kronos OpenGL`) with automatic fallback so games launch reliably;
  - Real W^X executable memory allocator (`GET_JIT_CAPABLE`, `EXEC_MEM_ALLOC/FREE`), configurable compiler modes (Safe / Balanced JIT / Turbo / Extreme, 32-256 MB cache), real per-core JIT keys (`beetle_saturn_sh2_jit`, `beetle_saturn_jit_scsp`, `beetle_saturn_jit_scu`, `ymir_sh2_clock`, `ymir_threaded_scsp`, `yabasanshiro_rbg_use_compute_shader`), region-safe BIOS handling, lock-free input, Oboe UAF guard, PBO/WGL fixes, Vulkan `MAILBOX` presentation, and NEON/LUT post-processing.
- **`JVC Victor V-Saturn` & `Sega ST-V` Support**:
  - Dedicated `vsaturn_bios.bin` manager slot with isolated per-session staging, global/per-ROM console model switcher, platform pills (`Saturn`, `V-Saturn`, `ST-V`), new `V-Saturn RG-JX1`, `V-Saturn RG-JX2`, `V-Saturn Crystal`, and `ST-V Arcade` 3D skins and button palettes, and per-system studio tabs on Android & Windows.
- **Mali (`malisx2` / PanVK) & Driver Dialog Fixes**:
  - Fixed `VulkanDriverInfo` argument permutation with automatic migration (no more raw `/data/user/0/...` paths in Driver Mode), fixed double stacked dialog on Back, fixed full `.so` custom driver path loading + `nativeVkProbeInfo` hardware detection (`0x13B5` Arm Mali), `malisx2` summary recommendations, Panfrost/Panthor detection, and Freedreno settings sub-screen.
- **`STORM DS` / `STORM 3DS` / `STORM GBCA` UI & `STORM GAMES WORLD` Parity**:
  - Enabled covers & badges by default, fixed multi-line region pill wrapping (`JP\nN` -> single-line `JPN`), upgraded 3D touch control animations + cached `ImageBitmap` console skins + `16:9`/`Stretch` viewport expansion, added 4-chunk `ParallelRangeDownloader` + `ExecutorCompletionService` fast mirror probing, cross-mirror release notes merging, and upgraded Windows SGW store tabs/filters & update modal.

## Español
- **Núcleo unificado `STORM Unified Core` y compilador `STORM` mejorado**: asignador W^X real para JIT (`Beetle SH-2/SCSP/SCU JIT`, `Ymir Threaded`, `YabaSanshiro Dynarec`), aislamiento de BIOS por región y optimizaciones Vulkan/GLES3/Oboe.
- **Soporte de `JVC Victor V-Saturn` y `Sega ST-V`**: ranura `vsaturn_bios.bin`, skins 3D (`RG-JX1`, `RG-JX2`, `Crystal`) y paletas por sistema en Android y Windows.
- **Controladores Mali (`malisx2`/PanVK), UI y `STORM GAMES WORLD`**: corrección del diálogo doble y nombres de drivers Vulkan, insignias de región en una línea, carátulas activadas por defecto y descargas paralelas `ParallelRangeDownloader`.

## Français
- **Coeur unifié `STORM Unified Core` et compilateur `STORM` amélioré** : allocateur exécutable W^X réel pour JIT, sélection automatique du meilleur moteur, correctifs BIOS/Vulkan/Oboe/NEON.
- **Support `JVC Victor V-Saturn` et `Sega ST-V`** : emplacement `vsaturn_bios.bin`, skins 3D (`RG-JX1`, `RG-JX2`, `Crystal`) et thèmes de boutons dédiés sur Android et Windows.
- **Pilotes Mali (`malisx2`/PanVK), interface et `STORM GAMES WORLD`** : correction du double dialogue et des noms de pilotes, badge de région sur une seule ligne, jaquettes activées par défaut et téléchargement 4 flux `ParallelRangeDownloader`.

## Deutsch
- **Vereinheitlichter `STORM Unified Core` & verbesserter `STORM`-Compiler**: echter W^X-JIT-Allokator (`Beetle SH-2/SCSP/SCU JIT`, `Ymir Threaded`, `YabaSanshiro Dynarec`), saubere BIOS-Isolation sowie Vulkan/GLES3/Oboe-Optimierungen.
- **Unterstützung für `JVC Victor V-Saturn` & `Sega ST-V`**: eigener `vsaturn_bios.bin`-Slot, neue 3D-Skins (`RG-JX1`, `RG-JX2`, `Crystal`) und Tasten-Themes auf Android und Windows.
- **Mali-Treiber (`malisx2`/PanVK), UI & `STORM GAMES WORLD`**: doppelten Treiber-Dialog und Pfade behoben, einzeiliges Regions-Badge, Cover standardmäßig aktiv und 4-fach parallele Downloads (`ParallelRangeDownloader`).

## Italiano
- **Core unificato `STORM Unified Core` e compilatore `STORM` potenziato**: allocatore W^X reale per JIT, pianificatore multi-core con fallback automatico, isolamento BIOS e ottimizzazioni Vulkan/Oboe/NEON.
- **Supporto `JVC Victor V-Saturn` e `Sega ST-V`**: slot `vsaturn_bios.bin`, nuove skin 3D (`RG-JX1`, `RG-JX2`, `Crystal`) e temi pulsanti su Android e Windows.
- **Driver Mali (`malisx2`/PanVK), UI e `STORM GAMES WORLD`**: risolto doppio dialogo modalità driver, badge regione su riga singola, copertine attive di default e download parallelo `ParallelRangeDownloader`.

## Bahasa Indonesia
- **Core Terpadu `STORM Unified Core` & Kompilator `STORM` yang Ditingkatkan**: alokator memori eksekusi W^X nyata untuk JIT, pemilihan mesin otomatis, isolasi BIOS antar wilayah, dan optimasi Vulkan/Oboe.
- **Dukungan `JVC Victor V-Saturn` & `Sega ST-V`**: slot BIOS `vsaturn_bios.bin`, skin 3D (`RG-JX1`, `RG-JX2`, `Crystal`), dan palet tombol per sistem di Android dan Windows.
- **Driver Mali (`malisx2`/PanVK), UI & `STORM GAMES WORLD`**: perbaikan dialog ganda driver Vulkan, badge region satu baris rapi, sampul aktif secara default, dan unduhan cepat 4 bagian `ParallelRangeDownloader`.

## 日本語
- **統合コア `STORM Unified Core` と強化版 `STORM` コンパイラ**: 実行可能メモリ W^X アロケータと各種 JIT オプション（`Beetle SH-2/SCSP/SCU JIT`、`Ymir Threaded`、`YabaSanshiro Dynarec`）を有効化し、リージョン別 BIOS 隔離と Vulkan/Oboe/NEON 最適化を実装しました。
- **`JVC Victor V-Saturn` および `Sega ST-V` 対応**: 専用の `vsaturn_bios.bin` スロット、3D スキン（`RG-JX1`、`RG-JX2`、`Crystal`）とボタン配色を Android / Windows の両方に追加しました。
- **Mali (`malisx2` / PanVK) ドライバ、UI、`STORM GAMES WORLD` 互換強化**: ドライバ選択の二重ダイアログとパス表示不具合を修正し、リージョンバッジの1行表示、カバー画像の初期有効化、`ParallelRangeDownloader` による4並列ダウンロードに対応しました。

## Português
- **Núcleo unificado `STORM Unified Core` e compilador `STORM` aprimorado**: alocador W^X real para JIT, seleção automática de núcleo com fallback seguro, isolamento de BIOS e otimizações Vulkan/GLES3/Oboe.
- **Suporte a `JVC Victor V-Saturn` e `Sega ST-V`**: slot dedicado `vsaturn_bios.bin`, skins 3D (`RG-JX1`, `RG-JX2`, `Crystal`) e paletas por sistema no Android e Windows.
- **Drivers Mali (`malisx2`/PanVK), UI e `STORM GAMES WORLD`**: correção de diálogo duplo de driver e caminhos crus, badge de região em linha única, capas ativadas por padrão e download paralelo `ParallelRangeDownloader`.

## 简体中文
- **统一核心 `STORM Unified Core` 与升级版 `STORM` 编译器**：新增 W^X 可执行内存分配器并全面打通真实 JIT 选项（`Beetle SH-2/SCSP/SCU JIT`、`Ymir Threaded`、`YabaSanshiro Dynarec`），修复跨区 BIOS 污染、无锁输入及 Vulkan/Oboe/NEON 性能瓶颈。
- **新增 `JVC Victor V-Saturn` 与 `Sega ST-V` 支持**：独立 `vsaturn_bios.bin` 管理槽位与会话级隔离目录，并在 Android 与 Windows 上提供 `RG-JX1`、`RG-JX2`、`Crystal` 等 3D 机身皮肤与专属按键配色。
- **Mali 驱动 (`malisx2`/PanVK)、界面与 `STORM GAMES WORLD` 对齐**：修复驱动模式双弹窗及路径显示异常、修复地区徽章换行问题、默认开启封面与徽章，并接入 4 线程 `ParallelRangeDownloader` 与 Windows 商店完整筛选功能。
