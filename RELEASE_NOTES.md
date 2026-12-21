# STORM SATURN 2.4.11

## Русский (RU)
- Унифицированы русские подписи настроек и меню (убраны сокращения и лишние скобки).
- Переведены всплывающие окна на единый стиль `StormModalDialog` и темные темы `WatermelonAlertDialog`.
- Устранены горизонтальные скролл-ленты и переполненные строки в фильтрах достижений, настройках ROM, обновлениях и диалогах.
- Переведен JIT-аллокатор `STORM COMPILER` на строгий W^X (`memfd_create` / `mprotect`), удален `-ffast-math` с 3D-рендерера VDP, добавлены NEON-хелперы, SIMD `diff_segment_64` для rewind и кэш `std::exp` в `StormAudioStereoPanorama`.
- Добавлены стабильные `key =` для `LazyColumn`, тесты геометрии оверлея и скалярного паритета SIMD, включены флаги сборки Release (`/Gy /OPT:REF /OPT:ICF`, `--gc-sections`).

## English (EN)
- Unified Russian settings nomenclature (removed abbreviations and extraneous parentheticals).
- Wrapped Compose dialogs in `StormModalDialog` and styled XML `AlertDialog.Builder` calls with `WatermelonAlertDialog`.
- Replaced non-exempt horizontal scroll strips and fixed cramped rows across filters, ROM settings, updates, and overlays.
- Upgraded `STORM COMPILER` JIT allocation to strict W^X (`memfd_create` / toggle), removed `-ffast-math` from 3D VDP renderer, added NEON helpers, SIMD rewind `diff_segment_64`, and cached `std::exp` in `StormAudioStereoPanorama`.
- Added stable `LazyColumn` keys, overlay-geometry and SIMD parity unit tests, and Release GC linker flags (`/Gy /OPT:REF /OPT:ICF`, `--gc-sections`).

## Espanol (ES)
- Unificada la nomenclatura en 12 idiomas, dialogos `StormModalDialog` / `WatermelonAlertDialog` y filtros sin desplazamiento horizontal.
- JIT W^X estricto, sin `-ffast-math` en VDP 3D, `std::exp` en cache en `StormAudioStereoPanorama`, rewind SIMD y banderas Release GC.

## Francais (FR)
- Nomenclature unifiee sur 12 langues, boites de dialogue `StormModalDialog` / `WatermelonAlertDialog` et filtres sans defilement horizontal.
- JIT W^X strict, `-ffast-math` retire du rendu VDP 3D, `std::exp` mis en cache dans `StormAudioStereoPanorama`, rewind SIMD et options Release GC.

## Deutsch (DE)
- Vereinheitlichte 12-Sprachen-Nomenklatur, `StormModalDialog` / `WatermelonAlertDialog` und Filter ohne horizontales Scrollen.
- Striktes W^X-JIT, `-ffast-math` vom 3D-VDP-Renderer entfernt, `std::exp` in `StormAudioStereoPanorama` zwischengespeichert, SIMD-Rewind und Release-GC-Flags.

## Italiano (IT)
- Nomenclatura unificata in 12 lingue, finestre `StormModalDialog` / `WatermelonAlertDialog` e filtri senza scorrimento orizzontale.
- JIT W^X rigoroso, `-ffast-math` rimosso dal renderer VDP 3D, `std::exp` in cache in `StormAudioStereoPanorama`, rewind SIMD e flag Release GC.

## Portugues do Brasil (pt-BR)
- Nomenclatura unificada em 12 idiomas, dialogos `StormModalDialog` / `WatermelonAlertDialog` e filtros sem rolagem horizontal.
- JIT W^X estrito, `-ffast-math` removido do renderizador VDP 3D, `std::exp` em cache em `StormAudioStereoPanorama`, rewind SIMD e flags Release GC.

## Bahasa Indonesia (ID)
- Penyeragaman istilah 12 bahasa, dialog `StormModalDialog` / `WatermelonAlertDialog`, dan filter tanpa gulir horizontal.
- JIT W^X ketat, `-ffast-math` dihapus dari renderer VDP 3D, cache `std::exp` di `StormAudioStereoPanorama`, rewind SIMD, dan flag Release GC.

## 日本語 (JA)
- 12言語の設定表記を統一し、`StormModalDialog` / `WatermelonAlertDialog` および横スクロールのないフィルタレイアウトへ改善しました。
- 厳格なW^X JIT、3D VDPからの`-ffast-math`削除、`StormAudioStereoPanorama`の`std::exp`キャッシュ、SIMDリワインド、Release GCフラグを適用しました。

## 한국어 (KO)
- 12개 언어 설정 명칭을 통일하고 `StormModalDialog` / `WatermelonAlertDialog` 및 가로 스크롤 없는 필터 레이아웃으로 개선했습니다.
- 엄격한 W^X JIT, 3D VDP `-ffast-math` 제거, `StormAudioStereoPanorama` `std::exp` 캐시, SIMD 되감기, Release GC 플래그를 적용했습니다.

## 简体中文 (zh-Hans)
- 统一12种语言设置术语，接入`StormModalDialog` / `WatermelonAlertDialog`并移除筛选条横向滚动。
- 启用严格W^X JIT，移除3D VDP渲染器`-ffast-math`，缓存`StormAudioStereoPanorama`中的`std::exp`，添加SIMD回溯与Release GC链接参数。

## हिन्दी (HI)
- 12 भाषाओं में सेटिंग्स नामकरण एकरूप किया गया, `StormModalDialog` / `WatermelonAlertDialog` और बिना क्षैतिज स्क्रॉल वाले फ़िल्टर जोड़े गए।
- सख्त W^X JIT, 3D VDP से `-ffast-math` हटाना, `StormAudioStereoPanorama` में `std::exp` कैश, SIMD रिवाइंड और Release GC फ़्लैग लागू किए गए।
