# STORM SATURN 1.10.0

## Русский
- **Единый интерфейс ядра STORM без упоминания сторонних кодовых имён**:
  - все видимые пользователю экраны настроек, описания игр, телеметрия HUD, системный отчёт, окно обновлений и справка полностью переведены на единое именование `Единое ядро STORM` (`STORM Unified Core`);
  - добавлена автоматическая миграция устаревших сохранённых профилей ядра в `Единое ядро STORM` без сброса пользовательских параметров.
- **Глубокая оптимизация ядра, плавности, звука и стабильности**:
  - на Android цикл эмуляции переведён на высокоточный таймер `LockSupport.parkNanos` с тонким докручиванием, примитивные JNI-геттеры видео без лишних аллокаций в памяти, безопасное уничтожение Vulkan/GLES-поверхностей и обход лишнего копирования повторяющихся кадров;
  - в нативном ядре убраны лишние блокировки `core_mu` на чтении звука и истории перемотки, добавлены пакетная буферизация сэмплов `AudioDsp` с `double` точностью и плавной автоподстройкой буфера (`Oboe burst x2`), SSE2/LUT-ускорение конвертации цветов, пакетное чтение шины памяти Saturn для RetroAchievements и читов, zero-copy передача снимков перемотки и устранение гонок JIT-памяти;
  - на Windows x64 звуковой поток `WinMmAudioOutput` сразу открывается на `48000 Гц`, вывод аудио и периодическая запись Backup RAM вынесены из-под блокировки ядра, а передача кадров использует swap ссылок.
- **Дедупликация и удобная группировка настроек**:
  - исправлены `10` рассинхронизированных ключей настроек (перемотка, быстрая перемотка без звука, турбо-макросы, виброотклик, расширенное меню паузы, читы и RetroAchievements);
  - убраны скрытые и мёртвые пункты, дубликаты резервного копирования объединены в `4` чётких действия (`Снимки`, `Экспорт`, `Импорт`, `Сброс`), перенесены по профильным разделам `Стиль карточек` (в Библиотеку ROM), `Пропуск кадров` (в Видео) и `Порт контроллера 1` (в Управление).

## English
- **Unified STORM Core branding & automatic profile migration**:
  - All user-visible settings screens, home summaries, HUD telemetry, system diagnostics, About credits, and desktop views now use `STORM Unified Core` consistently with automatic legacy preference migration.
- **Deep core performance, frame-pacing, audio & stability upgrade**:
  - Android runtime now uses sub-millisecond `LockSupport.parkNanos` frame pacing, zero-allocation primitive JNI video getters, duplicate-frame upload skipping, safe Vulkan/GLES surface teardown, `Oboe` double-burst tuning, and cached Vulkan scaling tables;
  - Native core removes `core_mu` contention on audio and rewind queries, batches per-sample audio into `AudioDsp` (`double` phase accuracy + mild DRC), vectorizes x86_64/16-bit pixel conversion, accelerates Saturn bus reads for RetroAchievements/cheats, optimizes rewind memory handoffs, and hardens JIT memory allocation;
  - Windows desktop opens `WinMmAudioOutput` directly at `48000 Hz`, decouples audio submission and Backup RAM disk writes from the emulation lock, and swaps frame buffers by reference.
- **Settings deduplication & ergonomic grouping**:
  - Fixed `10` mismatched preference keys across Audio, Input, Saves, Pause Menu, Cheats, and RetroAchievements; removed dead hidden entries; consolidated backup/export/import actions; and grouped `Card style`, `Frame skip`, and `Controller Port 1` into their intuitive sections.

## Español
- **Núcleo unificado STORM y migración automática**: todas las pantallas de configuración, resúmenes y telemetría usan ahora `STORM Unified Core` de forma uniforme con migración automática de perfiles antiguos.
- **Optimización profunda de fluidez, audio y estabilidad**: sincronización precisa `LockSupport.parkNanos`, omisión de fotogramas duplicados en Vulkan/GLES, lectura de audio sin bloqueo de núcleo, aceleración SSE2/LUT de píxeles, búsqueda rápida en bus Saturn y guardado en segundo plano en Windows.
- **Limpieza y agrupación de ajustes**: corregidas `10` claves desincronizadas, eliminados duplicados y agrupados lógicamente estilo de tarjetas, salto de fotogramas y puerto de mando.

## Français
- **Noyau unifié STORM et migration automatique**: tous les écrans de configuration et la télémétrie utilisent désormais `STORM Unified Core` avec migration transparente des anciens profils.
- **Optimisation poussée de la fluidité, du son et de la stabilité**: cadence d'images `LockSupport.parkNanos`, saut de copie des images identiques sous Vulkan/GLES, lecture audio sans verrouillage du noyau, conversion pixels SSE2/LUT et écriture Backup RAM asynchrone sous Windows.
- **Déduplication et ergonomie des réglages**: correction de `10` clés incohérentes, suppression des doublons et regroupement logique des options vidéo, contrôleurs et bibliothèque.

