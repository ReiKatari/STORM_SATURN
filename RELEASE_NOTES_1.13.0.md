# STORM SATURN 1.13.0

## Русский
- **Интеграция доработок ALL FORKS и синхронизация со стандартом STORM DS**:
  - сохранены и объединены все улучшения из ветки ALL FORKS (`STORM CORE` / `STORM COMPILER`, профиль `STORM THREADED`, `STORM TURBO`, Vulkan по умолчанию, масштабирование до `16x`, фильтры `FSR1`/`FSR3`, нормализация регионов `USA`/`EUR`/`JPN`/`WW`, двухпанельный каталог STORM GAMES WORLD и телеметрия достижений на Windows);
  - меню паузы на Android (`SaturnPauseMenuOverlay`) и Windows (`SaturnPauseOverlay`) полностью приведено к стандарту `STORM DS` (с обложкой игры, панелью быстрых слотов, переключателем режима контроллера `6B` / `3D Control Pad`, вынесенной настройкой 3D-глубины в окно раскладки экрана и единым циклом возврата из подменю).
- **3D-корпус по умолчанию отключен и исправлены перекрытия настроек экрана**:
  - декоративный 3D-корпус консоли по умолчанию выключен на Android и Windows (при выключении игровой экран открывается во всю доступную область без лишних отступов) и управляется отдельным переключателем в настройках видео;
  - устранены перекрытия кнопок, ползунков, полей ввода и заголовков в настройках экрана, редакторе раскладок, диалогах настроек и модальных окнах Windows (добавлены корректные системные отступы, ограничения барьеров и скроллинг).
- **Полные названия поддерживаемых платформ в STORM GAMES WORLD и библиотеке**:
  - в каталоге STORM GAMES WORLD и фильтрах библиотеки на Android и Windows добавлены отдельные фильтры с полными названиями всех поддерживаемых систем: `Sega Saturn`, `JVC Victor V-Saturn` и `Sega ST-V`, со счетчиками и строгой фильтрацией без сокращений и скрытия нулевых разделов.
- **Глубокая оптимизация скорости эмуляции и реальный Fast-Forward**:
  - на ARM64 Android гибридный авто-маршрутизатор `STORM COMPILER` в первую очередь задействует SH-2 dynarec и аппаратный рендер OpenGL ES 3.2, добавлен fallback `memfd_create` с двойным маппингом RX/RW для Android 14-16 и исправлен `sh2_interleave`;
  - внедрен асинхронный двойной PBO-ридер (`GL_PIXEL_PACK_BUFFER` ping-pong), NEON/SSE2-векторизация и zero-copy передача кадра в Vulkan (`storm_saturn_acquire_front_frame`/`storm_saturn_release_front_frame`);
  - реализовано пакетное выполнение кадров `storm_saturn_run_frames` с пропуском промежуточной растеризации VDP, ресемплинга аудио, CPU-постобработки и сериализации перемотки, а также поддержкой `MAILBOX`/`IMMEDIATE` для реального кратного ускорения выше 60 Гц.

## English
- **ALL FORKS integration and full STORM DS parity**:
  - preserves all ALL FORKS improvements (`STORM CORE` / `STORM COMPILER`, `STORM THREADED`, `STORM TURBO`, Vulkan default, up to `16x` resolution scaling, `FSR1`/`FSR3`, normalized `USA`/`EUR`/`JPN`/`WW` regions, two-pane SGW store and Windows achievements telemetry);
  - brings both Android (`SaturnPauseMenuOverlay`) and Windows (`SaturnPauseOverlay`) pause menus to 1-to-1 `STORM DS` parity with game cover header, quick slot bar, live `6-Button` / `3D Control Pad` switcher, 3D depth controls placed cleanly in Screen Layout, and sub-overlay reopen flow.
