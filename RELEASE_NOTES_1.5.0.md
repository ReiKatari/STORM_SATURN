# STORM SATURN 1.5.0

## Русский
- **Полноэкранный режим без системных панелей во всех окнах и диалогах Android**: включен единый перехват системных панелей (`installImmersiveGuard`, `showImmersive`, `ApplyImmersiveDialogWindow`) во всех активностях, диалогах и шторках, убрана нижняя панель навигации и верхняя строка состояния в библиотеке, магазине `STORM GAMES WORLD`, настройках, менеджере BIOS, оверлее и меню паузы.
- **Единое оформление внутриигрового оверлея, сенсорного управления и меню паузы (паритет `STORM DS` / `STORM 3DS`)**: добавлены объемные 3D-кнопки контроллера Saturn, полностью локализованная 2-колоночная сетка меню паузы с плитками, оверлеи быстрого сохранения (11 слотов с превью), настройки экрана (`SaturnScreenLayoutOverlay`) с выбором пропорций, ориентации и раскладки, поиск по RAM и читы Action Replay, а также живой HUD (`FPS` и разрешение).
- **Исправление запуска игр, пропуска экрана часов BIOS и выреза 3D-скина (Android + Windows)**: реализована автоматическая инициализация флага часов SMPC (`smpc.bin`) и приоритетное использование оригинального BIOS без зависания на экране даты/времени `2026`; исправлено отображение видео строго внутри окна `SATURN_SCREEN` без растягивания на весь экран, а сплошные 3D-скины Sega Saturn сделаны полностью непрозрачными.
- **Поддержка всех форматов и исправление региона/обложек**: добавлена безопасная защита при попытке загрузить `.chd` на ядре `Yabause`, маркера целостной распаковки `.zip`/`.7z`, проверка читаемости треков `.cue`/`.ccd`/`.mds`/`.m3u` (включая вложенные подкаталоги SAF) и сохранение одиночных `.iso`; исправлено отображение реального региона игры (`JPN`/`USA`/`EUR`) на карточках вместо подмены на `RUS` и загрузка обложек с фолбэком на каталог `STORM GAMES WORLD`.
- **Единый стиль переключателей `WatermelonSwitch` и менеджер BIOS**: переработан диалог BIOS и картриджей с использованием `SettingsDialogScaffold`, `WatermelonSwitch`, карточек `WatermelonCard` и локализованных названий картриджей и регионов на всех 10 языках.

## English
- **True immersive fullscreen across every Android screen and dialog**: unified `installImmersiveGuard`, `showImmersive`, and `ApplyImmersiveDialogWindow` enforcement across all activities, Compose dialogs, and bottom sheets to hide both the top status bar and bottom navigation bar in the library, `STORM GAMES WORLD`, settings, BIOS manager, gameplay, and pause menu.
- **Unified `STORM DS` / `STORM 3DS` in-game overlay, touch controls & Pause Menu**: upgraded the 6-button Saturn touch controller with 3D beveled controls (`SaturnRuntimeLayoutView`), added a localized 2-column tile Pause Menu, 11-slot visual Save/Load state overlay, in-game Screen & Layout selector (aspect ratio, orientation lock, layout picker, layout editor, 3D skin, button theme), RAM Finder/Cheat overlay, and live FPS/resolution HUD.
- **Game boot fix past Japanese BIOS clock setup & opaque 3D console skin cutout**: added automatic SMPC clock initialization (`smpc.bin`), real-BIOS priority gating, exact custom viewport clipping inside the layout's `SATURN_SCREEN` frame (`nativeSetViewportRect` + fixed aspect-ratio enum mapping), and fully opaque 3D Sega Saturn shell rendering without video bleed-through.
- **Multi-format disc handling & accurate region/box-art loading**: added clean `Yabause` `.chd` error handling, archive extraction completion markers for `.zip`/`.7z`, recursive `.cue`/`.ccd`/`.mds`/`.m3u` SAF track staging and standalone `.iso` preservation; restored real game region badges (`JPN`/`USA`/`EUR`) alongside translation tags and fixed cover art loading with `STORM GAMES WORLD` fallback.
- **Unified `WatermelonSwitch` & BIOS/Cartridge dialog**: rebuilt the BIOS & Cartridge setup dialog on `SettingsDialogScaffold` and `WatermelonCard` with `WatermelonSwitch` across all Compose surfaces and full 10-language localization for cartridges, regions, and Windows detail rows.