## Deutsch
- **Einheitliche STORM Core Kennzeichnung & Migration**: alle sichtbaren Einstellungen, Zusammenfassungen und Telemetrie-Anzeigen nutzen jetzt durchgängig `STORM Unified Core` inklusive automatischer Migration alter Profile.
- **Tiefgreifende Optimierung von Laufruhe, Audio und Stabilität**: präzises `LockSupport.parkNanos` Frame-Pacing, Überspringen unveränderter Frames in Vulkan/GLES, sperrfreies Audio/Rewind-Auslesen, SSE2/LUT-Farbkonvertierung, schnelles Saturn-Bus-Reading sowie asynchrones Backup-RAM-Speichern unter Windows.
- **Bereinigung & Gruppierung der Einstellungen**: `10` fehlerhafte Einstellungs-Keys behoben, versteckte Altlasten entfernt und Optionen logisch neu geordnet.

## Italiano
- **Marchio unificato STORM Core e migrazione automatica**: tutte le schermate e la telemetria ora mostrano `STORM Unified Core` con migrazione automatica delle vecchie preferenze.
- **Ottimizzazione profonda di fluidità, audio e stabilità**: pacing `LockSupport.parkNanos`, salto dei frame duplicati su Vulkan/GLES, lettura audio lock-free, conversione pixel SSE2/LUT, accesso rapido al bus Saturn e salvataggio Backup RAM asincrono su Windows.
- **Pulizia e raggruppamento impostazioni**: corretti `10` key non allineati, rimossi duplicati e riorganizzate le opzioni per categoria.

## Português (Brasil)
- **Identidade unificada STORM Core e migração automática**: todas as telas, resumos e telemetria agora exibem `STORM Unified Core` com migração automática de perfis antigos.
- **Otimização profunda de fluidez, áudio e estabilidade**: cadência precisa com `LockSupport.parkNanos`, descarte de cópias redundantes em Vulkan/GLES, áudio sem bloqueio de núcleo, conversão SSE2/LUT de pixels e escrita assíncrona de Backup RAM no Windows.
- **Organização e deduplicação de ajustes**: corrigidas `10` chaves dessincronizadas, removidos itens ocultos e reagrupadas as opções de vídeo, biblioteca e controles.

## Bahasa Indonesia
- **Identitas terpadu STORM Core & migrasi otomatis**: seluruh layar pengaturan, ringkasan, dan telemetri kini memakai `STORM Unified Core` dengan migrasi otomatis profil lama.
- **Optimasi mendalam kelancaran, audio & stabilitas**: pacing frame presisi `LockSupport.parkNanos`, melewati salinan frame ganda di Vulkan/GLES, baca audio bebas kunci inti, konversi piksel SSE2/LUT, dan penyimpanan Backup RAM asinkron di Windows.
- **Pembersihan & pengelompokan pengaturan**: memperbaiki `10` kunci pengaturan yang tidak sinkron, menghapus opsi tersembunyi/ganda, serta merapikan kategori Video, Perpustakaan, dan Kontrol.

## 日本語
- **統合コア表記 `STORM Unified Core` と自動移行**: すべての設定画面・サマリー・テレメトリ表示を `STORM Unified Core` に統一し、旧設定からの自動移行を実装しました。
- **フレームペーシング・音声・安定性の抜本最適化**: Androidでの `LockSupport.parkNanos` 高精度同期、Vulkan/GLESの重複フレーム転送スキップ、音声・巻き戻し参照のロック解除、SSE2/LUT高速色変換、Windowsでの非同期バックアップRAM保存を実現しました。
- **設定項目の重複排除と再整理**: 不整合のあった `10` 個の設定キーを修正し、非表示・重複項目を削除してライブラリ、映像、入力セクションへ最適配置しました。

## 简体中文
- **统一核心命名 `STORM Unified Core` 与自动迁移**：所有设置界面、摘要信息与遥测显示全面统一为 `STORM Unified Core`，并自动兼容迁移旧版配置。
- **深度优化流畅度、音频与稳定性**：Android 端采用 `LockSupport.parkNanos` 高精度帧同步与零分配 JNI 获取接口，跳过 Vulkan/GLES 重复帧上传，移除音频与倒带查询互斥锁，优化 SSE2/LUT 像素转换，Windows 端实现音频与 Backup RAM 异步无阻塞写入。
- **设置去重与分组优化**：修复 `10` 处设置键名不一致问题，清理隐藏与冗余条目，并将卡片样式、跳帧与手柄端口合理归类。
