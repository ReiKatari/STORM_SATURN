# STORM SATURN 2.4.7

## Русский (RU)
- **Компактные иконочные фильтры библиотеки в одну строку:** фильтры Категорий, Платформ и MOD объединены в единую строку из выпадающих списков только с яркими 24dp иконками и стрелкой (при открытии отображаются полные названия и иконки); первым пунктом платформ всегда идет «Платформа: Все», а при каждом запуске приложения активный фильтр гарантированно сбрасывается на «Все игры».
- **Полновысотный горизонтальный экран и эргономичное управление у краев:** игровой экран в ландшафте растягивается от верхнего до нижнего края экрана (0..height) с сохранением пропорций, а сенсорные кнопки управления и 2x2 боковые блоки горячих клавиш прижаты ближе к левому и правому краям экрана (внешний отступ 6dp) без перекрытий.

## English (EN)
- **Single-Row Icon-Only Library Filter Dropdowns:** merged Category, Platform, and optional MOD filters into one compact row showing centered 24dp icons with a 16dp chevron in a 40dp pill (keeping full icons and labels in the opened popup), with "Platform: All" first and default ALL active on launch.
- **Full-Height Landscape Screen & Edge-Hugging Controls:** landscape gameplay stretches top-to-bottom (0..height) with preserved aspect ratio, while touch controls and 2x2 landscape hotkey wings hug the outer left and right edges (6dp outer margin) with zero overlaps.

## Español (ES)
- **STORM SATURN 2.4.7:** Filtros de biblioteca compactos en una sola fila solo con iconos, inicio siempre en Todos y Plataforma: Todas primero, pantalla horizontal a altura completa y controles junto a los bordes (margen exterior de 6dp).

## Français (FR)
- **STORM SATURN 2.4.7:** Filtres de bibliotheque compacts sur une seule ligne avec icones uniquement, demarrage toujours sur Tout et Plateforme : Toutes en premier, ecran paysage pleine hauteur et controles colles aux bords (marge 6dp).

## Deutsch (DE)
- **STORM SATURN 2.4.7:** Kompakte Bibliotheksfilter in einer Zeile nur mit Symbolen, Start immer auf Alle mit Plattform: Alle zuerst, Querformat-Bildschirm in voller Hoehe und randnahe Steuerung (6dp Aussenabstand).

## Italiano (IT)
- **STORM SATURN 2.4.7:** Filtri libreria compatti su una sola riga con sole icone, avvio sempre su Tutti e Piattaforma: Tutte per primo, schermo orizzontale a tutta altezza e controlli vicini ai bordi (margine 6dp).

## Português (PT-BR)
- **STORM SATURN 2.4.7:** Filtros da biblioteca compactos em uma linha apenas com icones, inicializacao sempre em Todos com Plataforma: Todas primeiro, tela paisagem em altura total e controles proximos as bordas (margem 6dp).

## Bahasa Indonesia (ID)
- **STORM SATURN 2.4.7:** Filter pustaka satu baris ringkas khusus ikon, selalu mulai dari Semua dengan Platform: Semua di urutan pertama, layar lanskap tinggi penuh, dan kontrol merapat ke tepi layar (margin luar 6dp).

## 日本語 (JA)
- **STORM SATURN 2.4.7:** カテゴリ・機種・MODフィルタを1行のアイコン専用ドロップダウンに統合し、起動時は常に「すべて」、機種先頭は「プラットフォーム: すべて」で開始し、横画面は高さ100%表示と外周6dpの端寄せ操作に対応しました。

## 한국어 (KO)
- **STORM SATURN 2.4.7:** 카테고리/플랫폼/MOD 필터를 한 줄 아이콘 전용 드롭다운으로 통합하고, 시작 시 항상 전체 및 플랫폼: 전체 우선으로 초기화하며, 가로 화면 전체 높이 확장 및 6dp 외곽 여백의 가장자리 밀착 조작을 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM SATURN 2.4.7:** 将分类、平台与 MOD 筛选合并为单行图标下拉栏，启动时始终默认重置为“全部”并统一首项为“平台: 全部”，横屏画面占满全高且触控按键与热键翼紧贴左右边缘（6dp 外边距）。

## हिन्दी (HI)
- **STORM SATURN 2.4.7:** श्रेणी, प्लेटफॉर्म और MOD फिल्टर को एक पंक्ति के आइकन-ओनली ड्रॉपडाउन में जोड़ा गया, ऐप लॉन्च हमेशा सभी और प्लेटफ़ॉर्म: सभी पर शुरू होता है, लैंडस्केप स्क्रीन पूरी ऊंचाई भरती है और कंट्रोल 6dp बाहरी मार्जिन के साथ किनारों के पास रहते हैं।

---

# STORM SATURN 2.4.6