## Deutsch
- **Echtes Vollbild ohne Systemleisten in allen Android-Fenstern und Dialogen**: durchgaengiges Immersive-Fullscreen fuer Bibliothek, `STORM GAMES WORLD`, Einstellungen, BIOS-Manager, Spielansicht und Pausenmenue.
- **Einheitliches In-Game-Overlay, 3D-Steuerung & Pausenmenue (`STORM DS` / `STORM 3DS` Paritaet)**: aktualisierte 6-Tasten-Steuerung, lokalisiertes Kachel-Pausenmenue, 11-Slot-Schnellspeicher-Ansicht, Bildschirm-/Layout-Overlay, RAM-Suche und Live-FPS/Aufloesungs-HUD.
- **Boot-Fix fuer BIOS-Uhrbildschirm & 3D-Saturn-Gehaeuseausschnitt**: automatische SMPC-Zeitinitialisierung (`smpc.bin`), exaktes Viewport-Clipping im `SATURN_SCREEN`-Rahmen und blickdichte 3D-Konsolen-Skins ohne Durchscheinen.
- **Multi-Format-Discs, echte Regions-Badges & Cover-Laden**: saubere `.chd`-Pruefung fuer `Yabause`, Vollstaendigkeitspruefung fuer `.zip`/`.7z`, SAF-Kopierlogik fuer `.cue`/`.ccd`/`.mds`/`.m3u`, echte Regions-Badges (`JPN`/`USA`/`EUR`) und zuverlaessige Cover-Anzeige mit SGW-Fallback.
- **Einheitliche `WatermelonSwitch`-Schalter & BIOS-Dialog**: ueberarbeiteter BIOS-/Modul-Dialog mit `SettingsDialogScaffold` und vollstaendiger 10-Sprachen-Lokalisierung.

## Español
- **Pantalla completa inmersiva sin barras del sistema en toda la app Android**: oculta la barra superior e inferior en biblioteca, `STORM GAMES WORLD`, ajustes, gestor de BIOS, juego y menu de pausa.
- **Superposicion tactil y menu de pausa unificados con `STORM DS` / `STORM 3DS`**: controles 3D de 6 botones, menu de pausa en cuadricula localizada, selector visual de 11 ranuras, menu rapido de pantalla/disposicion, buscador RAM y HUD de FPS/resolucion.
- **Correccion de arranque tras el reloj BIOS y recorte de skin 3D**: inicializacion automatica de `smpc.bin`, recorte exacto dentro de `SATURN_SCREEN` (`nativeSetViewportRect`) y carcasas 3D opacas sin transparencias indeseadas.
- **Formatos multiples, region real y portadas**: proteccion `.chd` en `Yabause`, marcadores de extraccion para `.zip`/`.7z`, copia SAF recursiva para `.cue`/`.ccd`/`.mds`/`.m3u`, insignias reales (`JPN`/`USA`/`EUR`) y carga de portadas con respaldo `STORM GAMES WORLD`.
- **Interruptores `WatermelonSwitch` y dialogo BIOS renovado**: dialogo BIOS y cartuchos alineado con `SettingsDialogScaffold` y traducido en los 10 idiomas.

