# STORM SATURN 1.11.0

## Русский
- **Исправление запуска игр и отсутствия изображения на Android**:
  - восстановлена автоматическая загрузка системного BIOS при запуске на `Едином ядре STORM` и корректная работа режима HLE;
  - устранен сброс координат экрана (`g_custom_vp_*`) при создании ядра и добавлен повторный расчет области вывода в `Vulkan` и `onResume`;
  - добавлена проверка `VK_FORMAT_FEATURE_BLIT_DST_BIT`, увеличены таймауты Vulkan и добавлен автоматический откат на OpenGL ES 3.2;
  - добавлен запасной каталог для `.storm_mount.cue` при запуске образов `.iso`/`.bin`/`.mdf` из папок с ограниченным доступом.
- **Обложка игры и достижения в меню паузы**:
  - в заголовке меню паузы подключена полноценная загрузка обложки игры через `WatermelonRomArt` и `BoxArtRepository`;
  - добавлена кнопка и полноценное окно достижений `RetroAchievements` в меню паузы по стандарту `STORM DS`, а кастомизатор переведен на `WatermelonSwitch`.
- **Полное приведение главного экрана, RetroAchievements, настроек и оверлеев к стандарту STORM DS**:
  - удалена дублирующая кнопка переключения вида в верхней шапке библиотеки (оставлена только над списком игр);
  - плашки платформы и региона на карточках выстроены в один ряд, добавлены системные фильтры `Sega Saturn`, `V-Saturn` и `ST-V`;
  - полностью приведены к стандарту `STORM DS` экран настроек `RetroAchievements` и диалог входа, унифицированы все диалоги настроек, `Vulkan`-драйверов и каталога `STORM GAMES WORLD`, исправлены отступы системных панелей и перенос текста во всех 10 языках;
  - обновлены игровые оверлеи (`Разметка экрана`, карусель быстрых слотов с миниатюрами и удалением, 2-вкладочное окно читов и `RAM Cheat Finder`, смена дисков) и экран настройки 3D-управления.

## English
- **Android Game Launch & Viewport Fixes**:
  - restored automatic BIOS download for `STORM Unified Core` and improved HLE fallback stability;
  - fixed viewport rect reset on native core creation and ensured viewport recalculation on `Vulkan` init and `onResume`;
  - added `VK_FORMAT_FEATURE_BLIT_DST_BIT` validation, increased present/fence timeouts, and automatic OpenGL ES 3.2 fallback plus writable `.storm_mount.cue` cache fallback.
- **Pause Menu Cover & RetroAchievements Sheet**:
  - Pause Menu header now displays full game box art via `WatermelonRomArt` and `BoxArtRepository`;
  - added the in-game `RetroAchievements` list/leaderboards sheet matching `STORM DS` and updated `PauseMenuCustomizerDialog` with `WatermelonSwitch`.
- **Full STORM DS Parity for Home, RetroAchievements, Settings & Overlays**:
  - removed the duplicate view-mode toggle from the top library bar (keeping only the section header toggle);
  - aligned card badges horizontally and added `Sega Saturn`, `V-Saturn`, and `ST-V` filter pills across all 10 languages;
  - aligned the RetroAchievements settings and login UI, unified Settings / Vulkan / SGW dialogs onto Watermelon scaffolds, fixed system-bar insets and text wrapping, and upgraded in-game overlays (Screen Layout, Quick Slots carousel, 2-tab Cheats & RAM Finder, Disc Swapper) and 3D Input mapping UI to `STORM DS`.

## Espanol
- **Correccion del inicio de juegos y pantalla negra en Android**: recuperada la descarga automatica de BIOS para el Nucleo Unificado STORM, corregido el reinicio del viewport en `Vulkan` / `onResume` y anadido respaldo automatico a OpenGL ES 3.2.
- **Caratula y logros en el menu de pausa**: el encabezado muestra la caratula completa y acceso directo al panel de RetroAchievements al estilo `STORM DS`.
- **Paridad total con STORM DS**: eliminado el boton duplicado de cambio de vista en la barra superior, filtros `Sega Saturn` / `V-Saturn` / `ST-V`, ajustes de RetroAchievements unificados, dialogos Watermelon, mejoras en overlays de juego e interfaz 3D de controles.

## Francais
- **Correction du lancement des jeux et de l'ecran noir sur Android** : telechargement automatique du BIOS retabli, correction de la reinitialisation du viewport `Vulkan` et repli automatique vers OpenGL ES 3.2.
- **Jaquette et succes dans le menu pause** : affichage de la jaquette complete et fenetre RetroAchievements en jeu fidele a `STORM DS`.
- **Parite complete avec STORM DS** : suppression du bouton de vue duplique dans la barre superieure, filtres `Sega Saturn` / `V-Saturn` / `ST-V`, parametres et dialogue de connexion RetroAchievements harmonises, fenetres Watermelon unifiees, overlays de jeu et configuration 3D des controles mis a niveau.

