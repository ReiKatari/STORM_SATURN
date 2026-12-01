# STORM SATURN 1.8.0

## Русский
- **Исправление критического сбоя запуска (1.7.0)**: исправлен порядок инициализации полей и `init`-блоков в `RomListViewModel`, из-за которого фоновые корутины запускались до создания `romsWithParents`, `pendingBoxArtRoms` и `raCoverRequestsInFlight`, вызывая `NullPointerException` при старте приложения; добавлен регрессионный автотест и синхронизация ночной темы в `AppThemeManager` через `MainLooper`.
- **Полноценное быстрое возобновление (`Quick Resume`) и безопасность жизненного цикла**: `QuickResumeActivity` исключена из принудительной смены ориентации, в `EmulatorActivity` добавлен fallback загрузки по `KEY_URI`/`intent.data`, автоматическая загрузка быстрого сохранения через `QuickResumeRequest.consumeFor(rom.uri)`, разрешение путей шейдеров из внутреннего хранилища и безопасное освобождение нативных ресурсов (`releaseNativeResourcesIfNeeded`).
- **Улучшения по паритету с `STORM DS`**:
  - добавлен отдельный настраиваемый индикатор разрешения (`resolution_hud_position`) с автоматическим разведением углов относительно счётчика FPS;
  - во время игры блокируются опасные действия сброса, импорта и снимков настроек в `Общих настройках`;
  - синхронизирован `externalSettingsTitle` в `SettingsActivity`, ускорен кэш обложек (`O(1)` lookup `getCachedMatchForUri` + общий пул соединений `SgwSmartDns`), исправлен флаг `STORM_ENABLE_ADRENOTOOLS` для сборки `legacy` и добавлены правила ProGuard/R8.

## English
- **Critical startup crash fix**: reordered `RomListViewModel` field declarations strictly ahead of `init` blocks so background coroutines no longer race uninitialized `StateFlow`/map fields on app launch (`NullPointerException` in `1.7.0`), added a regression unit test, synchronized `giveLibrashaderACacheDirectory()`, and routed `AppThemeManager.applyNightMode` to the main looper.
- **`Quick Resume` & native lifecycle hardening**: excluded translucent `QuickResumeActivity` from orientation locking, added `KEY_URI`/`intent.data` ROM resolution fallback in `EmulatorActivity`, wired `QuickResumeRequest.consumeFor(rom.uri)` autoload, resolved RetroArch shader paths cleanly, and guarded HUD UI posts and `releaseNativeResourcesIfNeeded()` teardown.
- **`STORM DS` parity improvements**:
  - added independent `resolution_hud_position` display setting and HUD corner collision avoidance;
  - locked destructive backup/restore/reset/snapshot preferences while a game is running;
  - synced `externalSettingsTitle` in `SettingsActivity`, added O(1) `getCachedMatchForUri` cover lookup and shared `SgwSmartDns` connection pooling, fixed CMake `STORM_ENABLE_ADRENOTOOLS` gating, and hardened R8/ProGuard rules.

## Deutsch
- **Kritischer Start-Absturz behoben**: Feldinitialisierung und `init`-Bloecke in `RomListViewModel` geordnet, `giveLibrashaderACacheDirectory()` synchronisiert und `AppThemeManager.applyNightMode` sicher auf den Hauptthread geleitet.
- **`Quick Resume` & stabiler Lebenszyklus**: `QuickResumeActivity` von Orientierungs-Sperren ausgenommen, `KEY_URI`-Fallback und automatisches Quick-Save-Laden in `EmulatorActivity` ergaenzt sowie sichere native Ressourcenfreigabe implementiert.
- **Verbesserungen nach `STORM DS`-Standard**: separater `resolution_hud_position`-Indikator mit Kollisionsvermeidung zum FPS-Zaehler, Schutz vor Reset/Import waehrend des Spiels, `O(1)` Cover-Cache-Lookup und gemeinsamer `SgwSmartDns`-Pool.

## Español
- **Correccion de fallo critico al iniciar**: reordenada la inicializacion en `RomListViewModel` para evitar `NullPointerException` antes de crear los flujos, con prueba unitaria de regresion y cambio de tema seguro en el hilo principal.
- **`Quick Resume` y ciclo de vida nativo**: exclusion de `QuickResumeActivity` en el bloqueo de orientacion, carga por `KEY_URI` y autocarga de guardado rapido en `EmulatorActivity`, ademas de liberacion segura de recursos nativos.
- **Mejoras de paridad con `STORM DS`**: indicador independiente de resolucion (`resolution_hud_position`) sin superposicion con FPS, bloqueo de reinicio/importacion durante partidas, busqueda de portadas en cache `O(1)` y pool compartido `SgwSmartDns`.