- **3D Console Chassis off by default & Screen Settings overlap fixes**:
  - disabled the 3D console chassis by default on Android and Windows (expanding the clean game viewport automatically) with a dedicated Settings toggle to enable or disable it at any time;
  - fixed overlapping buttons, sliders, text fields, and headers in Screen Layout, Layout Editor, Compose settings dialogs, and Windows modals.
- **Full platform names in STORM GAMES WORLD and Library**:
  - both STORM GAMES WORLD and Library filters on Android and Windows now display full non-abbreviated platform pills with counts for `Sega Saturn`, `JVC Victor V-Saturn`, and `Sega ST-V`.
- **Deep performance and Fast-Forward optimization**:
  - ARM64 Android hybrid routing prioritizes SH-2 dynarec + hardware GLES3, adds `memfd_create` dual-map JIT allocation, double-buffered async `GL_PIXEL_PACK_BUFFER` readback with NEON/SSE2 copy, and zero-copy Vulkan staging upload;
  - adds batched `storm_saturn_run_frames` execution skipping intermediate video/audio/CPU post-process/rewind and supporting `MAILBOX`/`IMMEDIATE` present modes for true multi-x speedups beyond 60 Hz VSync.

## Deutsch
- Vollstaendige Uebernahme der ALL-FORKS-Verbesserungen und 1:1-Anpassung des Pause-Menues auf Android und Windows an `STORM DS` inklusive `6B`/`3D`-Controller-Umschalter.
- Das 3D-Konsolengehaeuse ist nun standardmaessig deaktiviert (mit eigenem Schalter in den Videoeinstellungen), und alle Ueberlappungen von Schaltflaechen, Reglern und Feldern in den Bildschirmeinstellungen und im Layout-Editor wurden behoben.
- Vollstaendige Plattformnamen (`Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`) in STORM GAMES WORLD und der Spielebibliothek auf Android und Windows.
- Tiefgreifende Leistungs- und Fast-Forward-Optimierung: asynchrones Doppel-PBO-Readback, NEON/SSE2, Zero-Copy-Vulkan-Upload, `memfd_create`, `storm_saturn_run_frames` im Batch und `MAILBOX`/`IMMEDIATE`.

## Francais
- Integration des ameliorations ALL FORKS et alignement 1:1 du menu Pause Android/Windows sur `STORM DS` avec bascule manette `6B` / `3D Control Pad`.
- Le chassis console 3D est desactive par defaut (avec interrupteur dedie dans les parametres video) et tous les chevauchements de boutons, curseurs et champs dans les parametres d'ecran et l'editeur de disposition ont ete corriges.
- Noms complets des plateformes (`Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`) dans les filtres STORM GAMES WORLD et bibliotheque.
- Optimisation des performances et de l'avance rapide : PBO double tampon asynchrone, NEON/SSE2, transfert Vulkan zero-copie, `storm_saturn_run_frames` en lot et modes `MAILBOX`/`IMMEDIATE`.

## Espanol
- Integracion de mejoras ALL FORKS y paridad 1:1 del menu de pausa en Android y Windows con `STORM DS`, incluido cambio rapido de mando `6B` / `3D Control Pad`.
- El chasis 3D de la consola viene desactivado por defecto (con interruptor propio en ajustes de video) y se corrigieron todos los solapamientos de botones, controles y campos en ajustes de pantalla y editor de disposicion.
- Filtros con nombres completos (`Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`) en STORM GAMES WORLD y en la biblioteca.
- Optimizacion de rendimiento y avance rapido: PBO doble asincrono, NEON/SSE2, subida Vulkan sin copias extras, ejecucion por lotes `storm_saturn_run_frames` y modos `MAILBOX`/`IMMEDIATE`.

