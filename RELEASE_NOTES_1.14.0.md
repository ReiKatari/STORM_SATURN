# STORM SATURN 1.14.0

## Русский
- **Коллекция художественных безелов для каждой системы (автоподстройка под горизонталь и вертикаль)**:
  - добавлены 13 тематических безелов для всех поддерживаемых систем: `Sega Saturn` (Model 1 Gray, Bezel Project Classic, Skeleton This Is Cool, Duimon Gray/White/Gold), `JVC Victor V-Saturn` (RG-JX1, RG-JX2, JVC TM-20 CRT), `Sega ST-V` (Astro City Titan, Arcade Mesh) и универсальные (`Sony PVM-20M4E`, `STORM Carbon Neon`);
  - реализована автоматическая адаптация под ориентацию экрана на Android и Windows: в горизонтальном виде отображаются боковые аппаратные колонны вокруг экрана 4:3 (с зеркальным продолжением на 20:9/21:9), а в вертикальном - верхний шатер (marquee), боковые рамки и компактная нижняя панель без перекрытия сенсорных кнопок;
  - безелы и 3D-корпус по умолчанию выключены (`Откл.`), добавлен импорт пользовательских рамок `.png` / `.webp` / `.cfg` (RetroArch) и ползунок непрозрачности.
- **Полная поддержка шейдеров RetroArch (включая `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp`)**:
  - внедрен встроенный транспайлер GLSL -> Slang (`#version 450`) для `librashader` (Vulkan и OpenGL ES 3.2) на Android и движок SkSL-шейдеров на Windows с мгновенным переключением без перезапуска;
  - в комплект включены 44 шейдера (включая `dot.glsl`, `dot.slang`, `dot.slangp`, `crt-geom`, `crt-lottes`, `lcd-grid-v2`, `lcd3x-sharp`, `pixellate`, `sabr-v3`, `xbrz-smooth`, `zfast-lcd`), выбор фильтра прохода `#0` (`По умолчанию` / `Ближайший` / `Линейный`), масштаба `#0` (`По умолчанию` / `1x`..`5x`), живая настройка `#pragma parameter`, загрузка обоих официальных наборов (`Slang` и `GLSL`) и импорт `.glsl`/`.glslp`/`.slang`/`.slangp`/`.zip`.
- **Первый фильтр платформ "Все" в STORM GAMES WORLD**:
  - на Android и Windows первым фильтром платформ в STORM GAMES WORLD теперь всегда идет компактный пункт `Все` / `All` со счетчиком, за которым следуют полные названия систем `Sega Saturn`, `JVC Victor V-Saturn` и `Sega ST-V`.

## English
- **Curated Artistic Bezels per System with Automatic Landscape & Portrait Adaptation**:
  - added 13 system-matched bezels covering `Sega Saturn` (Model 1 Gray, Bezel Project Classic, Skeleton This Is Cool, Duimon Gray/White/Gold), `JVC Victor V-Saturn` (RG-JX1, RG-JX2, JVC TM-20 CRT), `Sega ST-V` (Astro City Titan, Arcade Mesh), and universal frames (`Sony PVM-20M4E`, `STORM Carbon Neon`);
  - automatic layout adaptation on Android and Windows: full hardware side-pillar artwork around the 4:3 frame in Landscape (with ultrawide edge extension) and top marquee header + slim side rails + compact chin in Portrait above touch controls without covering any buttons;
  - bezels and 3D chassis remain OFF by default, with custom `.png` / `.webp` / RetroArch `.cfg` import and opacity slider.
- **Full RetroArch Shader Support (including `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp`)**:
  - built-in GLSL-to-Slang (`#version 450`) transpiler for `librashader` (Vulkan & OpenGL ES 3.2) on Android and SkSL shader engine on Windows with instant live hot-reload;
  - ships 44 bundled shaders (`dot.glsl`, `dot.slang`, `dot.slangp`, `crt-geom`, `crt-lottes`, `lcd-grid-v2`, `lcd3x-sharp`, `pixellate`, `sabr-v3`, `xbrz-smooth`, `zfast-lcd`), Pass `#0` Filter (`Default` / `Nearest` / `Linear`) and Scale (`Default` / `1x`..`5x`) selectors, live `#pragma parameter` tuning, downloads for both official `shaders_slang.zip` and `shaders_glsl.zip` packs, and custom `.glsl`/`.slang`/`.zip` import.
- **First Platform Filter "All" in STORM GAMES WORLD**:
  - restored concise `All` (`Все` in Russian, localized across all 10 languages) as the first platform filter chip in STORM GAMES WORLD on Android and Windows ahead of full platform names (`Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`).

