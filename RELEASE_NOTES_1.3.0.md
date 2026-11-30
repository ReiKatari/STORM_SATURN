# STORM SATURN 1.3.0

## Русский
- **STORM GAMES WORLD (полное оформление как в STORM DS, с обложками Sega Saturn)**: добавлены динамический подзаголовок в шапке (статус и `%` загрузки / сводка каталога), поиск `"Поиск игр и обновлений..."`, счетчики `(N)` на всех 3 вкладках (`Sega Saturn (N)`, `Переводы (N)`, `Обновления (N)`), горизонтальные чипы фильтрации (`Все`, `STORM TEAM`, `Переводы`, `Установленные`, `Все регионы`, `USA`, `EUR`, `JPN`, `WW`), нижняя панель сортировки (6 режимов), кнопка сброса, счетчик показанных игр и многокандидатная загрузка обложек через `raw.githubusercontent.com` / GitHub Tree API с переключением зеркал.
- **Двухпанельный макет списка и деталей с обложками**: в горизонтальном режиме (`>= 680.dp`) список и карточка деталей отображаются рядом, в портрете - сворачиваемая карточка деталей сверху; карточки используют цветные плашки `StormColorPill`, обложки Sega Saturn, копируемый `ID:` и всегда раскрытый блок описания/заметок перевода, а индикатор `"Установлена"` приведен к стилю STORM DS.
- **Строгая изоляция веток обновлений (Android + Windows)**: полностью исключено предложение обновить оригинальную версию игры (например, `1.0`) на русифицированную (например, `1.4`). Оригинал может обновляться только на оригинал, русифицированная версия от STORM TEAM - только на русифицированную версию от STORM TEAM.
- **Главный экран, карточки и плашки ROM 1-в-1 как в STORM DS**: выровнена шапка главного экрана, на карточках и строках ROM приведена раскладка бейджей к точному виду STORM DS (верхняя центральная плашка `"Обновление"` с иконкой `SystemUpdateAlt`, версия, регион, звезда избранного и трофей RA), панель быстрого перехода справа (`AlphabetIndexBar`) приведена к виду STORM DS.
- **Информация по игре по долгому тапу и вкладки как в STORM DS (Android + Windows)**: на Android добавлена прокрутка контекстного меню, обновлено окно технической информации (сетка 2x2 с Product ID, форматом/дисками, размером файла и хешем, кнопка копирования), экран деталей игры переведен на компактную шапку, 5 вкладок со стартовой `"Обзор"` (`RomOverviewTab` + `RomTechPassportCard`), полностью переработанную вкладку `"Конфигурация"` на карточках `WatermelonCard` с категориями/диалогами выбора и нижнюю круглую кнопку «Назад»; на Windows добавлены контекстное меню по правому клику на карточке и 5-вкладочное окно деталей игры (`Обзор`, `Конфигурация`, `Читы`, `Достижения`, `Сохранения`).
- **Системные уведомления Android и единый раздел обновлений**: добавлен канал системных уведомлений `channel_app_updates` (прогресс, готовность к установке, запрос разрешения, ошибка) как в STORM DS; удален дубль `pref_general_updates.xml`, настройки обновлений оставлены только в `О программе` как в STORM 3DS.

