# STORM SATURN 1.4.0

## Русский
- **Автозагрузка BIOS с GitHub (`STORM_SATURN_TOOLS`) и диагностика запуска (Android + Windows)**: при отсутствии оригинального BIOS (`sega_101.bin`, `mpr-17933.bin`, `saturn_bios.bin`) эмулятор автоматически скачивает актуальный релиз из `ReiKatari/STORM_SATURN_TOOLS`, безопасно распаковывает файлы в каталог `bios` и сразу удаляет загруженный архив; добавлена кнопка ручной загрузки в менеджере BIOS и точная диагностика ошибок запуска + SAF-копирование всех дорожек для `.cue`/`.m3u`.
- **Единый экран библиотеки STORM DS 9.0.1 (`MOD`-плашки и быстрые фильтры, Android + Windows)**: добавлены цветные плашки `MOD` (изумрудный для `MOD - M. RUS`/`MOD - RUS`, янтарный для остальных модов) на обложках и строках, удален дублирующий значок RA на миниатюрах и добавлен ряд быстрых фильтров `Все MOD (N)` + чипы конкретных модов; обложки и бейджи на главной отключены по умолчанию как в STORM DS.
- **Точное определение установленных игр и обновлений STORM GAMES WORLD (Android + Windows)**: устранено ложное несовпадение для скопированных образов `[MOD - M. RUS] (1G+1M)` без тега автора в имени файла; сопоставление учитывает 8-символьные серийные ID, коды дисков, точный размер исторических и актуальных релизов, квалификации изданий (`Deluxe`, `Scenario 1/2/3`, `Premium Disc`) и римские цифры при сохранении строгой изоляции веток.
- **Единый 3D-скин Sega Saturn, оверлей, шейдеры RetroArch и 3D-глубина**: перерисован объемный 3D-корпус Sega Saturn с 2-колоночной галереей живых предпросмотров, диалог шейдеров RetroArch переведен на `SettingsDialogScaffold` с круглой кнопкой «Назад», локализованы все 8 режимов 3D-глубины на 10 языков, дополнительные кнопки оверлея скрыты по умолчанию и перекомпонованы без наложений, а нижний отступ от системной панели убран во всех окнах Android.
- **Единое окно обновлений, настройки FSR и 10-язычная локализация**: окно обновлений полностью синхронизировано со STORM DS на всех 10 языках; параметры `AMD FidelityFX Super Resolution (FSR)` и 5 пресетов качества с одинаковой резкостью (`25%`/`50%`/`65%`/`80%`/пользовательская) унифицированы между Android и Windows.

## English
- **Automatic `STORM_SATURN_TOOLS` BIOS download and launch diagnostics (Android + Windows)**: when original BIOS dumps (`sega_101.bin`, `mpr-17933.bin`, `saturn_bios.bin`) are missing, the emulator automatically downloads the latest release from `ReiKatari/STORM_SATURN_TOOLS`, unpacks all files safely into `bios`, and deletes the archive immediately; added a manual download button in the BIOS manager, clear launch error messages, and SAF multi-track staging for `.cue`/`.m3u` images.
- **Full STORM DS 9.0.1 Library Parity (`MOD` pills & quick filters, Android + Windows)**: added color-coded `MOD` cover pills (emerald for Russian translation mods, amber for other mods), removed the duplicate RA overlay on list thumbnails, added `All MODs (N)` and per-MOD quick filter chips, and defaulted home box art and badge toggles to OFF matching STORM DS.
- **Accurate STORM GAMES WORLD installed games and update detection (Android + Windows)**: fixed missed detection on copied `[MOD - M. RUS] (1G+1M)` images lacking an author string in the filename by matching 8-hex disc serials, product codes, exact current/historical release byte sizes, edition qualifiers (`Deluxe`, `Scenario 1/2/3`, `Premium Disc`), and Roman numerals while keeping strict update branch isolation.
- **Upgraded 3D Sega Saturn skin, touch layout, RetroArch shaders & 3D Depth i18n**: rebuilt the procedural 3D Sega Saturn console frame with a 2-column live-preview picker, rebuilt the RetroArch Shader Pack dialog with `SettingsDialogScaffold` and circular Back button, localized all 8 3D Depth modes across 10 languages, hid auxiliary overlay buttons by default with larger non-overlapping gameplay controls, and removed the bottom system bar inset gap across all Android screens.
- **Synced Update Dialog & Unified FSR Settings (Android + Windows)**: fully synced the Update Dialog and localized strings with STORM DS across all 10 languages, and unified `AMD FidelityFX Super Resolution (FSR)` and its 5 quality/sharpness presets (`25%`/`50%`/`65%`/`80%`/custom) across Android and Windows.