## Deutsch
- 13 kuratierte System-Bezels fuer `Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V` sowie universelle Rahmen mit automatischer Quer- und Hochformat-Anpassung (standardmaessig deaktiviert, inklusive `.png`/`.webp`/`.cfg`-Import).
- Volle RetroArch-Shader-Unterstuetzung inklusive `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp` mit Filter (`Naechster`/`Linear`), Skalierung (`1x`-`5x`), Parameter-Dialog und Slang-/GLSL-Paket-Download.
- Erster Plattformfilter in STORM GAMES WORLD auf `Alle` gesetzt (vor den vollstaendigen Systemnamen).

## Francais
- 13 bordures (bezels) dediees a `Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V` et cadres universels avec adaptation automatique paysage/portrait (desactivees par defaut, import `.png`/`.webp`/`.cfg` inclus).
- Support complet des shaders RetroArch incluant `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp` avec filtre de passe (`Plus proche`/`Lineaire`), echelle (`1x`-`5x`), parametres temps reel et packs Slang/GLSL.
- Le premier filtre de plateforme dans STORM GAMES WORLD est desormais `Tout` devant les noms complets des consoles.

## Espanol
- 13 marcos (bezels) tematicos para `Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V` y marcos universales con adaptacion automatica horizontal y vertical (desactivados por defecto, con importacion `.png`/`.webp`/`.cfg`).
- Soporte completo de shaders RetroArch incluido `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp` con filtro (`Cercano`/`Lineal`), escala (`1x`-`5x`), parametros en vivo y descarga de paquetes Slang y GLSL.
- Primer filtro de plataforma `Todos` en STORM GAMES WORLD antes de los nombres completos.

## Italiano
- 13 cornici (bezel) curate per `Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V` e cornici universali con adattamento automatico orizzontale e verticale (disattivate di default, import `.png`/`.webp`/`.cfg`).
- Supporto completo shader RetroArch incluso `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp` con filtro (`Piu vicino`/`Lineare`), scala (`1x`-`5x`), parametri live e download pacchetti Slang/GLSL.
- Primo filtro piattaforma `Tutti` in STORM GAMES WORLD prima dei nomi completi delle piattaforme.

## Portugues (Brasil)
- 13 molduras (bezels) dedicadas para `Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V` e universais com ajuste automatico paisagem/retrato (desativadas por padrao, com importacao `.png`/`.webp`/`.cfg`).
- Suporte completo a shaders RetroArch incluindo `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp` com filtro (`Mais proximo`/`Linear`), escala (`1x`-`5x`), parametros ao vivo e pacotes Slang/GLSL.
- Primeiro filtro de plataforma `Todos` no STORM GAMES WORLD antes dos nomes completos.

## 日本語
- `Sega Saturn` / `JVC Victor V-Saturn` / `Sega ST-V` 向けの専用ベゼル13種を追加。横画面の左右ピラーと縦画面のヘッダー・チンの自動最適化に対応 (初期設定はオフ、`.png`/`.webp`/`.cfg` インポート対応)。
- `dot.glsl` を含む `.glsl`/`.glslp`/`.slang`/`.slangp` の RetroArch シェーダーを完全サポート (Pass #0 フィルタ・倍率設定、パラメータ調整、Slang/GLSL パック取得対応)。
- STORM GAMES WORLD のプラットフォーム先頭タブを「すべて」に変更。

## 简体中文
- 为 `Sega Saturn`、`JVC Victor V-Saturn`、`Sega ST-V` 及通用模式新增 13 款精选艺术边框 (Bezel)，支持横屏侧栏与竖屏顶部/底栏自动适配（默认关闭，支持 `.png`/`.webp`/`.cfg` 导入）。
- 完整支持 RetroArch 着色器（含 `dot.glsl`、`.glsl`/`.glslp`/`.slang`/`.slangp`），提供通道过滤（邻近/线性）、缩放比例（1x-5x）、实时参数调节及 Slang/GLSL 包下载。
- STORM GAMES WORLD 平台筛选栏首个标签更新为“全部”，随后显示完整平台名称。

## Bahasa Indonesia
- 13 bezel kurasi khusus untuk `Sega Saturn`, `JVC Victor V-Saturn`, `Sega ST-V`, dan universal dengan penyesuaian otomatis lanskap/potret (bawaan nonaktif, mendukung impor `.png`/`.webp`/`.cfg`).
- Dukungan penuh shader RetroArch termasuk `dot.glsl`, `.glsl`/`.glslp`/`.slang`/`.slangp` beserta filter (`Nearest`/`Linear`), skala (`1x`-`5x`), parameter langsung, serta unduhan paket Slang dan GLSL.
- Filter platform pertama pada STORM GAMES WORLD kini menampilkan `Semua` sebelum nama lengkap tiap sistem.