## English
- **STORM GAMES WORLD (full STORM DS layout with Sega Saturn covers)**: added dynamic header subtitle (download progress `%` / catalog summary), `"Search catalog or updates..."` search bar, live `(N)` counters across all 3 tabs (`Sega Saturn (N)`, `Translations (N)`, `Updates (N)`), horizontal status & region filter chips (`All`, `STORM TEAM`, `Translations`, `Installed`, `All regions`, `USA`, `EUR`, `JPN`, `WW`), bottom 6-mode sort bar, filter reset button, shown item counter, and multi-candidate cover loader via `raw.githubusercontent.com` / GitHub Tree API with automatic fallback.
- **Responsive split list & details pane with box art covers**: side-by-side 2-pane split on wide screens (`>= 680.dp`) and collapsible top details card in portrait; color-coded `StormColorPill` metadata badges, Sega Saturn covers, copyable `ID:` pill, always-expanded release/translation notes, and STORM DS-style `Installed` badge.
- **Strict update branch isolation (Android + Windows)**: eliminated cross-branch updates such as offering a Russian translation (`1.4`) to an original ROM (`1.0`). Original ROMs update strictly to original ROMs, and STORM TEAM translations update strictly to STORM TEAM translations.
- **Exact STORM DS main screen, ROM cards & badges**: aligned library header, matched grid cards and list rows badge placement 1-to-1 to STORM DS (top-center `"Update"` pill with `SystemUpdateAlt`, version pill, region badge, favorite star, RA badge), and synced the right-side `AlphabetIndexBar`.
- **Long-tap Game Info & Tabbed Details matching STORM DS (Android + Windows)**: scrollable context menu, upgraded 2x2 hardware-badge Technical Info dialog (Product ID, format/discs, file size, hash, Copy button), redesigned Android Game Details with compact top bar, 5 tabs led by `"Overview"` (`RomOverviewTab` + `RomTechPassportCard`), rebuilt `WatermelonCard` Per-Game Config UI with category filter pills and dialogs, centered circular Back button, plus Windows right-click game context menu and 5-tab `GameDetailsModal` (`Overview`, `Configuration`, `Cheats`, `Achievements`, `Saves`).
- **Android OS update notifications & clean update settings**: added `channel_app_updates` system notifications (download progress, ready to install, permission prompt, failure) matching STORM DS, and removed duplicate `pref_general_updates.xml` so update settings live solely in `About` matching STORM 3DS.

## Deutsch
- **STORM GAMES WORLD (vollstaendiges STORM DS Design mit Sega Saturn Covern)**: dynamischer Untertitel in der Kopfzeile, Live-Zaehler `(N)` auf allen 3 Tabs (`Sega Saturn (N)`, `Uebersetzungen (N)`, `Updates (N)`), Status- und Regionsfilter-Chips sowie 6 Sortiermodi in der unteren Leiste.
- **Zweigeteilte Listen- und Detailansicht mit Covern**: nebeneinander im Querformat (`>= 680.dp`) und einklappbar im Hochformat, farbige `StormColorPill`-Tags, kopierbare `ID:`, stets geoeffnete Releasenotes und `Installiert`-Status im STORM DS Stil.
- **Strikte Trennung der Update-Zweige (Android + Windows)**: Original-ROMs aktualisieren sich ausschliesslich auf Originale, STORM TEAM Uebersetzungen ausschliesslich auf STORM TEAM Uebersetzungen.
- **Hauptbildschirm, ROM-Badges und Spielinfo wie STORM DS**: oberes zentrales `"Update"`-Badge mit `SystemUpdateAlt`-Icon, synchronisierte `AlphabetIndexBar`, scrollbarer Kontextdialog, 2x2-Hardware-Technikdialog und `Uebersicht`-Tab in den Spieldetails.
- **Android-Systembenachrichtigungen & bereinigte Update-Einstellungen**: Systemkanal `channel_app_updates` fuer App-Updates wie in STORM DS; doppelte `pref_general_updates.xml` entfernt (Updates nur unter `Ueber` wie in STORM 3DS).

## Español
- **STORM GAMES WORLD (diseno completo de STORM DS con caratulas Sega Saturn)**: subtitulo dinamico en cabecera, contadores `(N)` en las 3 pestanas (`Sega Saturn (N)`, `Traducciones (N)`, `Actualizaciones (N)`), chips de filtro por estado/region y barra inferior con 6 modos de ordenacion.
- **Diseno dividido de lista y detalles con caratulas**: vista de 2 paneles en apaisado (`>= 680.dp`) y tarjeta desplegable en vertical, etiquetas `StormColorPill`, `ID:` copiable, notas siempre visibles e indicador `Instalada` al estilo STORM DS.
- **Aislamiento estricto de ramas de actualizacion (Android + Windows)**: los ROM originales solo se actualizan a originales y las traducciones de STORM TEAM solo a traducciones de STORM TEAM.
- **Pantalla principal, insignias e informacion del juego igual a STORM DS**: insignia superior central `"Actualizar"` con icono `SystemUpdateAlt`, `AlphabetIndexBar` sincronizada, dialogo tecnico 2x2 con boton de copia y pestana inicial `"Resumen"` en los detalles del juego.
- **Notificaciones del sistema Android y ajustes limpios**: canal `channel_app_updates` para descargas de la app como en STORM DS; eliminado el duplicado `pref_general_updates.xml` dejando actualizaciones solo en `Acerca de` como en STORM 3DS.