## Deutsch
- **Automatischer `STORM_SATURN_TOOLS` BIOS-Download (Android + Windows)**: fehlende Original-BIOS-Dateien werden automatisch von `ReiKatari/STORM_SATURN_TOOLS` geladen, in `bios` entpackt und das Archiv sofort geloescht; inklusive SAF-Staging fuer `.cue`/`.m3u`.
- **Bibliotheksparitaet mit STORM DS 9.0.1 (`MOD`-Badges & Schnellfilter)**: farbige `MOD`-Badges auf Covern/Listen, entferntes doppeltes RA-Overlay und `Alle MODs (N)`-Filterleiste; Cover/Badges standardmaessig deaktiviert.
- **Prazise SGW-Spiel- und Update-Erkennung**: Abgleich ueber 8-stellige Disc-Seriennummern, Dateigroessen aktueller/aelterer Releases, Editionskennungen und `[MOD - M. RUS]`-Signatur bei strikter Branch-Trennung.
- **3D-Saturn-Skin, Touch-Layout, RetroArch-Shader & 3D-Tiefe**: neue 2-spaltige Skin-Vorschau, `SettingsDialogScaffold` mit rundem Zurueck-Button fuer Shader, alle 8 3D-Tiefenmodi in 10 Sprachen lokalisiert, Zusatz-Buttons standardmaessig ausgeblendet und Systemleisten-Abstand unten entfernt.
- **Einheitlicher Update-Dialog & FSR-Qualitaetsprofile**: Update-Dialog an STORM DS angeglichen und FSR-Qualitaetsstufen/Schaerfe (`25%`/`50%`/`65%`/`80%`/benutzerdefiniert) zwischen Android und Windows vereinheitlicht.

## Español
- **Descarga automatica de BIOS desde `STORM_SATURN_TOOLS` (Android + Windows)**: descarga el ultimo archivo ZIP, lo descomprime en `bios` y borra el comprimido al instante, con copia SAF de pistas para `.cue`/`.m3u`.
- **Paridad de biblioteca STORM DS 9.0.1 (`MOD` y filtros rapidos)**: insignias `MOD` en portadas y filas, eliminacion de icono RA duplicado y barra `Todos los MODs (N)`; portadas e insignias desactivadas por defecto.
- **Deteccion precisa de juegos y actualizaciones en STORM GAMES WORLD**: coincidencia por serial hex de 8 digitos, tamano exacto de cada version, calificadores de edicion (`Scenario 1/2/3`, `Deluxe`) y firma `[MOD - M. RUS]`.
- **Skin 3D Saturn, controles tactiles, shaders RetroArch y profundidad 3D**: selector 3D con vista previa en 2 columnas, dialogo RetroArch con boton circular Atras, 8 modos de profundidad 3D en 10 idiomas, botones auxiliares ocultos por defecto y sin margen inferior de barra del sistema.
- **Dialogo de actualizacion y FSR unificados**: dialogo de actualizaciones sincronizado con STORM DS en 10 idiomas y 5 preajustes de calidad/nitidez FSR (`25%`/`50%`/`65%`/`80%`/personalizado) identicos en Android y Windows.