## Français
- **Plein ecran immersif integral sur tous les ecrans et boites de dialogue Android** : masquage des barres systeme haute et basse dans la bibliotheque, `STORM GAMES WORLD`, les parametres, le gestionnaire BIOS, le jeu et le menu pause.
- **Overlay en jeu, controles 3D et menu Pause harmonises avec `STORM DS` / `STORM 3DS`** : boutons Saturn 3D, grille de pause localisee, gestionnaire de 11 emplacements avec apercus, menu ecran/disposition, recherche RAM et HUD FPS/resolution.
- **Correction du demarrage apres l'horloge BIOS et decoupe du skin 3D** : initialisation automatique `smpc.bin`, alignement exact du rendu dans le cadre `SATURN_SCREEN` et coques 3D opaques.
- **Support multi-formats, region reelle et jaquettes** : garde `.chd` sur `Yabause`, marqueurs d'extraction `.zip`/`.7z`, copie SAF `.cue`/`.ccd`/`.mds`/`.m3u`, affichage du vrai badge region (`JPN`/`USA`/`EUR`) et chargement des jaquettes avec repli `STORM GAMES WORLD`.
- **Interrupteurs `WatermelonSwitch` et dialogue BIOS/Cartouche unifies** : refonte sur `SettingsDialogScaffold` et traduction complete en 10 langues.

## Bahasa Indonesia
- **Layar penuh imersif penuh tanpa bilah sistem di semua layar dan dialog Android**: menyembunyikan bilah status dan bilah navigasi di pustaka, `STORM GAMES WORLD`, pengaturan, manajer BIOS, gameplay, dan menu jeda.
- **Overlay dalam game, kontrol 3D & menu Jeda setara `STORM DS` / `STORM 3DS`**: tombol Saturn 3D yang ditingkatkan, menu jeda kisi terlokalisasi, overlay 11 slot simpan, pengaturan layar/tata letak, pencari RAM, serta HUD FPS/resolusi.
- **Perbaikan boot BIOS jam Saturn & potongan skin 3D solid**: inisialisasi jam `smpc.bin` otomatis, pemotongan viewport tepat di kotak `SATURN_SCREEN`, dan skin konsol 3D buram penuh tanpa video tembus.
- **Dukungan multi-format, lencana wilayah asli & pemuatan sampul**: perlindungan `.chd` pada inti `Yabause`, penanda ekstrak `.zip`/`.7z`, staging jalur `.cue`/`.ccd`/`.mds`/`.m3u`, lencana wilayah asli (`JPN`/`USA`/`EUR`), dan pemuatan sampul dengan fallback `STORM GAMES WORLD`.
- **Sakelar `WatermelonSwitch` & dialog BIOS/Kartrid seragam**: dialog BIOS/Kartrid dibangun ulang dengan `SettingsDialogScaffold` dalam 10 bahasa.

## Italiano
- **Schermo intero immersivo in ogni finestra e dialogo Android**: barre di sistema superiore e inferiore nascoste in libreria, `STORM GAMES WORLD`, impostazioni, gestore BIOS, gioco e menu di pausa.
- **Overlay di gioco, controlli 3D e menu Pausa allineati a `STORM DS` / `STORM 3DS`**: controlli 3D a 6 tasti, menu pausa a griglia localizzato, 11 slot di salvataggio con anteprima, impostazioni schermo/layout, ricerca RAM e HUD FPS/risoluzione.
- **Avvio corretto oltre l'orologio BIOS e cornice skin 3D opaca**: inizializzazione automatica `smpc.bin`, viewport esatto in `SATURN_SCREEN` e scocche 3D opache senza trasparenze indesiderate.
- **Formati disco multipli, regione reale e copertine**: blocco pulito `.chd` su `Yabause`, verifica estrazione `.zip`/`.7z`, staging tracce `.cue`/`.ccd`/`.mds`/`.m3u`, badge regione reale (`JPN`/`USA`/`EUR`) e caricamento copertine con fallback `STORM GAMES WORLD`.
- **Selettori `WatermelonSwitch` e finestra BIOS/Cartucce unificati**: interfaccia BIOS rinnovata con `SettingsDialogScaffold` in tutte le 10 lingue.