## Français
- **STORM GAMES WORLD (interface STORM DS complete avec jaquettes Sega Saturn)** : sous-titre dynamique d'en-tete, compteurs `(N)` sur les 3 onglets (`Sega Saturn (N)`, `Traductions (N)`, `Mises a jour (N)`), filtres par statut/region et barre de tri a 6 modes.
- **Disposition liste + details avec jaquettes** : double panneau en paysage (`>= 680.dp`), carte repliable en portrait, badges `StormColorPill`, `ID:` copiable, notes toujours depliables et badge `Installee` identique a STORM DS.
- **Isolation stricte des branches de mise a jour (Android + Windows)** : un jeu original ne se met a jour que vers un original, une traduction STORM TEAM uniquement vers une traduction STORM TEAM.
- **Ecran principal, badges ROM et infos du jeu comme STORM DS** : badge central superieur `"Mise a jour"` avec `SystemUpdateAlt`, `AlphabetIndexBar` alignee, fiche technique 2x2 avec copie et onglet `"Apercu"` dans les details du jeu.
- **Notifications systeme Android et parametres simplifies** : canal `channel_app_updates` pour les mises a jour de l'application (STORM DS) et suppression du doublon `pref_general_updates.xml` (STORM 3DS).

## Bahasa Indonesia
- **STORM GAMES WORLD (tampilan lengkap STORM DS dengan sampul Sega Saturn)**: subjudul dinamis, penghitung `(N)` di semua 3 tab (`Sega Saturn (N)`, `Terjemahan (N)`, `Pembaruan (N)`), chip filter status/wilayah, dan 6 mode pengurutan.
- **Tata letak daftar & detail terpisah dengan sampul**: 2 panel berdampingan pada layar lebar (`>= 680.dp`) dan kartu detail lipat pada potret, lencana `StormColorPill`, `ID:` yang dapat disalin, catatan selalu terbuka, dan tombol `Terpasang` bergaya STORM DS.
- **Isolasi cabang pembaruan ketat (Android + Windows)**: ROM asli hanya diperbarui ke ROM asli; terjemahan STORM TEAM hanya diperbarui ke terjemahan STORM TEAM.
- **Layar utama, lencana ROM & info game seperti STORM DS**: lencana `"Pembaruan"` atas-tengah dengan ikon `SystemUpdateAlt`, `AlphabetIndexBar` selaras, dialog info teknis 2x2 dengan salin, dan tab `"Ringkasan"` pada detail game.
- **Notifikasi sistem Android & pengaturan pembaruan bersih**: kanal `channel_app_updates` seperti STORM DS dan penghapusan duplikat `pref_general_updates.xml` seperti STORM 3DS.

## Italiano
- **STORM GAMES WORLD (layout completo STORM DS con copertine Sega Saturn)**: sottotitolo dinamico, contatori `(N)` su tutte e 3 le schede (`Sega Saturn (N)`, `Traduzioni (N)`, `Aggiornamenti (N)`), chip filtro stato/regione e barra inferiore con 6 modalita di ordinamento.
- **Layout diviso lista e dettagli con copertine**: doppio pannello in orizzontale (`>= 680.dp`) e scheda dettagli richiudibile in verticale, badge `StormColorPill`, `ID:` copiabile, note sempre espanse e pulsante `Installata` stile STORM DS.
- **Isolamento rigoroso dei rami di aggiornamento (Android + Windows)**: le ROM originali si aggiornano solo a originali; le traduzioni STORM TEAM solo a traduzioni STORM TEAM.
- **Schermata principale, badge ROM e info gioco come STORM DS**: badge centrale superiore `"Aggiornamento"` con icona `SystemUpdateAlt`, `AlphabetIndexBar` allineata, finestra tecnica 2x2 con copia e scheda `"Panoramica"` nei dettagli del gioco.
- **Notifiche di sistema Android e impostazioni pulite**: canale `channel_app_updates` come in STORM DS; rimosso il duplicato `pref_general_updates.xml` lasciando gli aggiornamenti solo in `Informazioni` come in STORM 3DS.