## Русский (RU)
- **Кристально чистый звук и стабильность Android 13 / TV Box:** полностью устранены принудительные глухие low-pass фильтры звука и инверсия Oboe DRC (возвращено чистое звучание эталона 1.3.0), перенесены защита пересоздания Vulkan-семафоров, безопасный жизненный цикл пользовательских ICD-драйверов (`safe_close_vk_lib`), единственная активная видеоповерхность и троттленный ADPF, исключающие белый экран и вылеты на Android 13 и ТВ-приставках.
- **Истинно замедленная перемотка Rewind:** скорость 0.5x откалибрована до плавного покадрового замедления (~6 кадров/сек назад с учетом интервала снимков) для миллисекундного контроля, сохранены единые 3 жеста (короткое нажатие, удержание, двойной клик для кругового меню скорости) для Ускорения и Перемотки.
- **Крупные горячие клавиши и идеальные оверлеи:** горячие клавиши в горизонтальном режиме увеличены в 1.5+ раза (от 44dp) с гарантированным резервом пространства без наложения и обрезки кнопок платформ (MIC, COIN, L/R, ZL/ZR), во всех эмуляторах применена единая прямоугольная портретная панель горячих клавиш и аутентичная ровная геометрия реальных контроллеров без наклонов.
- **Полная унификация главного экрана, Настроек и Windows x64:** внедрена единая строка сортировки в стиле STORM GCW (выпадающий список с иконками A-Z, Недавние, По времени, Платформа + счетчик игр + Сетка/Список), двойные выпадающие фильтры Категорий и Платформ с иконками, единый 12-раздельный хаб Настроек, 5 канонических профилей STORM COMPILER, 4 профиля производительности, очищенные рабочие шейдеры и уникальные безели.
- **Платформенные улучшения STORM SATURN:** Добавлена внутриигровая панель цветных анимированных горячих клавиш (портретная полоса под экраном и ландшафтные боковые блоки) с поддержкой 3 жестов FF/Rewind и каруселью, переведены иконки меню паузы на цветные бейджи StormPauseTileIcon, диалог режима STORM COMPILER в системных настройках открывается в полноэкранном Cyber Dark стиле, удален верхний баннер обновлений SGW, кнопка Выхода скрыта на телефонах и показана только на Android TV, добавлена сортировка по платформе и выпадающий фильтр MOD с иконками, полностью очищены упоминания Dynarec/JIT в пользу STORM COMPILER и повышена устойчивость загрузок SGW к HTTP 404.

## English (EN)
- **Crystal-Clear Audio & Android 13 / TV Box Stability:** eliminated forced muffled audio low-pass filters and Oboe DRC issues (restoring crystal-clear 1.3.0-grade fidelity), deployed Vulkan acquire semaphore recreation, safe custom ICD lifecycle (`safe_close_vk_lib`), single active video surface allocation, and throttled ADPF to eliminate 2-3 minute white-screen exits on Android 13 TV boxes.
- **True Slow-Motion Rewind Calibration:** calibrated 0.5x rewind to smooth millisecond-accurate slow motion (~6 game frames/sec backward, capture-interval compensated) with unified 3-gesture controls (tap toggle, hold momentary, double-tap radial speed wheel) for both Fast-Forward and Rewind.
- **Larger Landscape Hotkeys & Authentic Overlays:** enlarged landscape wing hotkeys by 1.5x+ (>= 44dp) with dedicated clearance preventing MIC/COIN/shoulder overlap, unified edge-to-edge rectangular portrait hotkey bars, and authentic straight real-hardware controller geometry across all platforms.
- **Full Home, Settings & Windows x64 Unification:** unified STORM GCW-style Sort Bar (icon dropdown + game counter + Grid/List toggle), dual Category + Platform icon dropdowns, 12-section Settings hub, 5 canonical STORM COMPILER modes, 4 Performance modes, deduplicated working shaders, and unique platform bezels.
- **STORM SATURN Highlights:** Added a colored animated in-game hotkey bar (edge-to-edge portrait dock below screen and landscape side wings) wired to Saturn actions with 3-gesture Fast Forward/Rewind wheels, upgraded Pause Menu tiles to colorful StormPauseTileIcon squircles, switched System list settings dialogs (including STORM COMPILER Mode) to fullscreen Cyber Dark dialogs, removed the top SGW updates banner, restricted the Home Exit button to Android TV, added By Platform sorting plus an iconized MOD dropdown, purged all Dynarec/JIT strings in favor of STORM COMPILER, and hardened SGW downloads against HTTP 404.

## Español (ES)
- **STORM SATURN 2.4.6:** Audio cristalino sin filtro low-pass forzado, estabilidad total en Android 13 y TV Box (semaforos Vulkan y superficie unica), rebobinado 0.5x en camara lenta real, teclas rapidas horizontales 1.5x mas grandes sin solapamiento, barra de ordenacion unificada estilo STORM GCW, 12 secciones de Ajustes y paridad completa en Windows x64.

## Français (FR)
- **STORM SATURN 2.4.6:** Audio cristallin sans filtre passe-bas force, stabilite Android 13 / TV Box (semaphores Vulkan et surface unique), rembobinage 0.5x au ralenti precis, raccourcis paysage agrandis 1.5x sans chevauchement, barre de tri unifiee style STORM GCW, 12 sections de Parametres et parite Windows x64 complete.

## Deutsch (DE)
- **STORM SATURN 2.4.6:** Kristallklarer Ton ohne erzwungenen Tiefpassfilter, volle Android 13 / TV-Box-Stabilitaet (Vulkan-Semaphoren und Einzelflaeche), echtes Zeitlupen-Rewind bei 0.5x, 1.5x groessere Querformat-Hotkeys ohne Ueberlappung, einheitliche STORM GCW-Sortierleiste, 12 Einstellungsbereiche und Windows x64 Paritaet.

## Italiano (IT)
- **STORM SATURN 2.4.6:** Audio cristallino senza filtro passa-basso forzato, stabilita completa su Android 13 e TV Box (semafori Vulkan e superficie singola), riavvolgimento 0.5x al rallentatore reale, tasti rapidi orizzontali 1.5x piu grandi senza sovrapposizioni, barra ordinamento stile STORM GCW, 12 sezioni Impostazioni e parita Windows x64.

