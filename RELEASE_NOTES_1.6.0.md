# STORM SATURN 1.6.0

## Русский
- **Окно обновлений и зеркала `STORM GAMES WORLD`**: карточка обновления и окно ошибки выровнены по `STORM DS` (с сохранением полноэкранного режима без системных панелей), исправлено сохранение пропущенной версии и троттлинг проверок, включён парсинг канала обновлений, параллельный опрос 4 API-зеркал SGW через `SgwSmartDns` и фоновая загрузка с резервными источниками.
- **Паритет настроек графики с `STORM DS`**: приведены к единому стилю графический движок (чистый `%s` summary, блокировка в игре, проверка Vulkan при выборе и каскадное скрытие категории драйвера), пресеты качества FSR (всегда доступный слайдер резкости RCAS с синхронизацией пресетов), ползунки режима 3D-глубины (открытие Compose-диалога `SettingsSeekBarDialogContent` по нажатию) и Центр драйверов Vulkan (ключ `video_vulkan_driver_cat` и динамическая сводка активного/рекомендуемого/заблокированного драйвера).
- **Исправление сжатия/поломки видео и наезда кнопок `C1`/`C2`**: предаллоцирован HW GL FBO `1408x1152` и исправлен `hw_gl_readback_rgba` при смене разрешения без чёрных полей, добавлено пропорциональное масштабирование `nativeSetViewportRect` от размеров root, согласован `preTransform`/`swap_extent_` в Vulkan, синхронизированы `renderSurfaceLock`/`activityPaused`, исправлен сброс `GL_UNPACK_*`/истории в GLES3/librashader, исключена коллизия маппинга фильтров и убрано пересечение `C1`/`C2` с крестовиной и `X/Y/Z` в портретном макете.
- **Обновление всех 30 3D-скинов Sega Saturn**: заменено затенение на сохраняющую цвет чёрную вуаль, добавлена многослойная объемная рамка экрана (`drawScreenWellBezel`), хромированные 3-ступенчатые LED-индикаторы и индивидуальная детализация всех 6 семейств (видимая материнская плата PCB/SH-2/VDP1/VDP2 для прозрачных версий, шлифованный металл Hi/V-Saturn, регуляторы PVM/кабинетов, карбон и неоновое кольцо для Aurora Pro).
- **Исправление загрузки обложек на главном экране**: исправлены ключи настроек (`rom_ra_covers_enabled`/`rom_ra_badges_enabled`), подключён `onRomVisible`, настроен `CoilModule` с `SgwSmartDns` и реальной проверкой записи кэша, добавлена очередь `IndexPending`, поддержка локальных `file://` обложек и автоматический fallback зеркал `raw.githubusercontent.com` / `thumbnails.libretro.com`.

## English
- **App Update Dialog & `STORM GAMES WORLD` mirrors**: aligned `StormUpdateDialogs` with `STORM DS` while preserving immersive fullscreen, fixed `KEY_SKIP_VERSION` persistence, 1-hour check throttling, `GitHubUpdateChannel` preference parsing, concurrent 4-endpoint SGW probing over `SgwSmartDns`, retry error dialog, and background download scope with mirror fallback.
- **Video Settings UI parity with `STORM DS`**: aligned Graphics Engine (`%s` summary, in-game lock, Vulkan availability probe, cascading driver category), FSR quality presets (always visible RCAS sharpness slider synced with presets), 3D Depth Mode (Compose `SettingsSeekBarDialogContent` on tap), and Vulkan Driver Center (dynamic recommended/active/blocked driver summaries and `WatermelonColors` `text3` contrast).
- **Native video viewport & Portrait `C1`/`C2` fix**: pre-sized `1408x1152` HW GL FBO, clean resize-before-readback without black-padded partial frames, proportional `nativeSetViewportRect` scaling with root dimensions, Vulkan swapchain `preTransform`/`swap_extent_` sync, `renderSurfaceLock`/`activityPaused` synchronization, GLES3/librashader unpack and history resets, collision-free `VideoFiltering` native mapping, and non-overlapping Portrait `C1`/`C2` placement.
- **Upgraded all 30 3D Sega Saturn console skins**: replaced color-crushing dimming with a hue-preserving black veil, added multi-layer beveled screen bezels (`drawScreenWellBezel`), chrome-ringed 3-stop LEDs, and distinct hardware detailing across all 6 families (exposed Saturn PCB/SH-2/VDP1/VDP2 traces on skeleton shells, brushed metal Hi/V-Saturn, CRT PVM dials, and carbon/neon Aurora Pro).
- **Home screen cover art fix**: aligned preference keys (`rom_ra_covers_enabled`/`rom_ra_badges_enabled`), wired `onRomVisible`, upgraded `CoilModule` with `SgwSmartDns` and real write-probe disk cache fallback, added `BoxArtLookupResult.IndexPending` queueing, local `file://` rendering, and GitHub/Libretro mirror fallback.

