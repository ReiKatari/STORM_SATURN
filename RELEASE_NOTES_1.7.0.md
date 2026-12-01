# STORM SATURN 1.7.0

## Русский
- **Ускорение ядер и оптимизация рендеринга**: добавлены `-O3`/`-fno-math-errno` и `armv8-a+simd+crc` для CMake/Zstd на `arm64-v8a`, двойная буферизация видеокадров (swap без блокировки `core_mu`), NEON-конвертация `XRGB8888 -> RGBA8888`, безделительная распаковка `RGB565`/`0RGB1555`, трекинг текущего EGL-потока без лишних `eglMakeCurrent`, double-buffered swapchain/staging в Vulkan (`kMaxFramesInFlight = 2`), потокобезопасный lock-free SPSC-ринг `AudioDsp`/`Oboe` и фоновый поток Zstd-сжатия перемотки (`Rewind`).
- **Исправление зависания и чёрного экрана при запуске игр**: убрана блокирующая синхронизация UI-потока при создании/уничтожении Vulkan `SurfaceView`, добавлен автоматический откат на OpenGL ES 3.2 при сбое `nativeVkInit()`, пейсинг эмуляции по кадрам в GLES3, сокращены таймауты загрузки инструментов BIOS и отключён блокирующий хеш образа диска на старте.
- **Меню паузы во время игры 1-в-1 с `STORM DS`**: полностью переделан экран паузы (`SaturnPauseMenuOverlay` + `PauseMenuCustomizerDialog`) - единая плоская сетка плиток без лишних карточек, баннер с обложкой, названием, часами, батареей и длительностью сессии, панель быстрых слотов, компактный 3D-слайдер при активном 3D и редактор порядка/видимости кнопок; обновлена пружинная `ValueAnimator`-анимация и отклик кнопок сенсорного оверлея.
- **Паритет настроек графики и удаление дубликатов**: убрано 6 дублирующих пунктов настроек (включая `Резервный HLE BIOS` в `Система Saturn` и дубль региона в менеджере BIOS/картриджей, а также дубли пресетов шейдеров, картриджей и перемотки); графический движок, быстрые профили, подтверждение генерации кадров, пресеты FSR (`3.0x`/`2.5x`/`2.0x`/`1.5x`), 3D-глубина, Центр драйверов Vulkan (`5` пунктов) и контраст тем выровнены по `STORM DS`, добавлена полная русская локализация списков видео и процессора.
- **Обложки и бейджи RetroAchievements на главной**: кэш индексов и совпадений перенесён в всегда доступный внутренний каталог `filesDir`, добавлен мгновенный перезапуск скачивания индекса и обновление плиток при включении тумблеров, улучшен матчинг модифицированных названий, подключён `rom_ra_badges_enabled` и добавлен быстрый пункт `Обложки и бейджи` в меню `⋮` на главной (раздел `Настройки -> ROM-файлы`).

## English
- **Deep core & rendering optimization**: enabled `-fno-math-errno` and `armv8-a+simd+crc` for CMake/Zstd on `arm64-v8a`, lock-decoupled double-buffered frame swap (`frame_mu`), ARM64 NEON `XRGB8888 -> RGBA8888` conversion, division-free `RGB565`/`0RGB1555` bit replication, redundant `eglMakeCurrent` elision, `kMaxFramesInFlight = 2` Vulkan double-buffering, lock-free SPSC `AudioDsp`/`Oboe` audio ring, and async Zstd Rewind compression thread.
- **Game launch freeze & black-screen fix**: eliminated blocking UI-thread locks during Vulkan surface lifecycle, added automatic runtime Vulkan -> OpenGL ES 3.2 fallback, high-precision `nanoTime` frame pacing in GLES3, faster BIOS download timeouts, HLE fallback when offline, and non-blocking disc inspection at boot.
- **Exact `STORM DS` in-game Pause Menu & touch overlay animations**: rebuilt `SaturnPauseMenuOverlay` and `PauseMenuCustomizerDialog` to 1-to-1 `STORM DS` layout (cardless flat tile grid, compact ROM banner with clock/battery/session timer, quick-slot bar, contextual 3D slider, button order/visibility customizer) and upgraded `ValueAnimator` spring press/release animations across touch buttons and D-pad.
- **Settings deduplication & `STORM DS` Video UI parity**: removed 6 duplicate settings across System, BIOS Manager, and Video; aligned Quick Graphics Presets, Frame Generation confirmation, FSR presets (`3.0x`/`2.5x`/`2.0x`/`1.5x`), 3D Depth controls, 5-item Vulkan Driver Center, immersive driver hub insets, WCAG theme contrast, and Russian localization arrays with `STORM DS`.
- **Home covers & RetroAchievements badges fix**: moved index/match cache to always-writable `filesDir` with legacy migration, added immediate retry and tile refresh when cover toggles change, improved modded ROM title normalization, wired `rom_ra_badges_enabled`, and added a 1-tap `Covers & Badges` shortcut in the Home overflow menu (`Settings -> ROMs`).