## Português (PT-BR)
- **STORM SATURN 2.4.6:** Audio cristalino sem filtro passa-baixa forcado, estabilidade total no Android 13 e TV Box (semaforos Vulkan e superficie unica), retrocesso 0.5x em camera lenta real, atalhos horizontais 1.5x maiores sem sobreposicao, barra de ordenacao unificada estilo STORM GCW, 12 secoes de Configuracoes e paridade Windows x64.

## Bahasa Indonesia (ID)
- **STORM SATURN 2.4.6:** Audio jernih tanpa filter low-pass paksa, stabilitas penuh Android 13 / TV Box (semafor Vulkan dan permukaan tunggal), rewind 0.5x gerak lambat presisi, tombol pintas lanskap 1.5x lebih besar tanpa tumpang tindih, bilah urut terpadu gaya STORM GCW, 12 halaman Pengaturan, dan paritas Windows x64.

## 日本語 (JA)
- **STORM SATURN 2.4.6:** 強制ローパスフィルタを除去したクリアな音質、Android 13 / TV Box向けVulkanセマフォ再生成・単一サーフェスによる安定化、真のスローモーション0.5x巻き戻し、重なりのない1.5倍大型横画面ホットキー、STORM GCW形式の並び替えバー、12カテゴリ統一設定およびWindows x64完全統一を実現しました。

## 한국어 (KO)
- **STORM SATURN 2.4.6:** 강제 로우패스 필터를 제거한 선명한 오디오, Android 13 / TV 박스 안정화(Vulkan 세마포어 재생성 및 단일 서피스), 진정한 슬로우모션 0.5x 되감기, 겹침 없는 1.5배 대형 가로 핫키, STORM GCW 스타일 정렬 바, 12개 통합 설정 페이지 및 Windows x64 완전 통일을 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM SATURN 2.4.6:** 彻底移除强制闷音低通滤波并恢复清澈音质，全面加固 Android 13 与电视盒子稳定性（Vulkan 信号量重建与单一画面层），精准校准 0.5x 慢动作倒带，横屏快捷键放大 1.5 倍以上且零重叠，统一 STORM GCW 风格排序栏、12 大设置页面及 Windows x64 完整体验。

## हिन्दी (HI)
- **STORM SATURN 2.4.6:** जबरन मफल लो-पास ऑडियो हटाकर साफ ध्वनि, Android 13 और TV Box स्थिरता (Vulkan सेमाफोर और सिंगल सरफेस), सटीक स्लो-मोशन 0.5x रिवाइंड, बिना ओवरलैप 1.5x बड़े लैंडस्केप हॉटकी, STORM GCW शैली की सॉर्ट बार, 12 एकीकृत सेटिंग पेज और Windows x64 पूर्ण समानता जोड़ी गई है।

---

# STORM SATURN 2.3.0

## Русский (RU)
- **Единые оверлеи, 3D-анимации и 8-осевой аркадный рычаг:** обновлена анимация утапливания крестовины во всех эмуляторах, добавлен анимированный 8-осевой рычаг для аркадных платформ, горячие клавиши скрываются по умолчанию в аккуратную 2-рядную панель с быстрой заменой и переменой местами стика и крестовины.
- **Стабильный Vulkan 1.0 и поворот экрана:** устранен ложный откат Vulkan на OpenGL при повороте в ландшафтный режим и добавлены безопасные фоллбэки Vulkan 1.0 для старых устройств.
- **Ядро, производительность и исправления:** реализован чип дешифрования Sega 315-5881 и исправлены таблицы картриджей Sega ST-V (полная работа Radiant Silvergun и Cotton 2 с полными английскими названиями), увеличены горячие клавиши в 2-рядной панели и исправлен Vulkan 1.0.

## English (EN)
- **Unified Overlays, 3D Press Animations & 8-Way Arcade Lever:** upgraded inward-depress D-Pad animations across all emulators, added an animated 8-way arcade lever for arcade systems, and unified hotkeys into a hidden-by-default 2-row drawer with 1-tap D-Pad/Stick toggle and position swap.
- **Stable Vulkan 1.0 & Landscape Rotation:** eliminated false Vulkan-to-OpenGL fallbacks during landscape rotation and added safe Vulkan 1.0 fallbacks for older devices.
- **Core, Performance & Fixes:** implemented Sega 315-5881 decryption and fixed Sega ST-V cartridge layouts (full support for Radiant Silvergun and Cotton 2 with full English titles), enlarged 2-row hotkeys, and fixed Vulkan 1.0.

## Español (ES)
- **STORM SATURN 2.3.0:** Animaciones unificadas de cruceta hundida, palanca arcade de 8 direcciones, panel desplegable de 2 filas para teclas rapidas con intercambio de cruceta y stick, correccion de Vulkan 1.0 en horizontal y mejoras de rendimiento y estabilidad.

## Français (FR)
- **STORM SATURN 2.3.0:** Animations unifiees de croix directionnelle, levier arcade 8 directions, tiroir de raccourcis sur 2 lignes masque par defaut avec permutation croix/stick, correctif Vulkan 1.0 en mode paysage et optimisations de performances.