## Italiano
- Integrazione dei miglioramenti ALL FORKS e parita 1:1 del menu Pausa Android/Windows con `STORM DS`, incluso selettore controller `6B` / `3D Control Pad`.
- Lo chassis 3D della console e ora disattivato per impostazione predefinita (con interruttore dedicato nelle impostazioni video) e tutte le sovrapposizioni tra pulsanti, cursori e campi nelle impostazioni schermo ed editor layout sono state risolte.
- Nomi completi (`Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`) nei filtri di STORM GAMES WORLD e libreria.
- Ottimizzazione di prestazioni e avanzamento rapido: readback asincrono PBO a doppio buffer, NEON/SSE2, caricamento Vulkan zero-copy, `storm_saturn_run_frames` e modalita `MAILBOX`/`IMMEDIATE`.

## Portugues (Brasil)
- Integracao das melhorias ALL FORKS e paridade 1:1 do menu de Pausa no Android e Windows com `STORM DS`, incluindo alternancia de controle `6B` / `3D Control Pad`.
- A carcaca 3D do console agora vem desativada por padrao (com chave propria nas configuracoes de video) e todas as sobreposicoes de botoes, controles e campos nas configuracoes de tela e editor de layout foram corrigidas.
- Filtros com nomes completos (`Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`) no STORM GAMES WORLD e na biblioteca.
- Otimizacao profunda de desempenho e avanco rapido: PBO duplo assincrono, NEON/SSE2, envio Vulkan sem copias extras, `storm_saturn_run_frames` em lote e modos `MAILBOX`/`IMMEDIATE`.

## 日本語
- ALL FORKS の改善内容を統合し、Android / Windows のポーズ画面を `STORM DS` と1対1で統一 (`6B` / `3D Control Pad` 切替に対応)。
- 3D本体シャーシを標準でオフに変更し (ビデオ設定に専用スイッチを追加)、画面設定やレイアウトエディタ内のボタン・スライダー・入力欄の重なりを解消。
- STORM GAMES WORLD とゲームライブラリのフィルタに全対応プラットフォームの正式名称 (`Sega Saturn`、`JVC Victor V-Saturn`、`Sega ST-V`) を追加。
- 非同期ダブル PBO、NEON/SSE2、ゼロコピー Vulkan 転送、`storm_saturn_run_frames` バッチ実行、`MAILBOX`/`IMMEDIATE` により速度と倍速 (Fast-Forward) を大幅高速化。

## 简体中文
- 完整整合 ALL FORKS 改进，并将 Android 与 Windows 暂停菜单与 `STORM DS` 实现 1:1 统一，支持实时切换 `6B` / `3D Control Pad` 手柄模式。
- 3D 主机外壳默认关闭（并在视频设置中提供独立开关），同时修复了屏幕设置与布局编辑器中按钮、滑块及输入框相互遮挡重叠的问题。
- 在 STORM GAMES WORLD 与游戏库筛选栏中显示所有支持平台的完整名称 (`Sega Saturn`、`JVC Victor V-Saturn`、`Sega ST-V`)。
- 异步双缓冲 PBO 回读、NEON/SSE2 优化、零拷贝 Vulkan 上传、`storm_saturn_run_frames` 批量执行与 `MAILBOX`/`IMMEDIATE` 模式带来实质性的倍速快进体验。

## Bahasa Indonesia
- Mengintegrasikan seluruh peningkatan ALL FORKS serta menyamakan menu jeda Android dan Windows 1-banding-1 dengan `STORM DS` termasuk tombol mode kontroler `6B` / `3D Control Pad`.
- Bodi konsol 3D kini mati secara bawaan (dengan sakelar khusus di pengaturan video) dan semua elemen tombol, slider, serta kolom yang saling menumpuk di pengaturan layar dan editor tata letak telah diperbaiki.
- Menampilkan nama lengkap semua platform yang didukung (`Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`) pada filter STORM GAMES WORLD dan pustaka gim.
- Pembacaan balik PBO ganda asinkron, NEON/SSE2, unggah Vulkan tanpa salinan tambahan, `storm_saturn_run_frames`, serta mode `MAILBOX`/`IMMEDIATE` menghadirkan percepatan Fast-Forward yang jauh lebih kencang.