## Deutsch
- **Tiefgreifende Kern- & Render-Optimierung**: `armv8-a+simd+crc` fuer CMake/Zstd, entkoppelter Frame-Swap, NEON-Farbkonvertierung, redundante `eglMakeCurrent`-Aufrufe entfernt, `kMaxFramesInFlight = 2` im Vulkan-Renderer, Lock-free SPSC-Audio-Ring und asynchroner Zstd-Rewind-Thread.
- **Fix fuer Spielstart-Haenger & Schwarzbild**: blockierfreie Vulkan-Surface-Steuerung, automatischer Fallback auf GLES 3.2, praezises Frame-Pacing, kuerzere BIOS-Timeouts und nicht-blockierender Disk-Start.
- **Pausenmenue & Overlay-Animationen im `STORM DS`-Design**: komplettes flaches `STORM DS`-Kachelmenue mit Live-Uhr/Akku, Quick-Slots und Anpassungs-Dialog sowie sanften `ValueAnimator`-Federanimationen fuer Touch-Buttons.
- **Einstellungs-Dubletten bereinigt & Video-UI angeglichen**: 6 doppelte Punkte (inkl. `HLE BIOS`-Duplikat) entfernt; Grafik-Presets, Frame-Generation-Dialog, FSR (`3.0x`-`1.5x`), 3D-Tiefe und Vulkan-Treiber-Center vollstaendig angeglichen.
- **Cover & RetroAchievements-Abzeichen repariert**: robuster Cache im `filesDir`, sofortige Aktualisierung beim Einschalten und Schnellzugriff `Cover & Abzeichen` im Hauptmenue `⋮`.

## Español
- **Optimizacion profunda de nucleos y renderizado**: `armv8-a+simd+crc`, doble buffer desacoplado de fotogramas, conversion NEON `XRGB8888`, menos cambios redundantes de contexto EGL, doble buffer en Vulkan (`kMaxFramesInFlight = 2`), anillo SPSC sin bloqueos en `AudioDsp`/`Oboe` y compresion Zstd en hilo secundario para Rewind.
- **Correccion de bloqueos y pantalla negra al iniciar**: gestion asincrona de superficie Vulkan con respaldo automatico a GLES 3.2, control preciso de fotogramas y tiempos de espera optimizados.
- **Menu de pausa 1:1 con `STORM DS` y animaciones tactiles**: rejilla plana con estado de bateria/hora/sesion, ranuras rapidas, personalizador de orden y animaciones suaves `ValueAnimator` en botones y cruceta.
- **Eliminacion de ajustes duplicados y paridad visual**: 6 ajustes duplicados eliminados (incluido el duplicado de `HLE BIOS`), ademas de perfiles graficos rapidos, confirmacion de Frame Generation, FSR (`3.0x`-`1.5x`), profundidad 3D y Centro de drivers Vulkan alineados con `STORM DS`.
- **Portadas e insignias en inicio**: cache estable en `filesDir`, recarga automatica al activar los interruptores, mejor deteccion de mods y acceso rapido en el menu `⋮`.

