# STORM SATURN 1.1.0

## Русский

### Что нового в STORM SATURN 1.1.0
- **Полная переработка STORM GAMES WORLD (Android и Windows)**:
  - Реализована точная структура каталога STORM GAMES WORLD с фильтрацией строго по играм **Sega Saturn** (`platformId = 246`), отдельными вкладками `Sega Saturn`, `Переводы` и `Обновления (N)`, а также круглой кнопкой «Назад».
  - На карточках игр выводятся точные поля сайта: оригинальное название (`НАЗВАНИЕ ИГРЫ`), регион (`РЕГИОНЫ`), версия игры (`ВЕРСИЯ`), размер, кодовое имя (`КОДОВОЕ ИМЯ`, при наличии), `Title ID` (`СЕРИЙНЫЙ НОМЕР`, при наличии), переводчик и версия перевода (из модификаций или полная информация со страницы переводов для релизов `STORM TEAM`).
  - Исправлена ошибка **HTTP 404** при скачивании и обновлении игр (как с VPN, так и без VPN): исправлен разбор `translationReleases`, добавлена многоадресная система резервных ссылок (`/uploads/...`, `/dl/{releaseId}`, `/dl/game/{gameId}`, `/api/games/{id}/download`), двойное зеркалирование (`stormgamesworld.ru` и `storm-games.world`) и `SgwSmartDns` с резервным IP-адресом.
  - Название пункта меню каталога приведено к единому стандарту всех эмуляторов серии: `STORM GAMES WORLD`.
- **Исправление вылетов в настройках Android и унификация интерфейса**:
  - Исправлены вылеты при открытии разделов `Настройки - Папки и список игр`, `Настройки - Управление и геймпады`, `Настройки - Видео и графика`, а также `Перемотка`.
  - `Настройки - Система Saturn - Менеджер BIOS и картриджей` переведен в полноценный экран настроек с единой шапкой, темой оформления и круглой кнопкой «Назад».
  - Убрано дублирование настроек обновлений: все параметры проверки, канала и источника обновлений объединены в одном разделе `Настройки - О программе и благодарности`.
- **STORM-компилятор, новые драйверы ARM Mali PanVK и улучшенная 3D-глубина**:
  - Добавлен полноценный блок **STORM-компилятора** (адаптивные профили производительности, разгон процессора `SH-2` от `50%` до `200%` с жесткой блокировкой на `100%` в режиме RetroAchievements Hardcore, многопоточный VDP и оптимизация флагов сборки `-O3 -ftree-vectorize`).
  - Прокачана поддержка драйверов **ARM Mali PanVK (`malisx2`)**: добавлен офлайн-резерв репозитория, поддержка Panfrost/Panthor и 5-го поколения `Mali G725 / G925`, а также ускорение `PAN_MESA_DEBUG=gofaster`.
  - База профилей совместимости `vulkan_compat.json` полностью переписана под 20 знаковых игр Sega Saturn.
  - Улучшена система **3D-глубины** (Vulkan, OpenGL ES 3.2 и Windows SkSL): алгоритм параллакса без ореолов, новый 8-й режим `Reverse Interlaced 3D`, регулировка схождения (`Convergence`) и чувствительности гироскопа / мыши.

---

## English

### What's New in STORM SATURN 1.1.0
- **Complete STORM GAMES WORLD Overhaul (Android & Windows)**:
  - Rebuilt the STORM GAMES WORLD catalog strictly filtered for **Sega Saturn** (`platformId = 246`) with `Sega Saturn`, `Translations`, and `Updates (N)` tabs plus the circular Back button.
  - Every card displays exact website metadata: Game Title, Region, Game Version, Size, Code Name (when present), Title ID (when present), Translator, and Translation Version (parsed from mod entries or fetched in full from `/translations` for `STORM TEAM` releases).
  - Fixed **HTTP 404** errors when downloading or updating games (with and without VPN) by properly parsing `translationReleases`, adding multi-URL fallback (`/uploads/...`, `/dl/{releaseId}`, `/dl/game/{gameId}`, `/api/games/{id}/download`), dual mirrors (`stormgamesworld.ru` and `storm-games.world`), and `SgwSmartDns` failover.
  - Unified the catalog menu title to `STORM GAMES WORLD` across all 10 languages.