## Deutsch (DE)
- **STORM SATURN 2.3.0:** Einheitliche 3D-Steuerkreuz-Animationen, animierter 8-Wege-Arcade-Hebel, standardmaessig ausgeblendete 2-zeilige Hotkey-Leiste mit D-Pad/Stick-Tausch, Vulkan-1.0-Querformat-Fix sowie Leistungs- und Stabilitaetsverbesserungen.

## Italiano (IT)
- **STORM SATURN 2.3.0:** Animazioni unificate del D-Pad, leva arcade a 8 direzioni, pannello tasti rapidi su 2 righe nascosto di default con scambio D-Pad/Stick, correzione Vulkan 1.0 in orizzontale e miglioramenti di prestazioni e stabilita.

## Português (PT-BR)
- **STORM SATURN 2.3.0:** Animacoes unificadas do D-Pad, alavanca arcade de 8 direcoes, painel recolhivel de atalhos em 2 linhas com troca de posicao D-Pad/Stick, correcao do Vulkan 1.0 no modo paisagem e melhorias de desempenho e estabilidade.

## Bahasa Indonesia (ID)
- **STORM SATURN 2.3.0:** Animasi D-Pad terpadu, tuas arkade 8 arah, panel tombol pintas 2 baris tersembunyi secara default dengan penukaran posisi D-Pad/Stick, perbaikan Vulkan 1.0 mode lanskap, serta peningkatan performa dan stabilitas.

## 日本語 (JA)
- **STORM SATURN 2.3.0:** 全エミュレータ共通の十字キー押し込みアニメーション、8方向アーケードレバー、標準非表示の2段ホットキーパネル(十字キー/スティック切替・位置入替対応)、横画面Vulkan 1.0修正、パフォーマンスと安定性の向上を実施しました。

## 한국어 (KO)
- **STORM SATURN 2.3.0:** 통합 십자키 눌림 애니메이션, 8방향 아케이드 레버, 기본 숨김 2줄 단축키 패널(십자키/스틱 전환 및 위치 교환 지원), 가로 화면 Vulkan 1.0 수정 및 성능/안정성 개선을 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM SATURN 2.3.0:** 统一十字键下沉按压动画与8方向街机摇杆，新增默认隐藏的双行快捷键抽屉(支持十字键与摇杆切换及位置互换)，修复横屏 Vulkan 1.0 回退问题并全面优化核心性能与稳定性。

## हिन्दी (HI)
- **STORM SATURN 2.3.0:** एकीकृत D-Pad एनिमेशन, 8-दिशा आर्केड लीवर, डिफॉल्ट रूप से छिपा हुआ 2-पंक्ति हॉटकी पैनल (D-Pad/स्टिक स्विच और स्थान अदला-बदली सहित), लैंडस्केप Vulkan 1.0 सुधार तथा प्रदर्शन और स्थिरता अनुकूलन शामिल हैं।

---

# STORM SATURN 2.2.0

## Русский (RU)
- **Vulkan 1.0 и поддержка драйвера MaliSX2 0.7.0:** снижено минимальное требование Vulkan с 1.1 до 1.0 для старых устройств и внедрена полная поддержка драйвера `bmdhacks/malisx2` 0.7.0 (включая GPU Mali 5-го поколения и Android 9+).
- **Гибкая настройка управления и оверлеев:** расширены настройки оверлея (иконки, цветовые акценты, стили стиков и кнопок) и исправлено срабатывание анимации левого стика при нажатии на крестовину.
- **Оптимизация и исправления платформы:** исправлено смещение и обрезка экрана в горизонтальной ориентации на Vulkan, усилена защита загрузчика архивов ST-V от поврежденных ZIP.

## English (EN)
- **Vulkan 1.0 & MaliSX2 0.7.0 Driver Support:** lowered minimum Vulkan requirement from 1.1 to 1.0 for older devices and integrated full `bmdhacks/malisx2` 0.7.0 driver support (including 5th-gen Mali GPUs and Android 9+).
- **Flexible Controls & Overlay Customization:** expanded touch overlay customization (icons, accent colors, stick and button styles) and fixed D-Pad presses triggering left stick animation.
- **Platform Optimizations & Fixes:** fixed Vulkan landscape viewport offset and cropping and hardened the ST-V archive loader against corrupt ZIP files.

## Español (ES)
- **STORM SATURN 2.2.0:** Soporte completo de Vulkan 1.0 y controlador `bmdhacks/malisx2` 0.7.0, personalizacion flexible de controles y superposiciones, ademas de mejoras de rendimiento y estabilidad de plataforma.

## Français (FR)
- **STORM SATURN 2.2.0:** Prise en charge de Vulkan 1.0 et du pilote `bmdhacks/malisx2` 0.7.0, personnalisation avancee des commandes tactiles, ainsi que des optimisations de performances et correctifs de plateforme.

## Deutsch (DE)
- **STORM SATURN 2.2.0:** Volle Vulkan-1.0-Unterstuetzung und `bmdhacks/malisx2` 0.7.0 Treiberintegration, flexible Overlay- und Steuerungsanpassung sowie Plattform-Optimierungen und Fehlerbehebungen.

## Italiano (IT)
- **STORM SATURN 2.2.0:** Supporto completo Vulkan 1.0 e driver `bmdhacks/malisx2` 0.7.0, personalizzazione avanzata dei controlli e degli overlay, insieme a miglioramenti di prestazioni e stabilita.

## Português (PT-BR)
- **STORM SATURN 2.2.0:** Suporte a Vulkan 1.0 e driver `bmdhacks/malisx2` 0.7.0, personalizacao flexivel de controles e overlays, alem de otimizacoes de desempenho e correcoes de plataforma.