## Français
- **Optimisation avancee des coeurs et du rendu** : `armv8-a+simd+crc`, double tampon video decouple, conversion NEON `XRGB8888`, suppression des `eglMakeCurrent` redondants, double tampon Vulkan (`kMaxFramesInFlight = 2`), tampon audio SPSC sans verrou et compression Zstd asynchrone pour le rembobinage.
- **Correction des blocages et ecrans noirs au lancement** : cycle de vie Vulkan non bloquant, repli automatique vers GLES 3.2, cadence d'images stabilisee et lecture disque non bloquante.
- **Menu pause identique a `STORM DS` et animations tactiles** : grille fluide sans bordures superflues, heure/batterie/session, emplacements rapides, editeur de tuiles et animations a ressort `ValueAnimator`.
- **Suppression des doublons et parite video `STORM DS`** : 6 doublons supprimes (dont le doublon `HLE BIOS`), profils rapides, dialogue Frame Generation, prereglages FSR (`3.0x`-`1.5x`), profondeur 3D et Centre de pilotes Vulkan harmonises.
- **Correction des jaquettes et badges RetroAchievements** : cache fiable dans `filesDir`, rafraichissement immediat a l'activation et raccourci direct dans le menu `⋮`.

## Bahasa Indonesia
- **Optimasi mendalam inti & rendering**: `armv8-a+simd+crc`, double-buffering frame terpisah, konversi warna NEON `XRGB8888`, pengurangan `eglMakeCurrent`, Vulkan `kMaxFramesInFlight = 2`, ring audio SPSC lock-free, serta thread kompresi Zstd untuk Rewind.
- **Perbaikan macet & layar hitam saat meluncurkan gim**: sinkronisasi permukaan Vulkan non-blocking, fallback otomatis ke GLES 3.2, frame pacing akurat, dan batas waktu unduhan BIOS lebih singkat.
- **Menu Jeda identik dengan `STORM DS` & animasi tombol**: tata letak petak datar dengan jam/baterai/durasi sesi, slot cepat, pengatur visibilitas tombol, serta animasi pegas `ValueAnimator` pada tombol sentuh dan D-pad.
- **Penghapusan pengaturan ganda & paritas visual `STORM DS`**: 6 opsi ganda dihapus (termasuk duplikat `HLE BIOS`), profil grafis cepat, konfirmasi Frame Generation, preset FSR (`3.0x`-`1.5x`), kedalaman 3D, dan Pusat Driver Vulkan diselaraskan.
- **Perbaikan sampul & lencana di beranda**: cache internal `filesDir`, pembaruan otomatis saat sakelar diaktifkan, pengenalan judul mod lebih baik, dan pintasan `Sampul & Lencana` di menu `⋮`.

## Italiano
- **Ottimizzazione profonda dei core e del rendering**: `armv8-a+simd+crc`, doppio buffer fotogrammi disaccoppiato, conversione NEON `XRGB8888`, riduzione di `eglMakeCurrent`, Vulkan `kMaxFramesInFlight = 2`, ring audio SPSC lock-free e thread asincrono Zstd per Rewind.
- **Risoluzione blocchi e schermo nero all'avvio**: gestione asincrona delle superfici Vulkan con fallback automatico a GLES 3.2, frame pacing stabile e lettura disco non bloccante.
- **Menu di pausa 1:1 con `STORM DS` e animazioni touch**: griglia compatta senza card superflue, banner con orologio/batteria/sessione, slot rapidi, personalizzazione pulsanti e animazioni elastiche `ValueAnimator`.
- **Rimozione duplicati e parita grafica con `STORM DS`**: rimosse 6 impostazioni duplicate (incluso il duplicato `HLE BIOS`), profili rapidi, conferma Frame Generation, preset FSR (`3.0x`-`1.5x`), profondita 3D e Centro driver Vulkan uniformati.
- **Fix copertine e badge in home**: cache affidabile in `filesDir`, aggiornamento immediato all'attivazione e scorciatoia rapida nel menu `⋮`.