## Français
- **Telechargement automatique du BIOS `STORM_SATURN_TOOLS` (Android + Windows)** : telecharge la derniere archive, l'extrait dans `bios` et la supprime immediatement, avec copie multi-pistes `.cue`/`.m3u` sous SAF.
- **Parite bibliotheque STORM DS 9.0.1 (badges `MOD` et filtres rapides)** : badges `MOD` sur jaquettes et lignes, suppression du doublon RA et puces `Tous les MODs (N)` ; jaquettes et badges desactives par defaut.
- **Detection fiable des jeux et mises a jour STORM GAMES WORLD** : identification par serie hex 8 caracteres, taille exacte des versions publiees, qualificateurs d'edition et signature `[MOD - M. RUS]`.
- **Skin 3D Saturn, disposition tactile, shaders RetroArch et profondeur 3D** : galerie 3D a 2 colonnes en direct, dialogue RetroArch `SettingsDialogScaffold` avec bouton Retour circulaire, 8 modes 3D traduits en 10 langues, boutons auxiliaires masques par defaut et suppression de la marge systeme inferieure.
- **Dialogue de mise a jour et pre-reglages FSR unifies** : fenetre de mise a jour synchronisee avec STORM DS en 10 langues et 5 profils FSR (`25%`/`50%`/`65%`/`80%`/personnalise) identiques sur Android et Windows.

## Bahasa Indonesia
- **Unduhan otomatis BIOS `STORM_SATURN_TOOLS` (Android + Windows)**: mengunduh arsip terbaru, mengekstrak ke folder `bios`, dan langsung menghapus arsip, lengkap dengan staging trek `.cue`/`.m3u`.
- **Paritas pustaka STORM DS 9.0.1 (lencana `MOD` & filter cepat)**: lencana `MOD` di sampul/baris, penghapusan overlay RA ganda, filter `Semua MOD (N)`, dan sampul/lencana default nonaktif.
- **Deteksi game terpasang & pembaruan SGW lebih akurat**: pencocokan melalui serial heks 8-digit, ukuran rilis historis/terbaru, pengenal edisi (`Scenario 1/2/3`, `Deluxe`), dan tanda `[MOD - M. RUS]`.
- **Skin 3D Saturn, tata letak sentuh, shader RetroArch & Kedalaman 3D**: pratinjau skin 2 kolom, dialog shader RetroArch dengan tombol Kembali bulat, 8 mode kedalaman 3D dalam 10 bahasa, tombol tambahan disembunyikan secara default, dan tanpa celah bilah navigasi bawah.
- **Dialog pembaruan & mode kualitas FSR seragam**: jendela pembaruan diselaraskan dengan STORM DS di 10 bahasa dan 5 preset kualitas FSR (`25%`/`50%`/`65%`/`80%`/kustom) seragam di Android dan Windows.

## Italiano
- **Download automatico BIOS da `STORM_SATURN_TOOLS` (Android + Windows)**: scarica l'ultima release, estrae i file in `bios` ed elimina subito l'archivio, con supporto multi-traccia SAF `.cue`/`.m3u`.
- **Parita libreria STORM DS 9.0.1 (badge `MOD` e filtri rapidi)**: badge `MOD` su copertine e righe, rimozione overlay RA duplicato, chip `Tutti i MOD (N)` e copertine/badge disattivati per impostazione predefinita.
- **Rilevamento accurato giochi e aggiornamenti SGW**: corrispondenza per seriale hex a 8 cifre, dimensione esatta delle release pubblicate, qualificatori edizione e firma `[MOD - M. RUS]`.
- **Skin 3D Saturn, layout touch, shader RetroArch e Profondita 3D**: selettore a 2 colonne con anteprima dal vivo, dialog RetroArch con pulsante Indietro circolare, 8 modalita 3D localizzate in 10 lingue, pulsanti extra nascosti di default e rimozione del margine inferiore di sistema.
- **Finestra aggiornamenti e FSR unificati**: dialog aggiornamenti allineato a STORM DS in 10 lingue e 5 preset FSR (`25%`/`50%`/`65%`/`80%`/personalizzato) identici tra Android e Windows.