## Bahasa Indonesia (ID)
- **STORM SATURN 2.2.0:** Dukungan penuh Vulkan 1.0 dan driver `bmdhacks/malisx2` 0.7.0, kustomisasi kontrol dan overlay yang fleksibel, serta optimasi performa dan perbaikan platform.

## 日本語 (JA)
- **STORM SATURN 2.2.0:** Vulkan 1.0対応および `bmdhacks/malisx2` 0.7.0 ドライバー統合、柔軟なオーバーレイ・操作カスタマイズ、プラットフォーム最適化と不具合修正を実施しました。

## 한국어 (KO)
- **STORM SATURN 2.2.0:** Vulkan 1.0 지원 및 `bmdhacks/malisx2` 0.7.0 드라이버 통합, 유연한 오버레이 및 컨트롤 사용자 지정, 플랫폼 성능 최적화와 오류 수정을 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM SATURN 2.2.0:** 完整支持 Vulkan 1.0 与 `bmdhacks/malisx2` 0.7.0 驱动，新增灵活的触控覆盖层与按键定制，并进行平台性能优化与问题修复。

## हिन्दी (HI)
- **STORM SATURN 2.2.0:** Vulkan 1.0 और `bmdhacks/malisx2` 0.7.0 ड्राइवर समर्थन, लचीला कंट्रोल व ओवरले कस्टमाइजेशन, तथा प्लेटफॉर्म प्रदर्शन अनुकूलन और बग सुधार शामिल किए गए हैं।

---

# STORM SATURN 2.1.1

## Русский (RU)
- **Обложки Sega ST-V и Libretro:** добавлен автоматический поиск обложек для аркадной платы Sega ST-V в базах MAME и FBNeo, а также корректная замена спецсимволов (`&`, `*`, `/`, `:`, `?`, `<`, `>`, `|`) на `_` перед кодированием URL.
- **Резервные обложки STORM GAMES WORLD:** добавлен автоматический резервный подбор обложек из каталога SGW для игр библиотеки на Android и Windows при отсутствии обложки в Libretro.
- **Единый компактный бейдж «RA»:** сокращен бейдж RetroAchievements до компактного `RA` на карточках и в списках игр на Android и Windows.
- **Фильтры STORM GAMES WORLD и синхронизация версий:** подтверждена вкладка «Все» первой и по умолчанию, а версия приложения, установщика и нативного ядра синхронизирована до `2.1.1`.

## English (EN)
- **Sega ST-V & Libretro Box Art:** added MAME and FBNeo thumbnail fallback for Sega ST-V arcade titles plus Libretro filename sanitization (`&`, `*`, `/`, `:`, `?`, `<`, `>`, `|` -> `_`) prior to URL encoding.
- **STORM GAMES WORLD Cover Fallback:** added automatic SGW `coverUrl` fallback for library box art across Android and Windows whenever Libretro artwork is missing.
- **Unified Compact "RA" Badge:** standardized the RetroAchievements card and list badge text to compact `RA` across Android and Windows.
- **SGW Default Filter & Version Parity:** verified `"All"` / `"Все"` as the first and default SGW filter tab and unified app, installer, and native core version constants to `2.1.1`.

## Español (ES)
- **STORM SATURN 2.1.1:** respaldo de caratulas MAME/FBNeo para Sega ST-V, saneamiento de nombres Libretro (`&*/:?<>|` -> `_`), respaldo `coverUrl` de STORM GAMES WORLD, insignia compacta `RA` en Android y Windows, y pestana inicial «Todos» por defecto.

## Français (FR)
- **STORM SATURN 2.1.1:** repli MAME/FBNeo pour les jaquettes Sega ST-V, assainissement des noms Libretro (`&*/:?<>|` -> `_`), secours `coverUrl` STORM GAMES WORLD, badge compact `RA` sur Android et Windows, et onglet «Tout» en premier par defaut.

## Deutsch (DE)
- **STORM SATURN 2.1.1:** MAME/FBNeo-Cover-Fallback fuer Sega ST-V, Libretro-Dateinamenbereinigung (`&*/:?<>|` -> `_`), STORM GAMES WORLD `coverUrl`-Fallback, kompaktes `RA`-Abzeichen unter Android und Windows sowie Standard-Tab «Alle» an erster Stelle.

## Italiano (IT)
- **STORM SATURN 2.1.1:** fallback copertine MAME/FBNeo per Sega ST-V, sanitizzazione nomi Libretro (`&*/:?<>|` -> `_`), fallback `coverUrl` STORM GAMES WORLD, badge compatto `RA` su Android e Windows e scheda iniziale «Tutti» predefinita.

## Português (PT-BR)
- **STORM SATURN 2.1.1:** fallback de capas MAME/FBNeo para Sega ST-V, sanitizacao de nomes Libretro (`&*/:?<>|` -> `_`), fallback `coverUrl` do STORM GAMES WORLD, selo compacto `RA` no Android e Windows e aba «Todos» como padrao.

## Bahasa Indonesia (ID)
- **STORM SATURN 2.1.1:** cadangan sampul MAME/FBNeo untuk Sega ST-V, sanitasi nama Libretro (`&*/:?<>|` -> `_`), cadangan `coverUrl` STORM GAMES WORLD, lencana ringkas `RA` di Android dan Windows, serta tab «Semua» sebagai bawaan utama.