## 日本語
- **コア・描画パイプラインの徹底最適化**: `arm64-v8a` 向け `armv8-a+simd+crc`、ロック競合のないダブルバッファ・フレームスワップ、NEON `XRGB8888 -> RGBA8888` 変換、`eglMakeCurrent` 削減、Vulkan `kMaxFramesInFlight = 2`、ロックフリーSPSCオーディオリング、Zstd巻き戻しバックグラウンド圧縮を実装しました。
- **ゲーム起動時のフリーズ・黒画面を修正**: Vulkanサーフェス生成時のUIスレッド待機を解消し、GLES 3.2自動フォールバック、高精度フレームペーシング、BIOSダウンロードタイムアウト短縮、起動時の非同期ディスク検証を導入しました。
- **ゲーム内ポーズメニューを `STORM DS` 準拠に刷新＆タッチ演出強化**: `STORM DS` と同一のフラットグリッド・時刻/バッテリー/プレイ時間バナー・クイックスロット・配置カスタマイザーを採用し、`ValueAnimator` による滑らかな押下スプリングアニメーションを実装しました。
- **重複設定の整理と映像設定の `STORM DS` 完全統一**: `HLE BIOS` などの重複項目6件を削除し、クイックプロファイル・フレーム生成確認・FSRプリセット (`3.0x`-`1.5x`)・3D深度・5項目のVulkanドライバーセンターを `STORM DS` と統一しました。
- **ホーム画面カバーアート・実績バッジ表示を修正**: 書き込み可能な `filesDir` キャッシュへの移行、設定変更時の即時再取得、MODタイトル名の照合強化、`rom_ra_badges_enabled` 連携、メニュー `⋮` からのショートカットを追加しました。

## Português
- **Otimizacao profunda de nucleos e renderizacao**: `armv8-a+simd+crc`, troca dupla de quadros sem bloqueio de mutex, conversao NEON `XRGB8888`, menos chamadas `eglMakeCurrent`, Vulkan `kMaxFramesInFlight = 2`, ring de audio SPSC lock-free e thread Zstd em segundo plano no Rewind.
- **Correcao de travamentos e tela preta ao iniciar**: ciclo de superficie Vulkan sem travar a UI, fallback automatico para GLES 3.2, controle fino de quadros e leitura nao bloqueante de disco.
- **Menu de pausa 1:1 com `STORM DS` e animacoes tateis**: grade limpa com relogio/bateria/sessao, slots rapidos, editor de botoes e animacoes elasticas com `ValueAnimator` nos controles.
- **Remocao de duplicatas e paridade visual com `STORM DS`**: 6 opcoes duplicadas removidas (incluindo `HLE BIOS`), perfis rapidos, confirmacao de Frame Generation, presets FSR (`3.0x`-`1.5x`), profundidade 3D e Central de drivers Vulkan alinhados.
- **Correcao de capas e emblemas na tela inicial**: cache garantido em `filesDir`, atualizacao imediata ao ativar chaves, melhor deteccao de mods e atalho direto no menu `⋮`.

## 简体中文
- **深度优化模拟核心与渲染管线**: 为 `arm64-v8a` 启用 `armv8-a+simd+crc`，新增无锁争用双缓冲帧交换、NEON `XRGB8888` 转换、减少冗余 `eglMakeCurrent`、Vulkan 双重飞行帧缓冲 (`kMaxFramesInFlight = 2`)、无锁 SPSC 音频环形队列以及 Zstd 后台线程压缩回溯。
- **修复游戏启动卡死与黑屏问题**: 消除 Vulkan 表面初始化时的主线程阻塞，新增 GLES 3.2 自动回退、高精度帧率控制、缩短 BIOS 工具超时并移除启动时阻塞式光盘全量哈希。
- **完全对齐 `STORM DS` 局内暂停菜单与触控动画**: 重构 `SaturnPauseMenuOverlay` 与自定义弹窗 (简洁平铺网格、时钟/电量/时长横幅、快捷存档栏与排序编辑)，并为触控按键与十字键加入 `ValueAnimator` 弹性缩放动画。
- **清理重复设置项并统一视频界面视觉风格**: 移除 6 处重复设置 (含 `HLE BIOS` 重复项)，并将图形预设、帧生成确认弹窗、FSR 画质预设 (`3.0x`-`1.5x`)、3D 深度调节与 5 项 Vulkan 驱动中心全面对齐 `STORM DS`。
- **修复主界面封面与成就徽章显示**: 将索引缓存迁至可写 `filesDir`，开启开关即刻重新拉取并刷新卡片，增强改版 ROM 标题匹配，接入 `rom_ra_badges_enabled` 并在主页 `⋮` 菜单新增快捷入口。