## Deutsch
- **Behebung von Spielstarts und schwarzem Bildschirm unter Android**: automatischer BIOS-Download wiederhergestellt, Viewport-Reset in `Vulkan` / `onResume` behoben und automatischer OpenGL ES 3.2 Fallback ergaenzt.
- **Spielecover und Erfolge im Pausenmenue**: vollstaendige Box-Art im Header sowie `RetroAchievements`-Dialog im Stil von `STORM DS`.
- **Volle STORM DS Paritaet**: doppelter Ansichts-Umschalter entfernt, `Sega Saturn`-, `V-Saturn`- und `ST-V`-Filter, einheitliche RetroAchievements-Einstellungen, Watermelon-Dialoge, verbesserte In-Game-Overlays und 3D-Steuerungs-UI.

## Italiano
- **Correzione avvio giochi e schermo nero su Android**: ripristinato download automatico BIOS, risolto reset del viewport su `Vulkan` / `onResume` e aggiunto fallback automatico a OpenGL ES 3.2.
- **Copertina e obiettivi nel menu di pausa**: intestazione con copertina completa e finestra RetroAchievements in gioco in stile `STORM DS`.
- **Parita completa con STORM DS**: rimosso il pulsante duplicato dalla barra superiore, filtri `Sega Saturn` / `V-Saturn` / `ST-V`, impostazioni RetroAchievements uniformate, finestre Watermelon e overlay/controlli 3D aggiornati.

## Portugues (Brasil)
- **Correcao de inicializacao e tela preta no Android**: download automatico de BIOS restaurado, correcao do reset de viewport em `Vulkan` / `onResume` e fallback automatico para OpenGL ES 3.2.
- **Capa e conquistas no menu de pausa**: cabecalho com capa completa e painel RetroAchievements no estilo `STORM DS`.
- **Paridade completa com STORM DS**: removido o botao duplicado da barra superior, filtros `Sega Saturn` / `V-Saturn` / `ST-V`, tela de RetroAchievements e dialogos Watermelon unificados, overlays e interface 3D de controles atualizados.

## Bahasa Indonesia
- **Perbaikan peluncuran game dan layar hitam di Android**: unduhan BIOS otomatis dipulihkan, reset viewport `Vulkan` / `onResume` diperbaiki, serta fallback otomatis ke OpenGL ES 3.2 ditambahkan.
- **Sampul game dan pencapaian di menu jeda**: header menampilkan box art lengkap dan jendela RetroAchievements bergaya `STORM DS`.
- **Kesetaraan penuh dengan STORM DS**: tombol ganti tampilan ganda dihapus, filter `Sega Saturn` / `V-Saturn` / `ST-V` ditambahkan, pengaturan RetroAchievements, dialog Watermelon, overlay game, dan UI input 3D diselaraskan.

## 日本語
- **Android での起動と黒画面の修正**: `STORM Unified Core` 向けの BIOS 自動ダウンロードを復旧し、`Vulkan` / `onResume` 時のビューポートリセット修正と OpenGL ES 3.2 フォールバックを追加しました。
- **ポーズメニューのカバー表示と実績画面**: ヘッダーにゲームカバーを表示し、`STORM DS` 準拠のゲーム内 RetroAchievements ダイアログを追加しました。
- **STORM DS 完全準拠**: 上部バーの重複した表示切替ボタンを削除し、`Sega Saturn` / `V-Saturn` / `ST-V` フィルター、RetroAchievements 設定とログイン画面、Watermelon ダイアログ、ゲーム内オーバーレイおよび 3D 入力設定 UI を統一しました。

## 简体中文
- **修复 Android 游戏启动与黑屏问题**：恢复 `STORM Unified Core` 的 BIOS 自动下载，修复核心创建及 `onResume` 时 `Vulkan` 视口坐标被清零的问题，并完善 OpenGL ES 3.2 自动回退与只读目录 `.cue` 缓存挂载。
- **暂停菜单封面与成就弹窗**：暂停菜单顶部完整展示游戏封面，并新增与 `STORM DS` 一致的游戏内 RetroAchievements 成就弹窗与 `WatermelonSwitch` 自定义项。
- **全面对齐 STORM DS 界面与设置标准**：移除顶部栏重复的视图切换按钮，统一卡片徽章与 `Sega Saturn` / `V-Saturn` / `ST-V` 筛选标签，1:1 对齐 RetroAchievements 设置与登录界面、统一 Watermelon 设置弹窗与 10 种语言文本换行，并升级布局/存档槽/作弊与内存搜索/换盘悬浮窗及 3D 按键设置界面。