- **Android Settings Crash Fixes & UI Unification**:
  - Fixed crashes when opening `Settings - Folders & Game List`, `Settings - Controls & Gamepads`, `Settings - Video & Graphics`, and `Rewind`.
  - Converted `Settings - Saturn System - BIOS & Cartridge Manager` into a native Settings screen sharing the unified header, theme, and circular Back button.
  - Removed duplicate update settings from `General` and consolidated all update controls inside `About & Credits`.
- **STORM Compiler, New ARM Mali PanVK Drivers & Upgraded 3D Depth**:
  - Added the **STORM Compiler** engine (Auto / Battery / Balanced / Performance profiles, `SH-2` CPU clock `50%..200%` locked at `100%` in RetroAchievements Hardcore mode, threaded VDP, and `-O3 -ftree-vectorize` native optimization).
  - Expanded **ARM Mali PanVK (`malisx2`)** support with offline fallback metadata, Panfrost/Panthor detection, 5th-Gen `Mali G725 / G925` support, and `PAN_MESA_DEBUG=gofaster` acceleration.
  - Replaced `vulkan_compat.json` with 20 Sega Saturn flagship game profiles.
  - Upgraded **3D Depth** across Vulkan, GLES 3.2, and Windows SkSL with halo-free occlusion-aware parallax, 8th mode `Reverse Interlaced 3D`, Convergence (`-50%..+50%`), and Gyro / Mouse 3D Sensitivity.

---

## Deutsch

### Neuerungen in STORM SATURN 1.1.0
- **STORM GAMES WORLD komplett überarbeitet (Android & Windows)**: Strikter Sega-Saturn-Katalog (`platformId = 246`) mit Region, Version, Codename, Title ID, Übersetzer und Übersetzungsversion; HTTP-404-Downloadfehler (mit und ohne VPN) durch Multi-URL-Fallback und Smart-DNS behoben; Menüeintrag heißt nun einheitlich `STORM GAMES WORLD`.
- **Android-Einstellungen stabilisiert**: Abstürze in Ordner & Spieleliste, Steuerung & Gamepads, Video & Grafik sowie Zurückspulen behoben; BIOS- & Modul-Manager in das einheitliche Einstellungsdesign integriert; Update-Optionen ohne Duplikate unter `Über die App & Danksagungen` gebündelt.
- **STORM Compiler, Mali PanVK & 3D-Tiefe**: Neuer STORM Compiler mit Leistungsprofilen und SH-2-Taktregelung (im RA-Hardcore-Modus auf 100% gesperrt), verbesserte ARM-Mali-PanVK-Unterstützung (`malisx2`, G725/G925), 20 Saturn-Vulkan-Profile und 3D-Tiefe ohne Halo-Artefakte inklusive `Reverse Interlaced 3D` und Konvergenz.

---

## Español

### Novedades en STORM SATURN 1.1.0
- **Rediseño completo de STORM GAMES WORLD (Android y Windows)**: Catálogo exclusivo de Sega Saturn (`platformId = 246`) con Región, Versión, Nombre clave, Title ID, Traductor y Versión de traducción; corregido el error HTTP 404 en descargas y actualizaciones (con y sin VPN) mediante URLs de respaldo y Smart DNS; menú renombrado a `STORM GAMES WORLD`.
- **Corrección de cierres en Ajustes de Android**: Solucionados los cierres en Carpetas y juegos, Controles y gamepads, Vídeo y gráficos y Rebobinado; Gestor de BIOS y cartuchos unificado con la barra y botón circular Atrás; opciones de actualización consolidadas en `Acerca de y créditos`.
- **Compilador STORM, Mali PanVK y Profundidad 3D**: Nuevo motor STORM Compiler con perfiles de rendimiento y reloj SH-2 (bloqueado al 100% en modo RA Hardcore), soporte ampliado para ARM Mali PanVK (`malisx2`, G725/G925), 20 perfiles Vulkan de Sega Saturn y profundidad 3D sin halos con `Reverse Interlaced 3D` y convergencia.