## Deutsch
- **Update-Dialog & `STORM GAMES WORLD`-Spiegel**: Update-Karten und Fehlerdialoge an `STORM DS` angeglichen, `KEY_SKIP_VERSION`-Speicherung, Kanal-Auswahl, parallele SGW-Abfrage mit `SgwSmartDns` und Hintergrund-Download repariert.
- **Video-Einstellungen nach `STORM DS`-Standard**: Grafik-Engine (`%s`, In-Game-Sperre, Vulkan-Probe), FSR-Presets mit RCAS-Schaerferegler, 3D-Tiefen-Regler als Compose-Dialog und dynamische Zusammenfassungen im Vulkan-Treiber-Hub vereinheitlicht.
- **Video-Skalierung & Hochformat-`C1`/`C2`-Fix**: HW-GL-FBO auf `1408x1152` vergroessert, sauberes FBO-Resize ohne schwarze Teilbilder, proportionale Viewport-Skalierung, Vulkan/GLES3/librashader-Synchronisierung und kollisionsfreie `C1`/`C2`-Positionierung.
- **Alle 30 3D-Sega-Saturn-Skins verbessert**: farbneutrale Abdunklung, mehrschichtiger Bildschirmrahmen, verchromte LEDs und detailreiche Hardware-Motive inkl. sichtbarer Saturn-Platine bei Skeleton-Gehaeusen.
- **Cover-Anzeige im Hauptbildschirm repariert**: korrekte Einstellungs-Keys (`rom_ra_covers_enabled`/`rom_ra_badges_enabled`), `onRomVisible`-Trigger, `SgwSmartDns` fuer Coil sowie `IndexPending`-Warteschlange und Spiegel-Fallback ergaenzt.

## Español
- **Dialogo de actualizaciones y espejos `STORM GAMES WORLD`**: alineado visualmente con `STORM DS`, corrigiendo el guardado de versiones omitidas, seleccion de canal, sondeo paralelo en SGW con `SgwSmartDns` y descargas en segundo plano.
- **Paridad de ajustes de video con `STORM DS`**: Motor grafico limpio con `%s` y bloqueo en juego, presets FSR con nitidez RCAS visible, controles deslizantes 3D en Compose y resumen dinamico del Centro de drivers Vulkan.
- **Correccion de video nativo y botones `C1`/`C2` en vertical**: FBO HW GL de `1408x1152`, escalado proporcional de `nativeSetViewportRect`, sincronizacion de superficie Vulkan/GLES3/librashader y separacion limpia de `C1`/`C2` respecto a `DPAD` y `X/Y/Z`.
- **Los 30 skins 3D de Sega Saturn mejorados**: velo negro que preserva el color, bisel multicapa, LED cromados y acabados detallados en las 6 familias (placa base Saturn PCB visible en carcasas transparentes).
- **Carga de portadas en inicio corregida**: claves `rom_ra_covers_enabled`/`rom_ra_badges_enabled` alineadas, `onRomVisible` conectado, Coil con `SgwSmartDns`, cola `IndexPending` y respaldo automatico de espejos.