## 日本語 (JA)
- **STORM SATURN 2.1.1:** Sega ST-V向けのMAME/FBNeoカバーアートフォールバック、Libretroファイル名サニタイズ (`&*/:?<>|` -> `_`)、STORM GAMES WORLDの`coverUrl`フォールバック、Android・Windowsでのコンパクトな`RA`バッジ統一、SGW初期タブ「すべて」の標準化を実施しました。

## 한국어 (KO)
- **STORM SATURN 2.1.1:** Sega ST-V용 MAME/FBNeo 커버 폴백, Libretro 파일명 정규화(`&*/:?<>|` -> `_`), STORM GAMES WORLD `coverUrl` 폴백, Android 및 Windows용 통합 `RA` 배지, SGW 기본 첫 번째 탭 «전체»를 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM SATURN 2.1.1:** 为 Sega ST-V 街机新增 MAME/FBNeo 封面回退、URL 编码前自动清洗 Libretro 特殊字符 (`&*/:?<>|` -> `_`)、STORM GAMES WORLD 封面回退、Android 与 Windows 统一紧凑 `RA` 徽章，以及 SGW 默认首项「全部」筛选。

## हिन्दी (HI)
- **STORM SATURN 2.1.1:** Sega ST-V के लिए MAME/FBNeo कवर फ़ॉलबैक, URL एन्कोडिंग से पहले Libretro विशेष वर्ण सफाई (`&*/:?<>|` -> `_`), STORM GAMES WORLD `coverUrl` फ़ॉलबैक, Android और Windows पर संक्षिप्त `RA` बैज, और डिफ़ॉल्ट «सभी» SGW टैब।

---

# STORM SATURN 2.1.0

## Русский (RU)
- **Кристально четкое изображение без размытия и сдвига цвета:** по умолчанию включен режим пиксельной резкости, сохранение оригинальной цветопередачи во всех шейдерах/бэкендах и 100% заполнение экрана по высоте в горизонтальной ориентации с сохранением исходных пропорций.
- **Студийные рамки и защита от конфликтов:** добавлены высокодетализированные безелы (альбомный и портретный режимы в стиле Mega Bezel / Duimon) и автоматическая взаимная блокировка конфликтующих опций (3D-скины и рамки, шейдеры и встроенные фильтры, FSR 3.1, соотношение сторон).
- **AMD FSR 3.1 (6 профилей):** добавлен полный 6-уровневый масштабатор AMD FSR 3.1 с режимом «Супер качество (80%)» по умолчанию.
- **STORM GAMES WORLD и платформы:** устранено дублирование карточек обновлений, добавлено мгновенное обновление статуса при установке, обновлении и удалении игр, возвращены полные названия платформ, связанные вкладки фильтров, а также встроенные BIOS-файлы и оптимизации STORM CORE / STORM COMPILER (AVX2/NEON + Lock-Free Triple Buffer).
- **Мультиплеер (4 режима):** полная поддержка локальной игры, локальной сети (LAN), игры через интернет по коду комнаты и режима «Локальный через интернет».

## English (EN)
- **Crisp Zero-Blur Video & Color Fidelity:** pixel-sharp default filtering, color-neutral swapchains/shaders, and full top-to-bottom height scaling in landscape while preserving original aspect ratio.
- **Studio Bezels & Setting Interlocks:** high-resolution landscape and portrait Mega Bezel / Duimon studio bezels plus automatic mutual exclusion for conflicting video/netplay options (including 3D Skin vs Bezel).
- **AMD FSR 3.1 (6 Tiers):** full 6-tier AMD FidelityFX FSR 3.1 pipeline defaulting to Super Quality (80%).
- **STORM GAMES WORLD, Platforms & Core Speed:** canonical update card deduplication, live install/update/delete status sync, full official platform names with linked tabs, embedded BIOS assets, and AVX2/NEON + lock-free Triple Buffer core optimizations.
- **4-Mode Multiplayer:** Local, LAN Discovery/TCP, Internet Room Code Relay, and Local-over-Internet tunneling.

## Español (ES)
- **STORM SATURN 2.1.0:** Video nitido sin desenfoque ni alteracion de color, altura completa en horizontal con proporcion original, biseles HD en vertical y horizontal, AMD FSR 3.1 (Super Quality 80%), bloqueo automatico de ajustes conflictivos, BIOS integrados, mejoras AVX2/NEON y multijugador Local, LAN, Internet y Local por Internet.

## Français (FR)
- **STORM SATURN 2.1.0:** Image nette sans flou ni derive de couleur, hauteur 100% en paysage avec ratio original, bordures HD portrait/paysage, AMD FSR 3.1 (Super Quality 80%), verrouillage mutuel des options conflictuelles, BIOS integres, optimisations AVX2/NEON et multijoueur Local, LAN, Internet et Local sur Internet.

## Deutsch (DE)
- **STORM SATURN 2.1.0:** Gestochen scharfes Bild ohne Unschaerfe oder Farbverschiebung, volle Hoehe im Querformat bei Original-Seitenverhaeltnis, HD-Bezels im Hoch- und Querformat, AMD FSR 3.1 (Super Quality 80%), automatische Konfliktsperre, integrierte BIOS-Dateien, AVX2/NEON-Optimierungen und Mehrspieler (Lokal, LAN, Internet, Lokal ueber Internet).