---

## Français

### Nouveautés de STORM SATURN 1.1.0
- **Refonte complète de STORM GAMES WORLD (Android & Windows)** : Catalogue dédié Sega Saturn (`platformId = 246`) affichant Région, Version, Nom de code, Title ID, Traducteur et Version de traduction ; correction de l'erreur HTTP 404 (avec ou sans VPN) grâce au basculement multi-URL et Smart DNS ; menu unifié sous le nom `STORM GAMES WORLD`.
- **Correction des plantages dans les paramètres Android** : Correction des plantages dans Dossiers et jeux, Contrôles et manettes, Vidéo et graphismes et Rembobinage ; Gestionnaire BIOS et cartouches intégré à l'interface native des paramètres ; paramètres de mise à jour regroupés dans `À propos et remerciements`.
- **Compilateur STORM, Mali PanVK et Profondeur 3D** : Ajout du moteur STORM Compiler (profils de performances et horloge SH-2 verrouillée à 100% en mode RA Hardcore), prise en charge étendue d'ARM Mali PanVK (`malisx2`, G725/G925), 20 profils Vulkan Sega Saturn et profondeur 3D sans halo avec `Reverse Interlaced 3D` et convergence.

---

## Bahasa Indonesia

### Pembaruan di STORM SATURN 1.1.0
- **Pembaruan Total STORM GAMES WORLD (Android & Windows)**: Katalog khusus Sega Saturn (`platformId = 246`) dengan Wilayah, Versi, Nama Kode, Title ID, Penerjemah, dan Versi Terjemahan; error HTTP 404 saat mengunduh/memperbarui (dengan atau tanpa VPN) diperbaiki dengan fallback multi-URL dan Smart DNS; judul menu disatukan menjadi `STORM GAMES WORLD`.
- **Perbaikan Crash Pengaturan Android**: Crash pada Folder & Daftar Game, Kontrol & Gamepad, Video & Grafis, serta Rewind telah diperbaiki; Manajer BIOS & Kartrid kini menyatu dengan tema pengaturan dan tombol Kembali bulat; pengaturan pembaruan disatukan di `Tentang & Kredit`.
- **STORM Compiler, Mali PanVK & Kedalaman 3D**: Menambahkan STORM Compiler dengan profil performa dan clock SH-2 (terkunci 100% di mode RA Hardcore), dukungan ARM Mali PanVK terbaru (`malisx2`, G725/G925), 20 profil Vulkan Sega Saturn, serta Kedalaman 3D bebas halo dengan mode `Reverse Interlaced 3D` dan konvergensi.

---

## Italiano

### Novità in STORM SATURN 1.1.0
- **Rinnovamento completo di STORM GAMES WORLD (Android e Windows)**: Catalogo dedicato Sega Saturn (`platformId = 246`) con Regione, Versione, Nome in codice, Title ID, Traduttore e Versione traduzione; risolto l'errore HTTP 404 (con e senza VPN) con fallback multi-URL e Smart DNS; voce di menu unificata in `STORM GAMES WORLD`.
- **Risolti i crash nelle Impostazioni Android**: Corretti i crash in Cartelle e giochi, Comandi e gamepad, Video e grafica e Riavvolgimento; Gestore BIOS e cartucce integrato nella schermata impostazioni con pulsante Indietro circolare; controlli aggiornamenti riuniti in `Informazioni e ringraziamenti`.
- **Compilatore STORM, Mali PanVK e Profondità 3D**: Nuovo motore STORM Compiler con profili prestazioni e clock SH-2 (bloccato al 100% in RA Hardcore), supporto migliorato per ARM Mali PanVK (`malisx2`, G725/G925), 20 profili Vulkan Sega Saturn e profondità 3D senza aloni con `Reverse Interlaced 3D` e convergenza.