## Français
- **Fenetre de mise a jour et miroirs `STORM GAMES WORLD`** : alignement avec `STORM DS`, correction de la version ignoree, lecture du canal, sondage parallele SGW via `SgwSmartDns` et telechargement persistant en arriere-plan.
- **Parite des reglages video avec `STORM DS`** : moteur graphique epure, prereglages FSR avec netteté RCAS active, curseurs 3D en fenetre Compose et resume dynamique du Centre de pilotes Vulkan.
- **Correction du rendu video natif et des touches `C1`/`C2` en portrait** : FBO GL materiel `1408x1152`, mise a l'echelle proportionnelle du viewport, synchronisation Vulkan/GLES3/librashader et placement sans chevauchement de `C1`/`C2`.
- **Amelioration des 30 skins 3D Sega Saturn** : voile de luminosite sans ternir les couleurs, bordure d'ecran multicouche, LED chromees et carte mere Saturn PCB visible sur les coques transparentes.
- **Correction des jaquettes sur l'ecran d'accueil** : cles `rom_ra_covers_enabled`/`rom_ra_badges_enabled` corrigees, `onRomVisible` branche, Coil configure avec `SgwSmartDns`, file `IndexPending` et repli de miroir automatique.

## Bahasa Indonesia
- **Dialog pembaruan & mirror `STORM GAMES WORLD`**: diselaraskan dengan `STORM DS`, memperbaiki penyimpanan versi dilewati, pemilihan saluran, pemeriksaan paralel SGW dengan `SgwSmartDns`, serta unduhan latar belakang.
- **Paritas pengaturan video dengan `STORM DS`**: Mesin grafis dengan ringkasan `%s`, preset FSR dengan penggeser ketajaman RCAS aktif, dialog Compose untuk penggeser Kedalaman 3D, dan status dinamis Pusat Driver Vulkan.
- **Perbaikan video native & tombol `C1`/`C2` potret**: FBO GL hardware `1408x1152`, penskalaan proporsional `nativeSetViewportRect`, sinkronisasi swapchain Vulkan/GLES3/librashader, dan tata letak `C1`/`C2` bebas tumpang tindih.
- **Peningkatan semua 30 skin 3D Sega Saturn**: tabir kecerahan menjaga warna asli, bezel layar berlapis, LED cincin krom, dan detail PCB/SH-2 Saturn pada tema transparan.
- **Perbaikan sampul gim di beranda**: kunci `rom_ra_covers_enabled`/`rom_ra_badges_enabled` diperbaiki, `onRomVisible` terhubung, Coil memakai `SgwSmartDns`, antrean `IndexPending`, dan fallback mirror otomatis.

## Italiano
- **Finestra aggiornamenti e mirror `STORM GAMES WORLD`**: allineata a `STORM DS`, con salvataggio corretto della versione saltata, scelta canale, controllo parallelo SGW via `SgwSmartDns` e download in background.
- **Parita impostazioni video con `STORM DS`**: motore grafico pulito, preset FSR con nitidezza RCAS visibile, cursori 3D in Compose e riepilogo dinamico del Centro driver Vulkan.
- **Fix rendering video nativo e tasti `C1`/`C2` in verticale**: FBO GL hardware `1408x1152`, ridimensionamento proporzionale del viewport, sincronizzazione Vulkan/GLES3/librashader e separazione netta di `C1`/`C2` dai tasti `X/Y/Z`.
- **Tutti i 30 skin 3D Sega Saturn migliorati**: velo nero salva-colore, cornice schermo multistrato, LED cromati e scheda madre Saturn PCB visibile nelle versioni trasparenti.
- **Fix copertine nella schermata principale**: chiavi `rom_ra_covers_enabled`/`rom_ra_badges_enabled` corrette, `onRomVisible` collegato, Coil con `SgwSmartDns`, coda `IndexPending` e fallback automatico dei mirror.

