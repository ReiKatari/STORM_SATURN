# STORM SATURN 2.4.10

## Русский (RU)
- Исправлены сбои и зависания разрешений памяти на Android 13+ (диалог доступа ко всем файлам с отложенным показом, `maxSdkVersion="32"` для `READ_EXTERNAL_STORAGE`, фоновая инициализация кэша шейдеров).
- Обновлены аутентичные телевизионные таблицы калибровки (`UEIT-0167`, `TIT-0249`, `SMPTE RP 219`, `Philips PM5544`, `EBU`, `Telefunken FuBK`, `RCA Indian Head`) и добавлен живой фон для Android и Windows.
- Удалены некорректные упоминания сторонних проектов из `README.md` и `LICENSES.md`.
- Улучшено отображение состояния сканирования библиотеки и верстка экрана добавления папки с играми.
- Усовершенствована сверка версий и загрузка с `STORM GAMES WORLD` (полное слияние `overview`, чтение SHA-1 заголовка CHD v5, приоритет `/dl/<releaseId>`, проверка размера и очистка устаревших `.part`).
- Реализован двухступенчатый DSP-эффект "Стереопанорама" (`0` = `Выключено`, уровни `1..12`) с привязкой частоты дискретизации и полным сбросом состояния на Android и Windows.

## English (EN)
- Fixed Android 13+ storage permission crashes and deadlocks (post-frame dismissible all-files dialog, `maxSdkVersion="32"` on `READ_EXTERNAL_STORAGE`, off-main-thread shader cache setup).
- Replaced TV calibration patterns with authentic broadcast test cards (`UEIT-0167`, `TIT-0249`, `SMPTE RP 219`, `Philips PM5544`, `EBU`, `Telefunken FuBK`, `RCA Indian Head`) and enabled live background on Android and Windows.
- Removed inaccurate third-party credits from `README.md` and `LICENSES.md`.
- Added a clean centered library scanning card and balanced frosted onboarding action buttons.
- Improved `STORM GAMES WORLD` matching and downloading (full `overview` merge, CHD v5 SHA-1 header reading, `/dl/<releaseId>` URL priority, downloaded size verification, and stale `.part` cleanup).
- Added Dual-Stage Stereo Panorama DSP (`0` = `Off`, levels `1..12`) with sample-rate tracking and clean state reset on Android and Windows.

## Deutsch (DE)
- Speicherberechtigungsfehler unter Android 13+ behoben (verzogerter Dialog, `maxSdkVersion="32"`, Hintergrund-Initialisierung).
- Authentische TV-Testbilder und Live-Hintergrund fur Android und Windows integriert.
- Falsche Drittanbieter-Nennungen aus `README.md` und `LICENSES.md` entfernt.
- Saubere Bibliothek-Scankarte und ausgewogene Onboarding-Schaltflachen hinzugefugt.
- `STORM GAMES WORLD`-Abgleich und Downloads verbessert (vollstandige `overview`-Zusammenfuhrung, CHD v5 SHA-1, `/dl/<releaseId>`-Prioritat, Grossenprufung, `.part`-Bereinigung).
- Zweistufiges Stereopanorama-DSP (`0` = `Aus`, Stufen `1..12`) fur Android und Windows aktualisiert.

## Espanol (ES)
- Corregidos bloqueos y fallos de permisos de almacenamiento en Android 13+.
- Anadidas cartas de ajuste de TV autenticas y fondo en vivo en Android y Windows.
- Eliminados creditos incorrectos de terceros en `README.md` y `LICENSES.md`.
- Mejorada la tarjeta de escaneo de biblioteca y los botones de configuracion inicial.
- Mejorada la coincidencia y descarga desde `STORM GAMES WORLD` (`overview`, SHA-1 CHD v5, `/dl/<releaseId>`, tamano, limpieza de `.part`).
- Implementado DSP Panorama estereo de doble etapa (`0` = `Desactivado`, niveles `1..12`) en Android y Windows.

## Francais (FR)
- Correction des blocages de permissions de stockage sous Android 13+.
- Integration des mires TV authentiques et de l'arriere-plan anime sur Android et Windows.
- Suppression des mentions tierces erronees dans `README.md` et `LICENSES.md`.
- Ajout d'une carte d'analyse de bibliotheque et de boutons d'accueil harmonises.
- Amelioration de la synchronisation et des telechargements `STORM GAMES WORLD` (`overview`, SHA-1 CHD v5, `/dl/<releaseId>`, verification de taille, nettoyage `.part`).
- Deploiement du DSP Panorama stereo double etage (`0` = `Desactive`, niveaux `1..12`) sur Android et Windows.

## Italiano (IT)
- Risolti blocchi ed errori dei permessi di archiviazione su Android 13+.
- Aggiunti monoscopi TV autentici e sfondo animato su Android e Windows.
- Rimossi crediti di terze parti errati da `README.md` e `LICENSES.md`.
- Aggiunta scheda di scansione della libreria e pulsanti iniziali bilanciati.
- Migliorati confronto e download `STORM GAMES WORLD` (`overview`, SHA-1 CHD v5, `/dl/<releaseId>`, verifica dimensione, pulizia `.part`).
- Aggiunto DSP Panorama stereo a doppio stadio (`0` = `Disattivato`, livelli `1..12`) su Android e Windows.