## 日本語
- **全画面イマーシブモードの徹底 (Android)**: ライブラリ、`STORM GAMES WORLD`、設定、BIOS 管理、ゲーム画面、ポーズメニューのすべてで上下のシステムバーを非表示に統一しました。
- **ゲーム内オーバーレイ・3D 操作ボタン・ポーズメニューの `STORM DS` / `STORM 3DS` 準拠化**: 立体感ある6ボタン操作、10言語対応のタイル型ポーズメニュー、11スロット保存UI、画面比率・向き・レイアウト切替オーバーレイ、RAMチート検索、FPS/解像度 HUD を実装しました。
- **BIOS 日時画面停止の解消と 3D スキン切り抜きの最適化**: `smpc.bin` の自動時刻初期化により実機 BIOS 起動時に直接タイトルへ進み、`SATURN_SCREEN` 枠内への正確な描画 (`nativeSetViewportRect`) と不透明な 3D 本体スキン描画を実現しました。
- **マルチフォーマット読込とリージョン/カバー表示修正**: `Yabause` の `.chd` 安全ガード、`.zip`/`.7z` 解凍完了検証、`.cue`/`.ccd`/`.mds`/`.m3u` の SAF トラック複製改善、ゲーム本来のリージョン表示 (`JPN`/`USA`/`EUR`) およびカバーアートの読み込み (`STORM GAMES WORLD` フォールバック対応) を修正しました。
- **`WatermelonSwitch` 統一と BIOS・カートリッジ画面刷新**: 全 Compose 画面を `WatermelonSwitch` に統一し、カートリッジ名とリージョン名を10言語でローカライズしました。

## Português
- **Modo tela cheia imersivo real em todas as telas e dialogos Android**: oculta as barras superior e inferior na biblioteca, `STORM GAMES WORLD`, configuracoes, gerenciador de BIOS, jogo e menu de pausa.
- **Overlay no jogo, controles 3D e menu de Pausa alinhados ao `STORM DS` / `STORM 3DS`**: controles de 6 botoes em 3D, menu de pausa em grade localizado, 11 slots visuais, configuracao rapida de tela/layout, buscador RAM e HUD de FPS/resolucao.
- **Correcao do boot apos relogio da BIOS e recorte da skin 3D**: inicializacao automatica de `smpc.bin`, recorte exato dentro de `SATURN_SCREEN` e skins 3D opacas sem vazamento do video de fundo.
- **Suporte multi-formato, regiao real e capas**: protecao `.chd` no nucleo `Yabause`, marcadores de extracao `.zip`/`.7z`, copia SAF recursiva de `.cue`/`.ccd`/`.mds`/`.m3u`, selo de regiao real (`JPN`/`USA`/`EUR`) e carregamento de capas com fallback `STORM GAMES WORLD`.
- **Controles `WatermelonSwitch` e janela BIOS/Cartucho unificados**: dialogo BIOS reformulado com `SettingsDialogScaffold` nos 10 idiomas.

## 简体中文
- **全局沉浸式全屏 (Android)**: 在游戏库、`STORM GAMES WORLD`、设置、BIOS 管理器、游戏画面与暂停菜单中统一隐藏顶部状态栏与底部系统导航栏。
- **对齐 `STORM DS` / `STORM 3DS` 的游戏内叠加层、3D 按键与暂停菜单**: 升级 3D 质感六键虚拟手柄，新增十语本地化宫格暂停菜单、11 格带缩略图即时存档界面、画面比例/方向/布局快捷菜单、RAM 金手指搜索及实时 FPS/分辨率 HUD。
- **修复日本 BIOS 时间界面卡住与 3D 机身镂空对齐问题**: 新增 `smpc.bin` 时钟自动初始化，直接跳过 BIOS 时间设置进入游戏；修复画面按比例精确裁剪至 `SATURN_SCREEN` 框内，并使实体 3D 机身皮肤完全不透明。
- **多格式光盘兼容性与真实区域徽章/封面修复**: 为 `Yabause` 内核增加 `.chd` 安全提示、补全 `.zip`/`.7z` 解压完整性校验与 `.cue`/`.ccd`/`.mds`/`.m3u` SAF 多音轨复制；修复游戏列表以显示真实游戏区域 (`JPN`/`USA`/`EUR`) 并修复封面加载与 `STORM GAMES WORLD` 回退匹配。
- **统一 `WatermelonSwitch` 开关与 BIOS/扩展卡窗口**: 采用 `SettingsDialogScaffold` 与 `WatermelonSwitch` 重构 BIOS 与扩展卡界面，并完成十语本地化。