## 日本語
- **アップデート画面と `STORM GAMES WORLD` ミラー改善**: ダイアログ余白・エラー再試行表示を `STORM DS` 準拠に統一し、スキップ版本の保存・更新チャンネル反映・4ミラー並列チェック (`SgwSmartDns`)・バックグラウンドDLを修正しました。
- **映像設定の `STORM DS` 準拠化**: 描画エンジン表示整理・FSR品質プリセット時のRCASシャープネス常時表示・3D深度スライダーのComposeダイアログ化・Vulkanドライバーセンターの動的サマリー対応を実装しました。
- **ネイティブ描画崩れ/縮小と縦画面 `C1`/`C2` 重なり修正**: HW GL FBOの `1408x1152` 事前確保、リサイズ後のクリーンな読み戻し、`nativeSetViewportRect` 比率スケーリング、Vulkanスワップチェーン同期、GLES3/librashader状態リセット、`C1`/`C2` 配置調整を行いました。
- **全30種の3Dセガサターン・スキン刷新**: 色味を保つ調光ベール、多層ベゼル、クロームリングLED、スケルトン筐体内のサターン基板 (SH-2/VDP1/VDP2) など6系統すべての造形を大幅に強化しました。
- **ホーム画面カバーアート表示の修正**: 設定キー (`rom_ra_covers_enabled`/`rom_ra_badges_enabled`) の不一致を修正し、`onRomVisible` 連携・`SgwSmartDns` 対応Coilローダー・`IndexPending` 再試行・ミラーフォールバックを実装しました。

## Português
- **Janela de atualizacao e espelhos `STORM GAMES WORLD`**: alinhada ao `STORM DS`, corrigindo versao ignorada persistente, canal de atualizacao, verificacao paralela SGW com `SgwSmartDns` e downloads em segundo plano.
- **Paridade das configuracoes de video com `STORM DS`**: Motor grafico limpo com `%s`, presets FSR com nitidez RCAS acessivel, controles 3D em Compose e resumo dinamico da Central de drivers Vulkan.
- **Correcao de video nativo e sobreposicao de `C1`/`C2` em retrato**: FBO GL de hardware `1408x1152`, escala proporcional em `nativeSetViewportRect`, sincronizacao Vulkan/GLES3/librashader e posicionamento livre para `C1`/`C2`.
- **Todas as 30 skins 3D do Sega Saturn aprimoradas**: veu escuro que preserva as cores, moldura em camadas, LEDs cromados e placa-mae Saturn PCB visivel nas versoes transparentes.
- **Correcao de capas na tela inicial**: chaves `rom_ra_covers_enabled`/`rom_ra_badges_enabled` corrigidas, `onRomVisible` conectado, Coil com `SgwSmartDns`, fila `IndexPending` e fallback automatico de espelho.

## 简体中文
- **更新弹窗与 `STORM GAMES WORLD` 镜像优化**: 对齐 `STORM DS` 弹窗样式与重试错误提示，修复跳过版本持久化、更新通道读取、`SgwSmartDns` 四镜像并发探测及后台下载保持。
- **视频设置界面完全对齐 `STORM DS`**: 图形引擎简洁 `%s` 摘要与局内锁定、FSR 画质预设配合始终可见的 RCAS 锐度滑块、3D 深度 Compose 滑块弹窗及 Vulkan 驱动中心动态推荐/激活状态显示。
- **修复原生画面缩小/花屏与竖屏 `C1`/`C2` 重叠**: 硬件 GL FBO 预分配至 `1408x1152`、视口比例缩放 (`nativeSetViewportRect`)、Vulkan 交换链与多线程渲染同步、GLES3/librashader 状态复位及 `C1`/`C2` 避让布局。
- **全面升级全部 30 款 3D 世嘉土星机身皮肤**: 采用保色黑幕调光、多层立体屏幕边框、镀铬发光 LED 及六大硬件家族细节 (含透明壳内可见 SH-2/VDP1/VDP2 土星主板)。
- **修复主界面游戏封面显示**: 修复 `rom_ra_covers_enabled`/`rom_ra_badges_enabled` 键值不匹配，接入 `onRomVisible`、`SgwSmartDns` Coil 加载、`IndexPending` 重试队列与备用镜像回退。