## Italiano (IT)
- **STORM SATURN 2.1.0:** Video nitido pixel-perfetto senza alterazioni di colore, schermo a tutta altezza in orizzontale con proporzioni originali, cornici HD verticali e orizzontali, AMD FSR 3.1 (Super Quality 80%), blocco automatico delle impostazioni in conflitto, BIOS integrati, ottimizzazioni AVX2/NEON e multigiocatore Locale, LAN, Internet e Locale via Internet.

## Português (PT-BR)
- **STORM SATURN 2.1.0:** Imagem nitida sem desfoque ou desvio de cor, altura total na horizontal mantendo proporcao original, molduras HD em retrato e paisagem, AMD FSR 3.1 (Super Quality 80%), bloqueio mutuo de opcoes conflitantes, BIOS embutidos, otimizacoes AVX2/NEON e multiplayer Local, LAN, Internet e Local pela Internet.

## Bahasa Indonesia (ID)
- **STORM SATURN 2.1.0:** Tampilan tajam tanpa blur atau pergeseran warna, tinggi layar penuh di lanskap dengan rasio asli, bezel HD potret & lanskap, AMD FSR 3.1 (Super Quality 80%), penguncian otomatis pengaturan bentrok, BIOS terintegrasi, optimasi AVX2/NEON, serta multipemain Lokal, LAN, Internet, dan Lokal via Internet.

## 日本語 (JA)
- **STORM SATURN 2.1.0:** 滲み・色ずれゼロの鮮明映像、横向きフルハイト表示 (元アスペクト比維持)、縦横高精細スタジオベゼル、AMD FSR 3.1 (Super Quality 80%)、競合設定の相互ロック、BIOS内蔵、AVX2/NEON最適化、ローカル・LAN・インターネット・インターネット経由ローカルマルチプレイに対応しました。

## 한국어 (KO)
- **STORM SATURN 2.1.0:** 흐림 및 색상 왜곡 없는 선명한 화질, 원본 비율 유지 가로 전체 높이, 가로/세로 고해상도 베젤, AMD FSR 3.1 (Super Quality 80%), 충돌 설정 상호 잠금, BIOS 내장, AVX2/NEON 최적화, 로컬/LAN/인터넷/인터넷 경유 로컬 멀티플레이를 지원합니다.

## 简体中文 (ZH-Hans)
- **STORM SATURN 2.1.0:** 清晰无模糊、无偏色画面输出，横屏全高保持原始比例，横竖屏高分辨率边框，AMD FSR 3.1（80% 超级质量），冲突设置自动互斥锁定，内置 BIOS，AVX2/NEON 性能优化，以及本地、局域网、互联网与互联网联机隧道多人模式。

## हिन्दी (HI)
- **STORM SATURN 2.1.0:** बिना धुंधलापन व रंग बदलाव के स्पष्ट वीडियो, मूल अनुपात में पूर्ण ऊंचाई लैंडस्केप, पोर्ट्रेट/लैंडस्केप HD बेज़ेल, AMD FSR 3.1 (Super Quality 80%), परस्पर विरोधी सेटिंग लॉक, एम्बेडेड BIOS, AVX2/NEON सुधार और लोकल, LAN, इंटरनेट व इंटरनेट-द्वारा-लोकल मल्टीप्लेयर।

---

# STORM SATURN 2.0.10

## Русский (RU)
- **Управление геймпадом и горячие клавиши:** улучшено определение контроллеров, добавлено плавное скрытие кнопок и гарантировано сохранение горячих клавиш при подключении геймпада.

## English (EN)
- **Gamepad Overlay & Hotkeys:** improved controller detection, added smooth overlay fade, and ensured quick hotkeys stay accessible when gamepads connect.

## Español (ES)
- **STORM SATURN 2.0.10:** Actualizacion de estabilidad, ocultacion suave de controles con gamepad y escalado de resolucion real.

## Français (FR)
- **STORM SATURN 2.0.10:** Mise a jour de stabilite, masquage fluide de l'overlay avec manette et mise a l'echelle de resolution.

## Deutsch (DE)
- **STORM SATURN 2.0.10:** Stabilitaetsupdate mit sanftem Controller-Overlay-Fade und echter Aufloesungsskalierung.

## Italiano (IT)
- **STORM SATURN 2.0.10:** Aggiornamento stabilita con dissolvenza fluida dell'overlay con gamepad e scaling reale della risoluzione.

## Português (PT)
- **STORM SATURN 2.0.10:** Atualizacao de estabilidade com ocultacao suave do overlay com controle e escala de resolucao real.

## Bahasa Indonesia (ID)
- **STORM SATURN 2.0.10:** Pembaruan stabilitas dengan transisi sembunyi kontrol halus saat gamepad terhubung dan skala resolusi penuh.

## 日本語 (JA)
- **STORM SATURN 2.0.10:** 映像描画の安定化、ゲームパッド接続時のオーバーレイ滑らかフェード、解像度スケーリング動作を改善しました。

## 한국어 (KO)
- **STORM SATURN 2.0.10:** 영상 갱신 안정화, 게임패드 연결 시 오버레이 부드러운 페이드 및 해상도 스케일링 동작을 개선했습니다.

## 简体中文 (ZH)
- **STORM SATURN 2.0.10:** 修复画面刷新与渲染问题，新增手柄连接平滑淡出并完善全平台分辨率缩放功能。

## हिन्दी (HI)
- **STORM SATURN 2.0.10:** वीडियो रेंडरिंग स्थिरता, गेमपैड कनेक्ट होने पर स्मूद ओवरले फेड और पूर्ण रिज़ॉल्यूशन स्केलिंग में सुधार।
# STORM SATURN 2.0.9