---

## 日本語

### STORM SATURN 1.1.0 の新機能
- **STORM GAMES WORLD 全面刷新 (Android / Windows)**: セガサターン (`platformId = 246`) 専用カタログとして、地域・バージョン・コードネーム・Title ID・翻訳者・翻訳バージョンを正確にすべて表示。マルチURLフォールバックとSmart DNSにより、VPN有無にかかわらず発生していたダウンロード時のHTTP 404エラーを修正し、メニュー名を `STORM GAMES WORLD` に統一しました。
- **Android設定クラッシュ修正とUI統一**: フォルダとゲーム一覧、操作とゲームパッド、ビデオとグラフィック、巻き戻し画面のクラッシュを修正。BIOS＆カートリッジマネージャーを設定画面と同一のヘッダーと丸型戻るボタンに統一し、アップデート設定を「アプリについてと謝辞」へ一本化しました。
- **STORMコンパイラ・Mali PanVK・3D深度強化**: パフォーマンスプロファイルとSH-2クロック制御（RAハードコア時は100%固定）、ARM Mali PanVK (`malisx2`、G725/G925) 対応強化、セガサターン向け20作品のVulkanプロファイル、ハロー低減パララックス・`Reverse Interlaced 3D`・コンバージェンス調整を追加しました。

---

## Português

### Novidades no STORM SATURN 1.1.0
- **Reformulação completa do STORM GAMES WORLD (Android e Windows)**: Catálogo dedicado ao Sega Saturn (`platformId = 246`) exibindo Região, Versão, Codinome, Title ID, Tradutor e Versão da tradução; erro HTTP 404 em downloads e atualizações (com e sem VPN) corrigido com fallback multi-URL e Smart DNS; menu padronizado como `STORM GAMES WORLD`.
- **Correções de travamentos nas Configurações Android**: Corrigidos travamentos em Pastas e jogos, Controles e gamepads, Vídeo e gráficos e Retroceder; Gerenciador de BIOS e cartuchos unificado à tela nativa de configurações com botão Voltar circular; opções de atualização unificadas em `Sobre e créditos`.
- **Compilador STORM, Mali PanVK e Profundidade 3D**: Novo motor STORM Compiler com perfis de desempenho e clock SH-2 (travado em 100% no modo RA Hardcore), suporte aprimorado a ARM Mali PanVK (`malisx2`, G725/G925), 20 perfis Vulkan de Sega Saturn e profundidade 3D sem halos com `Reverse Interlaced 3D` e convergência.

---

## 简体中文

### STORM SATURN 1.1.0 更新内容
- **全面重构 STORM GAMES WORLD (Android 与 Windows)**：严格筛选世嘉土星 (`platformId = 246`) 游戏目录，完整显示地区、游戏版本、代号、Title ID、汉化组及汉化版本；通过多地址回退、双镜像与 Smart DNS 彻底修复下载与更新时的 HTTP 404 错误（无论是否使用 VPN）；菜单名称统一为 `STORM GAMES WORLD`。
- **修复 Android 设置闪退并统一界面**：修复文件夹与游戏列表、控制与手柄、视频与图形及倒带设置闪退；将 BIOS 与扩展卡管理器统一为原生设置页面风格并配备圆形返回按钮；移除常规设置中重复的更新选项并整合至「关于与致谢」。
- **STORM 编译器、新版 Mali PanVK 驱动与 3D 深度升级**：新增 STORM 编译器性能模式与 SH-2 超频控制（RetroAchievements 硬核模式下锁定 100%），增强 ARM Mali PanVK (`malisx2`、G725/G925) 驱动支持，内置 20 款世嘉土星游戏 Vulkan 兼容配置，并升级无光晕 3D 深度渲染、新增 `Reverse Interlaced 3D` 与会聚调节。