## 日本語
- **`STORM_SATURN_TOOLS` BIOS 自動ダウンロードと起動診断 (Android + Windows)**: BIOS が未配置の場合、最新の `STORM_SATURN_TOOLS` ZIP を取得して `bios` へ展開し即座にアーカイブを削除します。SAF 環境の `.cue`/`.m3u` 複数トラック複製にも対応しました。
- **STORM DS 9.0.1 ライブラリ準拠 (`MOD` バッジとクイックフィルター)**: カバー/リスト行に `MOD` ピルを追加し、重複していた RA アイコンを削除、`すべてのMOD (N)` フィルターチップを追加しました (ホームカバーとバッジの初期値は OFF)。
- **STORM GAMES WORLD 導入済み・更新検出の修正**: 8桁 Hex シリアル、リリース別ファイルサイズ、エディション識別子、`[MOD - M. RUS]` 署名による正確な 1対1 判定を実装しました。
- **3D Saturn スキン、操作レイアウト、RetroArch シェーダー、3D深度多言語化**: 2列ライブプレビュー付き3Dケーススキン、円形戻るボタン付き RetroArch シェーダーUI、全8種3D深度モードの10言語翻訳、補助ボタンの初期非表示化、下部システムバー余白の撤廃を実施しました。
- **アップデート画面と FSR 設定の統一**: 更新ダイアログを STORM DS 準拠で10言語化し、FSR 品質プリセット (`25%`/`50%`/`65%`/`80%`/カスタム) を Android と Windows で統一しました。

## Português
- **Download automatico de BIOS via `STORM_SATURN_TOOLS` (Android + Windows)**: baixa a versao mais recente, extrai para a pasta `bios` e apaga o arquivo compactado logo em seguida, com suporte multi-faixa `.cue`/`.m3u` via SAF.
- **Paridade de biblioteca STORM DS 9.0.1 (selos `MOD` e filtros rapidos)**: selos `MOD` em capas e linhas, remocao do icone RA duplicado e barra `Todos os MODs (N)`; capas e selos desativados por padrao.
- **Deteccao precisa de jogos e atualizacoes no SGW**: correspondencia por serial hex de 8 digitos, tamanho exato de cada lancamento, qualificadores de edicao e assinatura `[MOD - M. RUS]`.
- **Skin 3D Saturn, layout de toque, shaders RetroArch e Profundidade 3D**: grade 2 colunas com previa ao vivo, dialogo RetroArch com botao circular Voltar, 8 modos 3D em 10 idiomas, botoes auxiliares ocultos por padrao e remocao do espaco inferior da barra do sistema.
- **Janela de atualizacao e FSR unificados**: dialogo de atualizacoes alinhado ao STORM DS em 10 idiomas e 5 predefinicoes FSR (`25%`/`50%`/`65%`/`80%`/personalizado) identicas no Android e Windows.

## 简体中文
- **自动从 `STORM_SATURN_TOOLS` 下载 BIOS 并增强启动诊断 (Android + Windows)**: 缺少官方 BIOS 时自动下载最新压缩包并解压至 `bios` 目录随后立即删除压缩包；支持 SAF 模式下 `.cue`/`.m3u` 多音轨自动复制。
- **同步 STORM DS 9.0.1 游戏库 (`MOD` 标签与快捷筛选)**: 封面与列表行新增 `MOD` 徽章，移除列表缩略图上重复的 RA 图标，新增 `全部 MOD (N)` 快捷筛选栏；首页封面与徽章开关默认关闭。
- **修复 STORM GAMES WORLD 已安装游戏与更新识别**: 支持 8 位十六进制序列号、历史/当前版本精确字节大小、版本后缀及 `[MOD - M. RUS]` 特征匹配，严格保持分支隔离。
- **升级 Sega Saturn 3D 主机皮肤、触控布局、RetroArch 着色器与 3D 景深多语言化**: 新增双列实时预览 3D 皮肤选择器、带圆形返回按钮的 RetroArch 着色器对话框、8 种 3D 景深模式十语本地化，默认隐藏辅助按键并移除所有 Android 页面底部系统栏留白。
- **统一更新弹窗与 FSR 画质设置**: 更新弹窗完全对齐 STORM DS 并完成十语本地化，Android 与 Windows 统一采用相同的 `AMD FidelityFX Super Resolution (FSR)` 与 5 档画质/锐度预设 (`25%`/`50%`/`65%`/`80%`/自定义)。