## Français
- **Correction du crash au demarrage**: reordonnancement de `RomListViewModel` avant les blocs `init`, ajout d'un test de non-regression et mise a jour sure du mode sombre sur le thread principal.
- **`Quick Resume` et cycle de vie natif**: exclusion de `QuickResumeActivity` du verrouillage d'orientation, prise en charge de `KEY_URI` et chargement automatique via `QuickResumeRequest` dans `EmulatorActivity`, avec liberation securisee du coeur natif.
- **Ameliorations `STORM DS`**: position independante `resolution_hud_position` evitant le chevauchement avec les FPS, verrouillage en jeu de la reinitialisation/importation et cache de jaquettes `O(1)` avec pool `SgwSmartDns` partage.

## Bahasa Indonesia
- **Perbaikan crash kritis saat memulai aplikasi**: urutan deklarasi di `RomListViewModel` dipindahkan sebelum blok `init`, disertai pengujian regresi dan pembaruan tema pada main looper.
- **`Quick Resume` & siklus hidup native yang aman**: pengecualian `QuickResumeActivity` dari penguncian orientasi, dukungan fallback `KEY_URI`, pemuatan otomatis quick-save, serta pelepasan memori native yang aman.
- **Peningkatan paritas dengan `STORM DS`**: posisi HUD resolusi terpisah (`resolution_hud_position`) anti-tumpang tindih, penguncian opsi reset saat bermain, pencarian cache sampul `O(1)`, dan pool koneksi `SgwSmartDns` bersama.

## Italiano
- **Risolto crash critico all'avvio**: riordinate le proprieta di `RomListViewModel` prima dei blocchi `init`, aggiunto test di regressione e sincronizzazione tema su `MainLooper`.
- **`Quick Resume` e ciclo di vita nativo**: `QuickResumeActivity` esclusa dal blocco orientamento, aggiunto fallback `KEY_URI`, caricamento automatico quick-save e rilascio sicuro delle risorse native.
- **Miglioramenti in parita con `STORM DS`**: indicatore `resolution_hud_position` separato con prevenzione sovrapposizioni FPS, blocco reset/ripristino in gioco, lookup cache copertine `O(1)` e pool `SgwSmartDns` condiviso.

## 日本語
- **アプリ起動時の致命的クラッシュを修正**: `RomListViewModel` のプロパティ初期化順序を `init` ブロックより前に修正して起動時 `NullPointerException` を解消し、回帰テストとメインスレッドでのテーマ適用を追加しました。
- **クイック再開 (`Quick Resume`) とネイティブ終了処理の強化**: 半透明 `QuickResumeActivity` を画面向き固定の対象外とし、`EmulatorActivity` で `KEY_URI` フォールバック・クイックセーブ自動復元・安全なネイティブ解放を実装しました。
- **`STORM DS` 準拠の改善**: FPSと重ならない独立した解像度HUD設定 (`resolution_hud_position`)、プレイ中の設定初期化/インポートロック、O(1) カバーキャッシュ参照、`SgwSmartDns` 接続プール共有、`STORM_ENABLE_ADRENOTOOLS` ガードを追加しました。

## Português
- **Correcao de falha critica na inicializacao**: declaracoes de `RomListViewModel` movidas para antes dos blocos `init`, com teste unitario de regressao e tema aplicado com seguranca na thread principal.
- **`Quick Resume` e ciclo de vida nativo**: `QuickResumeActivity` ignorada no bloqueio de orientacao, fallback por `KEY_URI` e carregamento automatico de save rapido no `EmulatorActivity` com liberacao nativa segura.
- **Melhorias de paridade com `STORM DS`**: HUD de resolucao independente (`resolution_hud_position`) com prevencao de sobreposicao ao FPS, bloqueio de reset em jogo, busca de capas `O(1)` e pool compartilhado `SgwSmartDns`.

## 简体中文
- **修复应用启动崩溃问题**: 调整 `RomListViewModel` 字段声明顺序至所有 `init` 块之前，彻底修复 `1.7.0` 启动时的 `NullPointerException`，并新增回归单元测试与主线程主题同步。
- **完善 `Quick Resume` 与原生生命周期安全**: 避免对半透明 `QuickResumeActivity` 强制锁定屏幕方向，为 `EmulatorActivity` 增加 `KEY_URI` 回退、快速存档自动加载及线程安全的原生资源释放。
- **对齐 `STORM DS` 的多项体验升级**: 新增防重叠的独立分辨率 HUD 位置 (`resolution_hud_position`)、局内锁定设置恢复/重置、O(1) 封面缓存查询、`SgwSmartDns` 共享连接池、`STORM_ENABLE_ADRENOTOOLS` 开关保护及 R8 混淆规则加固。