## Portugues (PT-BR)
- Corrigidos travamentos e falhas de permissao de armazenamento no Android 13+.
- Adicionadas cartas de calibracao de TV autenticas e fundo ao vivo no Android e Windows.
- Removidos creditos incorretos de terceiros em `README.md` e `LICENSES.md`.
- Adicionado cartao centralizado de verificacao da biblioteca e botoes iniciais uniformes.
- Melhorada a correspondencia e os downloads do `STORM GAMES WORLD` (`overview`, SHA-1 CHD v5, `/dl/<releaseId>`, tamanho, limpeza de `.part`).
- Atualizado o DSP Panorama estereo de duplo estagio (`0` = `Desativado`, niveis `1..12`) no Android e Windows.

## Bahasa Indonesia (ID)
- Memperbaiki crash dan deadlock izin penyimpanan di Android 13+.
- Menambahkan pola kalibrasi TV autentik dan latar hidup untuk Android dan Windows.
- Menghapus kredit pihak ketiga yang tidak akurat dari `README.md` dan `LICENSES.md`.
- Menambahkan kartu pemindaian pustaka yang rapi dan tombol awal yang seragam.
- Meningkatkan pencocokan dan unduhan `STORM GAMES WORLD` (`overview`, SHA-1 CHD v5, `/dl/<releaseId>`, verifikasi ukuran, pembersihan `.part`).
- Menambahkan DSP Panorama Stereo dua tahap (`0` = `Nonaktif`, level `1..12`) di Android dan Windows.

## 日本語 (JA)
- Android 13以降のストレージ権限クラッシュとデッドロックを修正しました。
- 本格的な放送用テレビテストパターンとライブ背景をAndroidとWindowsに追加しました。
- `README.md` と `LICENSES.md` から不正確な第三者クレジットを削除しました。
- ライブラリ検索中のカード表示と初期設定ボタンのレイアウトを改善しました。
- `STORM GAMES WORLD` の照合とダウンロード処理を改善しました（`overview` 統合、CHD v5 SHA-1、`/dl/<releaseId>` 優先、サイズ検証、`.part` 整理）。
- 2段構成ステレオパノラマDSP（`0` = `オフ`、レベル `1..12`）をAndroidとWindowsに実装しました。

## 한국어 (KO)
- Android 13 이상 저장소 권한 충돌 및 교착 상태를 수정했습니다.
- 정통 방송용 TV 테스트 카드와 라이브 배경을 Android 및 Windows에 추가했습니다.
- `README.md` 및 `LICENSES.md` 에서 잘못된 외부 크레딧을 제거했습니다.
- 라이브러리 검색 카드와 초기 설정 버튼 배치를 개선했습니다.
- `STORM GAMES WORLD` 버전 일치 및 다운로드를 개선했습니다 (`overview` 병합, CHD v5 SHA-1, `/dl/<releaseId>` 우선, 크기 검증, `.part` 정리).
- 이중 스테이지 스테레오 파노라마 DSP (`0` = `끔`, 레벨 `1..12`) 를 Android 및 Windows에 적용했습니다.

## 简体中文 (ZH)
- 修复了 Android 13 及以上版本的存储权限崩溃与死锁问题。
- 在 Android 和 Windows 上加入了真实的电视校准测试卡与实时背景。
- 移除了 `README.md` 和 `LICENSES.md` 中不准确的第三方署名。
- 优化了游戏库扫描卡片与初始目录引导按钮布局。
- 改进了 `STORM GAMES WORLD` 版本匹配与下载逻辑（完整合并 `overview`、CHD v5 SHA-1、`/dl/<releaseId>` 优先、大小校验及 `.part` 清理）。
- 在 Android 和 Windows 上实现了双级立体声全景 DSP（`0` = `关闭`，等级 `1..12`）。

## हिन्दी (HI)
- Android 13+ पर स्टोरेज अनुमति क्रैश और डेडलॉक को ठीक किया गया।
- Android और Windows के लिए प्रामाणिक टीवी कैलिब्रेशन टेस्ट कार्ड और लाइव पृष्ठभूमि जोड़ी गई।
- `README.md` और `LICENSES.md` से गलत तृतीय-पक्ष क्रेडिट हटाए गए।
- लाइब्रेरी स्कैनिंग कार्ड और प्रारंभिक सेटअप बटन लेआउट में सुधार किया गया।
- `STORM GAMES WORLD` मिलान और डाउनलोड को बेहतर बनाया गया (`overview` मर्ज, CHD v5 SHA-1, `/dl/<releaseId>` प्राथमिकता, आकार जांच और `.part` सफाई)।
- Android और Windows पर ड्यूल-स्टेज स्टीरियो पैनोरमा DSP (`0` = `बंद`, स्तर `1..12`) जोड़ा गया।