## 日本語
- **STORM GAMES WORLD (STORM DS 完全準拠レイアウト + Sega Saturn カバー)**: 動的ヘッダーサブタイトル、全3タブ (`Sega Saturn (N)`・`翻訳 (N)`・`更新 (N)`) の件数表示、ステータス/リージョンフィルターチップ、6種類の並び替えバーを追加しました。
- **カバー付き2ペイン一覧・詳細表示**: 横画面 (`>= 680.dp`) では2ペイン表示、縦画面では開閉式詳細カードを採用し、`StormColorPill` バッジ、コピー可能な `ID:`、常時展開ノート、STORM DS 仕様の「導入済み」表示に統一しました。
- **更新ブランチの厳格分離 (Android + Windows)**: オリジナル ROM (`1.0`) に対して翻訳版 (`1.4`) への更新を提案しないよう修正しました。オリジナルはオリジナルのみ、STORM TEAM 翻訳は STORM TEAM 翻訳のみへ更新されます。
- **STORM DS 準拠のメイン画面・ROMバッジ・長押しゲーム情報**: カード/行の上部中央に `SystemUpdateAlt` 付き「更新」バッジを追加し、`AlphabetIndexBar`、スクロール対応コンテキストメニュー、2x2 技術情報ダイアログ、ゲーム詳細の「概要」タブを統一しました。
- **Android システム更新通知と設定整理**: STORM DS と同じ `channel_app_updates` 通知チャンネルを追加し、重複していた `pref_general_updates.xml` を削除して STORM 3DS と同様に「アプリについて」へ統合しました。

## Português
- **STORM GAMES WORLD (layout completo do STORM DS com capas Sega Saturn)**: subtitulo dinamico no cabecalho, contadores `(N)` nas 3 abas (`Sega Saturn (N)`, `Traducoes (N)`, `Atualizacoes (N)`), chips de filtro por status/regiao e barra inferior com 6 modos de ordenacao.
- **Layout dividido de lista e detalhes com capas**: 2 paineis lado a lado em paisagem (`>= 680.dp`) e cartao retratil em retrato, selos `StormColorPill`, `ID:` copiavel, notas sempre expandidas e indicador `Instalado` no padrao STORM DS.
- **Isolamento estrito de ramos de atualizacao (Android + Windows)**: ROMs originais atualizam apenas para originais; traducoes da STORM TEAM atualizam apenas para traducoes da STORM TEAM.
- **Tela principal, selos de ROM e info do jogo igual ao STORM DS**: selo superior central `"Atualizacao"` com icone `SystemUpdateAlt`, `AlphabetIndexBar` alinhada, dialogo tecnico 2x2 com copia e aba `"Visao geral"` nos detalhes do jogo.
- **Notificacoes de sistema Android e ajustes limpos**: canal `channel_app_updates` como no STORM DS e remocao do duplicado `pref_general_updates.xml`, mantendo atualizacoes apenas em `Sobre` como no STORM 3DS.

## 简体中文
- **STORM GAMES WORLD (完全同步 STORM DS 界面并保留 Sega Saturn 封面)**: 新增动态标题副文案、全部 3 个标签页实时计数 (`Sega Saturn (N)`、`汉化 (N)`、`更新 (N)`)、状态/地区筛选标签以及底部 6 种排序模式栏。
- **带封面的分栏列表与详情面板**: 宽屏 (`>= 680.dp`) 采用左右双栏，竖屏支持顶部可收起详情卡片；统一使用 `StormColorPill` 彩色标签、可复制 `ID:`、常驻展开的汉化说明以及 STORM DS 风格的「已安装」标识。
- **严格隔离更新分支 (Android + Windows)**: 彻底杜绝将原版游戏 (`1.0`) 提示更新为汉化版 (`1.4`) 的问题。原版仅更新为原版，STORM TEAM 汉化版仅更新为 STORM TEAM 汉化版。
- **同步 STORM DS 主界面、ROM 角标与长按游戏信息**: 卡片与列表行顶部居中新增带 `SystemUpdateAlt` 图标的「更新」角标，统一右侧 `AlphabetIndexBar`、可滚动长按菜单、2x2 硬件技术信息弹窗以及游戏详情「概览」标签页。
- **Android 系统更新通知与设置精简**: 新增与 STORM DS 一致的 `channel_app_updates` 系统更新通知渠道，并移除重复的 `pref_general_updates.xml`，仅在「关于」中保留更新设置 (与 STORM 3DS 一致)。