## Русский (RU)
- **Обложки SGW, поворот экрана и кнопки:** исправлено URL-кодирование обложек, отклонение устаревших портретных координат Vulkan после поворота и увеличены кнопки управления и крестовина.

## English (EN)
- **SGW Covers, Rotation & Controls:** fixed %20 URL encoding for covers, rejected cross-orientation viewport sizes on Vulkan rotation, and enlarged controller D-Pad and face buttons.

## Español (ES)
- **STORM SATURN 2.0.9:** Actualizacion de rendimiento, portadas de STORM GAMES WORLD, rotacion de pantalla, botones comodos y nombres completos de plataformas.

## Français (FR)
- **STORM SATURN 2.0.9:** Mise a jour des performances, jaquettes STORM GAMES WORLD, rotation de l'ecran, boutons tactiles agrandis et noms complets des plateformes.

## Deutsch (DE)
- **STORM SATURN 2.0.9:** Leistungsverbesserungen, STORM GAMES WORLD Cover, stabiler Bildschirm-Drehungs-Viewport, groessere Tasten und vollstaendige Plattformnamen.

## Italiano (IT)
- **STORM SATURN 2.0.9:** Miglioramenti delle prestazioni, copertine STORM GAMES WORLD, rotazione schermo stabile, tasti piu comodi e nomi completi delle piattaforme.

## Português (PT)
- **STORM SATURN 2.0.9:** Melhorias de desempenho, capas STORM GAMES WORLD, rotacao de tela estavel, botoes maiores e nomes completos das plataformas.

## Bahasa Indonesia (ID)
- **STORM SATURN 2.0.9:** Pembaruan performa, sampul STORM GAMES WORLD, rotasi layar stabil, ukuran tombol nyaman, dan nama platform lengkap.

## 日本語 (JA)
- **STORM SATURN 2.0.9:** パフォーマンス改善、STORM GAMES WORLDカバー表示修正、画面回転時のビューポート安定化、ボタンサイズ最適化、プラットフォーム正式名称統一。

## 한국어 (KO)
- **STORM SATURN 2.0.9:** 성능 최적화, STORM GAMES WORLD 커버 표시 수정, 화면 회전 뷰포트 안정화, 버튼 크기 개선 및 정식 플랫폼 명칭 적용.

## 简体中文 (ZH)
- **STORM SATURN 2.0.9:** 性能优化、STORM GAMES WORLD封面加载修复、横竖屏旋转视口同步修复、触控按键尺寸优化以及完整平台名称统一。

## हिन्दी (HI)
- **STORM SATURN 2.0.9:** प्रदर्शन सुधार, STORM GAMES WORLD कवर लोडिंग, स्क्रीन रोटेशन व्यूपोर्ट फिक्स, बड़े टच बटन और पूर्ण प्लेटफ़ॉर्म नाम।
# STORM SATURN 2.0.8

## Русский (RU)
- восстановлены текстуры и шрифты Shining Force III (1x/2x) и SH-2 JIT, исправлен регион WW и многодисковые бейджи, добавлена ST-V (>=11 скинов).

## English (EN)
- restored Shining Force III 1x/2x textures and text with ARM64 SH-2 JIT fixes, fixed WW region badge and multi-disc badges, added Sega ST-V (>=11 skins).

## Español (ES)
- Correcciones de plataformas, >=10 skins 3D por sistema, overlays sin solapamiento, perfiles STORM COMPILER unificados y botón de traducción oculto por defecto.

## Français (FR)
- Correctifs par plateforme, >=10 habillages 3D par système, overlays sans chevauchement, profils STORM COMPILER unifiés et bouton Traduire masqué par défaut.

## Deutsch (DE)
- Plattform-Korrekturen, >=10 3D-Skins pro System, überlappungsfreie Overlays, einheitliche STORM COMPILER Profile und standardmäßig ausgeblendete Übersetzen-Taste.

## Italiano (IT)
- Correzioni per piattaforma, >=10 skin 3D per sistema, overlay senza sovrapposizioni, profili STORM COMPILER unificati e tasto Traduci nascosto di default.

## Português (PT)
- Correções de plataforma, >=10 skins 3D por sistema, overlays sem sobreposição, perfis STORM COMPILER unificados e botão Traduzir oculto por padrão.

## Bahasa Indonesia (ID)
- Perbaikan platform, >=10 skin 3D per sistem, overlay tanpa tumpang tindih, profil STORM COMPILER terpadu, dan tombol Terjemahkan tersembunyi bawaan.

## 日本語 (JA)
- 各プラットフォーム修正、システム毎10種以上の3Dスキン、重なりのないオーバーレイ、統一STORM COMPILERプロファイル、翻訳ボタン標準非表示化を実装。

## 한국어 (KO)
- 플랫폼별 수정, 시스템당 10개 이상 3D 스킨, 겹침 없는 오버레이, 통합 STORM COMPILER 프로필 및 번역 버튼 기본 숨김 적용.

## 简体中文 (ZH)
- 各平台修复、每系统至少10款3D外观、无重叠按键布局、统一STORM COMPILER配置及默认隐藏翻译按钮。

## हिन्दी (HI)
- प्लेटफॉर्म सुधार, प्रति सिस्टम >=10 3D स्किन, बिना ओवरलैप ओवरले, एकीकृत STORM COMPILER प्रोफाइल और डिफ़ॉल्ट रूप से छिपा अनुवाद बटन।
